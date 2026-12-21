package com.miweight.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.data.MemberScope
import androidx.navigation.NavType
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.miweight.MiWeightApplication
import com.miweight.data.RECOVERY_CHECKING
import com.miweight.data.StartupPhase
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.washBackground
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

private object Routes {
    const val MEMBERS = "members"
    const val ASSIGNMENTS = "assignments"
    const val REMINDERS = "reminders"
    const val DEVICES = "devices"
    const val TODAY = "today"
    const val WEIGH = "weigh"
    const val HISTORY = "history"
    const val MANUAL = "manual"
    const val DETAIL = "detail/{id}"
    const val PROFILE = "profile"
    const val PRIVACY = "privacy"
    const val SETTINGS = "settings"
    const val GOAL = "goal"
    const val REPORT = "report/{$REPORT_ARG_PERIOD}/{$REPORT_ARG_START}"
    const val COMPARE = "compare/{leftId}/{rightId}"
}

// NavHost retains destination ViewModels in the parent store, even after replacing the controller.
// Keep them across rotation, but release the whole previous stack on a member change.
internal class MemberStores : ViewModel() {
    private var active: MemberScope? = null
    private var owner: ViewModelStoreOwner? = null

    fun forMember(scope: MemberScope): ViewModelStoreOwner {
        if (scope != active) {
            owner?.viewModelStore?.clear()
            active = scope
            owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        }
        return requireNotNull(owner)
    }

    override fun onCleared() { owner?.viewModelStore?.clear() }
}

@Composable
fun MiWeightRoot(todayRequested: Boolean = false, onOpened: () -> Unit = {}) {
    val app = LocalContext.current.applicationContext as MiWeightApplication
    val phase by app.startup.collectAsState()
    when (val current = phase) {
        StartupPhase.Checking -> RecoveryWait()
        is StartupPhase.Blocked -> RecoveryBlocked(current.reason, current.snapshots) { app.retryRecovery() }
        StartupPhase.Ready -> {
            val member by app.repository.selection.collectAsState()
            val stores: MemberStores = viewModel()
            androidx.compose.runtime.key(member.id, member.revision) {
                val owner = remember(member) { stores.forMember(member) }
                androidx.compose.runtime.CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    val vm: MeasureViewModel = viewModel { MeasureViewModel(app) }
                    ReadyRoot(todayRequested, onOpened, vm)
                }
            }
        }
    }
}

@Composable
private fun RecoveryWait() {
    Column(
        Modifier.fillMaxSize().washBackground().padding(20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(RECOVERY_CHECKING, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MiPalette.Ink)
    }
}

@Composable
private fun RecoveryBlocked(reason: String, snapshots: List<String>, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().washBackground().statusBarsPadding().navigationBarsPadding().padding(20.dp).verticalScroll(rememberScrollState()),
    ) {
        Text("上次恢复未能完成", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MiPalette.Ink)
        Spacer(Modifier.height(12.dp))
        Text(reason, fontSize = 16.sp, color = MiPalette.Ink)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry, Modifier.fillMaxWidth().height(48.dp)) { Text("重试恢复原数据") }
        Spacer(Modifier.height(24.dp))
        Text("可用快照（只读）", fontSize = 16.sp, color = MiPalette.Ink)
        Text("保护解除前不会写入或清空这些文件。", fontSize = 13.sp, color = MiPalette.Muted)
        if (snapshots.isEmpty()) {
            Text("没有可用快照", Modifier.padding(top = 8.dp), fontSize = 14.sp, color = MiPalette.Muted)
        } else {
            snapshots.forEach { name ->
                Text(name, Modifier.padding(top = 8.dp), fontSize = 14.sp, color = MiPalette.Muted)
            }
        }
    }
}

@Composable
private fun ReadyRoot(todayRequested: Boolean, onOpened: () -> Unit, weighVm: MeasureViewModel) {
    val nav = rememberNavController()
    val session by weighVm.weighSession.collectAsState()

    val current by nav.currentBackStackEntryAsState()
    val route = current?.destination?.route
    LaunchedEffect(todayRequested, route) {
        if (todayRequested && route != null && route != Routes.TODAY) nav.popBackStack(Routes.TODAY, false)
    }
    val deferWeigh = route == Routes.MEMBERS || route == Routes.ASSIGNMENTS ||
        route == Routes.SETTINGS || route == Routes.DEVICES || route == Routes.REMINDERS
    LaunchedEffect(session?.token, deferWeigh) {
        if (!todayRequested && session != null && !deferWeigh &&
            route != Routes.WEIGH && route != Routes.MANUAL && route != Routes.GOAL) {
            nav.navigate(Routes.WEIGH) { launchSingleTop = true }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.TODAY,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.TODAY) {
                Journal(
                    vm = weighVm,
                    todayRequested = todayRequested,
                    onOpened = onOpened,
                    onPrivacy = { nav.navigate(Routes.PRIVACY) { launchSingleTop = true } },
                    onMembers = { nav.navigate(Routes.MEMBERS) },
                    onAssignments = { nav.navigate(Routes.ASSIGNMENTS) },
                    onReminders = { nav.navigate(Routes.REMINDERS) { launchSingleTop = true } },
                    onDevices = { nav.navigate(Routes.DEVICES) { launchSingleTop = true } },
                    onManual = { nav.navigate(Routes.MANUAL) },
                    onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                    onOpenHistory = { nav.navigate(Routes.HISTORY) },
                    onOpenProfile = { nav.navigate(Routes.PROFILE) },
                    onOpenRecord = { id -> nav.navigate("detail/$id") },
                    onOpenGoal = { nav.navigate(Routes.GOAL) },
                    onOpenReport = { period, start -> nav.navigate(reportRoute(period, start)) },
                )
            }
            composable(Routes.MEMBERS) {
                MemberScreen({ nav.popBackStack() }, { nav.navigate(Routes.ASSIGNMENTS) })
            }
            composable(Routes.ASSIGNMENTS) {
                AssignmentScreen({ nav.popBackStack() })
            }
            composable(Routes.REMINDERS) {
                ReminderScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.DEVICES) {
                DeviceScreen(weighVm) { nav.popBackStack() }
            }
            composable(Routes.HISTORY) {
                HistoryScreen(
                    onBack = { nav.popBackStack() },
                    onAddManual = { nav.navigate(Routes.MANUAL) },
                    onOpen = { id -> nav.navigate("detail/$id") },
                    onCompare = { left, right -> nav.navigate("compare/$left/$right") },
                )
            }
            composable(
                route = Routes.COMPARE,
                arguments = listOf(
                    navArgument("leftId") { type = NavType.StringType },
                    navArgument("rightId") { type = NavType.StringType },
                ),
            ) {
                CompareScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.MANUAL) {
                ManualMeasurementScreen(
                    onBack = { nav.popBackStack() },
                    onSaved = { id ->
                        nav.navigate("detail/$id") {
                            popUpTo(Routes.MANUAL) { inclusive = true }
                        }
                    },
                )
            }
            composable(Routes.WEIGH) {
                WeighScreen(
                    vm = weighVm,
                    onClose = { if (nav.currentDestination?.route == Routes.WEIGH) nav.popBackStack() },
                    onAssignments = { nav.navigate(Routes.ASSIGNMENTS) { popUpTo(Routes.WEIGH) { inclusive = true } } },
                    onOpenProfile = { nav.navigate(Routes.PROFILE) },
                    onOpenRecord = { id -> nav.navigate("detail/$id") },
                )
            }
            composable(
                route = Routes.DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) {
                DetailScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    onBack = { nav.popBackStack() },
                    onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                )
            }
            composable(Routes.PRIVACY) { PrivacyScreen { nav.popBackStack() } }
            composable(Routes.SETTINGS) {
                SettingsScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.GOAL) {
                GoalScreen(onBack = { nav.popBackStack() }, onManual = { nav.navigate(Routes.MANUAL) })
            }
            composable(
                route = Routes.REPORT,
                arguments = listOf(
                    navArgument(REPORT_ARG_PERIOD) { type = NavType.StringType },
                    navArgument(REPORT_ARG_START) { type = NavType.LongType },
                ),
            ) {
                ReportScreen(
                    onBack = { nav.popBackStack() },
                    onRecord = { id -> nav.navigate("detail/$id") },
                )
            }
        }
    }
}

private fun reportRoute(period: ReportPeriod, start: LocalDate) = "report/${period.name}/${start.toEpochDay()}"

private enum class Tab(val title: String) { Today("今天"), Trends("趋势"), Account("我的") }

@Composable
private fun Journal(
    vm: MeasureViewModel,
    todayRequested: Boolean,
    onOpened: () -> Unit,
    onPrivacy: () -> Unit,
    onMembers: () -> Unit,
    onAssignments: () -> Unit,
    onReminders: () -> Unit,
    onDevices: () -> Unit,
    onManual: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecord: (Long) -> Unit,
    onOpenGoal: () -> Unit,
    onOpenReport: (ReportPeriod, LocalDate) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(Tab.Today) }
    LaunchedEffect(todayRequested) {
        if (todayRequested) {
            selected = Tab.Today
            onOpened()
        }
    }
    val state = rememberSaveableStateHolder()
    val history by vm.history.collectAsState()
    var tick by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            tick = Instant.now()
            delay(60_000L - tick.toEpochMilli() % 60_000L)
        }
    }
    val zone = ZoneId.systemDefault()
    val now = remember(tick, history, selected, zone) { readingTime(Instant.now(), zone) }
    BackHandler(selected != Tab.Today) { selected = Tab.Today }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            state.SaveableStateProvider(selected.name) {
                when (selected) {
                    Tab.Today -> MeasureScreen(
                        vm, history, now, onMembers, onAssignments, onDevices, onManual, onOpenProfile, onOpenRecord, onOpenGoal, onOpenReport,
                    ) { selected = Tab.Trends }
                    Tab.Trends -> TrendsScreen(
                        history,
                        now.toLocalDate(),
                        now.toInstant(),
                        onOpenHistory,
                        onOpenRecord,
                        onOpenReport,
                    )
                    Tab.Account -> AccountScreen(vm, history, now, onPrivacy, onMembers, onReminders, onDevices, onOpenHistory, onOpenProfile, onOpenSettings, onOpenGoal)
                }
            }
        }
        HorizontalDivider(color = MiPalette.Line)
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            Tab.entries.forEach { tab ->
                val active = tab == selected
                val color = if (active) MiPalette.Selected else MiPalette.Muted
                Column(
                    Modifier.weight(1f).selectable(active, role = Role.Tab) { selected = tab }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val icon = when (tab) {
                        Tab.Today -> if (active) Icons.Filled.Home else Icons.Outlined.Home
                        Tab.Trends -> Icons.AutoMirrored.Outlined.ShowChart
                        Tab.Account -> if (active) Icons.Filled.Person else Icons.Outlined.Person
                    }
                    Icon(icon, null, tint = color)
                    Text(tab.title, fontSize = 12.sp, color = color)
                }
            }
        }
    }
}
