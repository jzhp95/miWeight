# 轻衡 2.1.1 / 5 修复复验

[首轮验收报告](README.md) 保留原始发现。以下为修复后结果。业务代码、测试和台账在当前工作树，未安装或发布。没有新增依赖、权限、配置开关或数据库迁移。

| 原问题 | 修复与复核证据 | 未覆盖范围 |
|---|---|---|
| 1 回滚误报 | RestoreCoordinator.replace 与 recover 复用 writeAndVerify。校验全部行、资料和重算位，确认清标记后才报告回滚完成。RestoreCoordinatorTest 覆盖成功、取消、校验失败、标记清理失败及重试。 | 真实 Room、DataStore、进程被杀 |
| 2 过度授权 | HistoryViewModel.confirmExport 删除候选包逐个授权。检查编译后的 HistoryViewModel 及协程类，存在 setClipData、addFlags、createChooser，未检出 grantUriPermission。源码仅设置临时读权。 | 两个实际接收端分别选择及取消 |
| 3 阻塞后写入 | StorageGate 同一把锁协调启动、重试和业务写入。阻塞使旧排队操作和 BLE 事件失效。oldWaitersCannotWriteAfterSuccessfulRetry 及 requiredRetryCannotSilentlyProceedWithoutJournal 通过。 | 真实设备晚到帧和系统重启 |
| 4 导出不一致 | 两入口都绑定确认时的完整记录，导出复查同一顺序，文件内容取确认快照。selectionMustMatchEvenWhenCountIsUnchanged 验证两种范围及等量变更。 | 系统选择器与实机界面 |
| 5 异常标记 | RestoreJournal 只在确认标记不存在时放行，写入期间使用额外保护文件。异常、丢失或无法读取时保留原档。ReviewTest 和 RestoreCoordinatorTest 覆盖目录、丢失、损坏及重试。Root 延迟数据管理页的称重导航。 | 真机权限故障和页面切换 |
| 6 快照轮换 | 按数值时间和序号排序，从已有文件计算下一个序号。相同毫秒十次保存保留第 10 至 6 份，跨实例、不同原因和旧文件名用例通过。 | 生产存储介质故障 |
| 7 过期清理 | 只处理 exports 下 miweight-数字.csv 且超过 24 小时的文件。移除重复清理。验证新旧文件、无关 CSV、其他文件和快照。 | 系统主动回收缓存 |

## 运行记录

修复前把 ReviewTest.kt.txt 原样纳入 app/src/test/java/com/miweight/data/ReviewTest.kt，定向运行 5 项，3 项失败。修复后这 5 项全部通过。合成 CSV 和 FixtureTest 也已纳入正式测试集。故障注入调用实际恢复协调代码，存储写入由内存替身代替，测试未使用数据库。

执行 ./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug 成功。JUnit XML 汇总 79 项，失败、错误、跳过均为零。Lint 0 错误、16 警告。与首轮临时副本的 8 条警告逐项核对，差异为依赖和 Gradle 可更新版本提示。build.gradle.kts 与 wrapper 配置未变。git diff --check 通过。

构建产物在 app/build/outputs/apk/debug/app-debug.apk。结果见 app/build/test-results/testDebugUnitTest/ 和 app/build/reports/lint-results-debug.txt。未操作用户手机或真实备份。表内未覆盖项保持待验证，不能以 JVM 结果替代系统集成验收。

## 第二轮代码审查修复 · 2026-12-19

保持 2.1.1 / 5、Room 2 和 QINGHENG/1。IndependentTest.kt 原样纳入测试，修复前 7 项中 6 项失败，修复后全绿。ArchiveSafetyTest.kt 新增 10 项，覆盖以下边界。

| 问题 | 实现与复验 |
|---|---|
| 旧测量日期 | 手动补录和 CSV 接受 1900 年起的日期，归档支持负时间戳。1900、1969、1970 三组往返通过。迁移保护文件保留旧行，不重新计算。 |
| 生日纠错 | ProfileScreen、ProfileViewModel 和仓库限制新增资料生日不晚于今天。Snapshots 和 RestoreJournal 对应用自建文件使用本机解码，旧错误资料可先保存和回滚。外部文件仍严格校验。 |
| 容量 | 手动、蓝牙共用 ArchiveCapacity，按实际编码长度累计，含回收站。编辑、资料重算和删除时间也检查字节变化。新写入限制 50000 条和 32 MiB，超限不自动删除记录。既有超限数据可保存私有快照和回滚，外部完整备份和普通导入仍受限。 |
| 系统时间回拨 | 快照文件按已存在的最新时间和递增序号轮换，界面使用文件修改时间。保留五份后回拨一小时再保存，最新文件仍在。 |
| 外部文件 | ArchiveValidation 检查记录时间、测量时间、删除时间、原始读数和身体指标。含 NaN、无穷大、超范围数值或未来记录的合成归档拒绝。 |
| 密集记录 | ImportPlan 优先取去重键，按需建立秒级体重索引及时间、重量分桶。已有记录查重与朴素实现做顺序对照。 |

本轮执行 ./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug 成功，JUnit XML 汇总 96 项通过，0 失败、错误或跳过。Lint 0 错误、16 警告。git diff --check 通过。

同秒 500 条合成记录的 planImport 本地 JVM 测试预热 3 次、计时 10 次。原键命中中位数 0.304 ms、最大 0.957 ms。异键按 CSV 时间和重量匹配中位数 4.506 ms、最大 23.605 ms。两组均判重 500 条。数据仅覆盖内存预览，未测真实文件 I/O、手机或最坏分布。

未运行数据库测试、真机蓝牙或进程终止演练。真实迁移、真实 DAO 写入与系统交互仍待验证。没有提交、推送或安装。
