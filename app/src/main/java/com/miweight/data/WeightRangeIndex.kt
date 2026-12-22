package com.miweight.data

/**
 * Rows arrive newest first. Each weight range stores its earliest DAO index and
 * the earliest index with a different origin. This answers both tolerances in
 * logarithmic time even when every weight in the same second is distinct.
 */
internal class WeightRangeIndex(
    private val rows: List<MeasurementEntity>,
    private val checkpoint: () -> Unit,
) {
    private val weights = DoubleArray(rows.size) { rows[it].weightKg }.apply { sort() }
    private val leaves = Integer.highestOneBit(rows.size - 1).coerceAtLeast(1) * 2
    private val first = IntArray(leaves * 2) { -1 }
    private val other = IntArray(leaves * 2) { -1 }
    private var start = rows.size

    private fun sameOrigin(a: Int, b: Int): Boolean {
        val left = rows[a]
        val right = rows[b]
        return left.deviceAddress == right.deviceAddress && left.originLabel() == right.originLabel()
    }

    private fun insert(i: Int) {
        var node = leaves + weights.binarySearch(rows[i].weightKg)
        while (node > 0) {
            val old = first[node]
            if (old >= 0 && !sameOrigin(old, i)) other[node] = old
            first[node] = i
            node /= 2
        }
    }

    // Find the inclusive lower or exclusive upper edge without rounding the
    // input weights. Equal coordinates all fall inside the same query range.
    private fun edge(kg: Double, tolerance: Double, upper: Boolean): Int {
        var lo = 0
        var hi = weights.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val value = weights[mid]
            val before = if (upper) value <= kg || withinTolerance(value, kg, tolerance)
                else value < kg && !withinTolerance(value, kg, tolerance)
            if (before) lo = mid + 1 else hi = mid
        }
        return leaves + lo
    }

    private fun query(i: Int, tolerance: Double, differentOnly: Boolean): Int {
        val kg = rows[i].weightKg
        var left = edge(kg, tolerance, false)
        var right = edge(kg, tolerance, true)
        var best = rows.size
        fun visit(node: Int) {
            val candidate = first[node]
            if (candidate < 0 || candidate >= best) return
            val match = if (differentOnly && sameOrigin(i, candidate)) other[node] else candidate
            if (match >= 0) best = minOf(best, match)
        }
        while (left < right) {
            if (left % 2 == 1) visit(left++)
            if (right % 2 == 1) visit(--right)
            left /= 2
            right /= 2
        }
        return best
    }

    fun firstMatch(i: Int): Int {
        check(i < start)
        while (start > i + 1) {
            if (start % 256 == 0) checkpoint()
            insert(--start)
        }
        val best = minOf(query(i, 0.005, false), query(i, 0.051, true))
        // All other candidates are older, so one time check is sufficient.
        return if (best < rows.size && rows[i].measuredAt - rows[best].measuredAt <= 120_000L) best else -1
    }
}
