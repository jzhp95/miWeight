# 轻衡执行台账

初始状态仅交付计划。执行者逐项更新，状态取未实施、开发中、待验证、失败、已通过。证据列写报告相对路径与测试名。

| ID | 工作项 | 主要测试 | 状态 | 证据 |
|---|---|---|---|---|
| V211-1 | 恢复日志与启动保护 | RecoveryPolicyTest | 待验证 | [修复复验](review-2.1.1/FIXES.md) RestoreCoordinatorTest、RecoveryPolicyTest、ReviewTest。真实 Room 和进程中断未实测。 |
| V211-2 | 导入兼容与容量 | TransferBoundaryTest | 待验证 | [修复复验](review-2.1.1/FIXES.md) TransferBoundaryTest、ReviewTest、FixtureTest、CsvScopeTest。真实落库未实测。 |
| V211-3 | 分享最小化 | CsvScopeTest | 待验证 | [修复复验](review-2.1.1/FIXES.md) CsvScopeTest、ReviewTest、HistoryViewModel 编译产物检查。系统选择器授权与取消未实测。 |
| V220-1 | 目标算法 | GoalTest | 已通过 | GoalTest 13 项。80→75 当前 78 为 40%、差 3.00；60→65 当前 66 为已达到；80→75 当前 81 为 0%、差 6.00；80→75 当前 75.01 未达且低于 100%。不可表示日期不抛异常。真实界面未截图。 |
| V220-2 | 目标持久化与备份 | GoalArchiveTest | 待验证 | GoalArchiveTest 14 项。异常日期读档拒绝，合法过期目标可往返，容量增量在写入前拒绝且结束可释放。真实 Room 2→3 未执行。 |
| V220-3 | 目标界面 | GoalUiStateTest | 待验证 | GoalUiStateTest 15 项。失败后可再点保存，重建后须核对，结束清空草稿，取消恢复原值。页面、日期控件、键盘和真机旋转未测。 |
| V230-1 | 日聚合和移动均值 | DailyStatsTest | 已通过 | DailyStatsTest 10 项。样例日均仍为 72、71、73，软删后 71.33，按记录 72.80、按天 72.44。70.07 与 70.08 的日均显示 70.08。旧趋势传入固定时钟后，同日未来 1 秒不进摘要。真机曲线未截图。 |
| V230-2 | 周月对照 | PeriodReportTest | 已通过 | PeriodReportTest 10 项。完整 2024-02 对照整月 1 月，含 1 月 31 日，3 条、+1.00 kg。未完 3 月 10 日仍只对照 2 月 1–10 日。1–2 天写明「有效天数不足 3 天」。LocalDate.MIN 路由返回空且不抛异常。原先断言对照期止于 1 月 29 日，那是缺陷。翻页和进程重建未在真机执行。 |
| V230-3 | 图表与追溯 | ChartSelectionTest | 待验证 | ChartSelectionTest 10 项：5000 个连续等值日按 500 列抽稀后仍是 1 段；真实缺日仍断开；首日 89 kg 的平滑峰值留在 10 列抽稀里。报告逐日列表、返回后的选中日期、加载和失败重试未在真机执行。 |
| V240-1 | 标签与来源 | RecordTagsTest | 待验证 | RecordTagsTest 6 项通过。v1/v2 掩码为 0，QINGHENG/3 标签与目标一起往返，空腹与餐后互斥且可撤销，冲突不写入，摘要不含经期。真实 Room 3→4、详情和补录界面未实测。 |
| V240-2 | 历史筛选 | HistoryQueryTest | 待验证 | HistoryQueryTest 3 项通过。`%`、`_`、`'` 按字面匹配，日期含首尾，倒序不替换已有结果，回收站不进入结果。日期控件、筛选芯片和键盘未实测。 |
| V240-3 | 比较与报告分享 | ComparisonTest | 待验证 | ComparisonTest 3 项通过。逆序与正序同结果，体脂 20→19 为 −1.0 个百分点，无阻抗不补估值，分享文本与预览一致且不含备注、标签、姓名和地址。长按、系统返回和分享面板未实测。 |
| V250-1 | 设备路由 | DevicePolicyTest | 未实施 | — |
| V250-2 | 同步记账 | SyncSummaryTest | 未实施 | — |
| V250-3 | 排障界面 | DeviceStatusTest | 未实施 | — |
| V260-1 | 日历与日程算法 | ReminderScheduleTest | 未实施 | — |
| V260-2 | 提醒交付 | ReminderDeliveryTest | 未实施 | — |
| V260-3 | 桌面组件 | WidgetModelTest | 未实施 | — |
| V270-1 | 口令封装 | ProtectedArchiveTest | 未实施 | — |
| V270-2 | 导出与只读检查 | BackupFlowTest | 未实施 | — |
| V270-3 | 数据边界说明 | PrivacyCopyTest | 未实施 | — |
| V280-1 | 数据迁移与归属 | MemberMigrationTest | 未实施 | — |
| V280-2 | 隔离与切换 | MemberScopeTest | 未实施 | — |
| V280-3 | 待确认与重分配 | AssignmentPolicyTest | 未实施 | — |
| V280-4 | 家庭备份 | FamilyArchiveTest | 未实施 | — |
| V290-1 | 深色与阅读 | AccessibleSummaryTest | 未实施 | — |
| V290-2 | 长历史性能 | LargeHistoryTest | 未实施 | — |
| V290-3 | 版本回归与发布说明 | ArchiveCompatibilityTest | 未实施 | — |

## 2.1.1 首轮实施自测（修复前）

versionName 2.1.1，versionCode 5。Room 仍为 2，归档仍为 QINGHENG/1。全量 `./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 通过：63 项单元测试，0 失败、0 错误、0 跳过；lint 0 错误。未提交、未推送、未安装、未接触 phone-backups。下一版接续点为 2.2.0，须经确认后再做。

## 2.1.1 修复复验

7 项代码修复已完成。79 项 JVM 测试通过，Debug 构建成功，Lint 0 错误、16 警告。保留待验证状态，详见 [修复与证据](review-2.1.1/FIXES.md)。未执行真机、真实数据库和系统授权验收。

## 2.1.1 第二轮复验

[六项问题复验记录](review-2.1.1/FIXES.md) 已更新。IndependentTest 和 ArchiveSafetyTest 共 17 项通过，全量 96 项通过。维持真实设备和数据库验证待办。未进入 2.2.0。

## 2.2.0 实施

versionName 2.2.0，versionCode 6。基线提交 fc39c1c（2.1.1）。Room 3，迁移顺序 1→2、2→3，新增表 weight_goal（单行 id=1）。归档写入 QINGHENG/2，仍可读 QINGHENG/1。恢复日志标记仍为 QINGHENG/1。全量 `./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 通过：126 项单元测试，0 失败、0 错误、0 跳过。Lint 报告末行 0 错误、10 警告，均在既有 targetSdk、Manifest、Gradle 与依赖版本行，目标源码无警告。台账 2.1.1 记录为 16 警告；本轮以 lint-results-debug.txt 合计为准，不把数量下降写成已修复。产物 app/build/outputs/apk/debug/app-debug.apk。未提交、未推送、未安装、未接触 phone-backups。真实 Room 迁移、进程中断、设备旋转、日期控件、数字键盘、蓝牙和系统选择器保持待验证。下一版接续点为 2.3.0，须经确认后再做。

## 2.2.0 验收修复

对照 [独立验收](review-2.2.0/README.md) 修了 8 项。全量 `./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 通过：138 项，0 失败、0 错误、0 跳过。Lint 末行 0 错误、10 警告，仍是既有 SDK、Manifest、Gradle 和依赖提示。验收记录中的 8 警告与本次 10 警告不是同一份报告，不把数量变化写成已修复。原独立探针 11 项里 9 项通过；`acceptedGoalCanCrashProgress` 和 `goalMustNotPushAtLimitArchiveOverCap` 仍按修复前的故障断言编写，正式测试改测读档拒绝、已存异常值可降级，以及写入前容量判断。未提交、未推送、未安装、未接触 phone-backups。真实迁移和真机仍待验证。未进入 2.3.0。

## 2.2.0 第二轮验收修复 · 2026-12-20

[第二轮报告](review-2.2.0/RECHECK.md)的 7 个失败用例已在修复前复现。原 18 项已纳入 app/src/test/java/com/miweight/ui/GoalRecheckTest.kt，另补 4 项。后续直接运行正式测试，不再复制报告中的同名文件。

- QINGHENG/2 与 Room 字段不变。旧目标没有创建地时区，无法精确还原当地日期。归档与保留原截止日的编辑按 UTC−12 推算最早可能创建日，拒绝明显倒置日期。新建或修改截止日按当前设备所在时区校验。读入、外部导出、私有快照和恢复日志跨时区用例通过。
- 日期控件与校验统一使用 1900 至 2100 年。异常日期可清除或重选。已有目标编辑期间收到第一条记录也要核对，空历史新建补录仍可继续。
- 进入编辑即保留原目标快照，重建后仍可检测冲突。冲突时禁用保存，用户可以放弃草稿载入最新目标。仓库锁内再次比较原目标和最新读数。

本地运行 `./gradlew --offline --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 成功，160 项通过，失败、错误和跳过均为 0，含 22 项第二轮回归。Lint 0 错误、10 警告。未验证真实 Room 迁移、系统进程重建和手机交互。未安装、提交或推送。

## 2.3.0 实施

versionName 2.3.0，versionCode 7。Room 仍为 3，迁移顺序仍是 1→2、2→3。归档仍写入 QINGHENG/2，仍可读 QINGHENG/1。恢复日志标记仍为 QINGHENG/1。本版不写数据库，只读派生。

全量 `./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 通过：184 项，0 失败、0 错误、0 跳过。其中 DailyStatsTest 9、PeriodReportTest 8、ChartSelectionTest 7。Lint 末行 0 错误、10 警告，仍是既有 targetSdk、Manifest、Gradle 与依赖版本，新增源码无警告。不把警告数量不变写成已修复。产物 app/build/outputs/apk/debug/app-debug.apk。

旧趋势图仍是每半天最后一条，摘要仍含窗口内全部有效记录。新增日均按天等权，标题区分「按记录」和「按天」。未提交、未推送、未安装、未接触 phone-backups。真实 Room 迁移、进程中断、图表点按、日历、滚动、旋转、系统返回、日期控件、键盘、蓝牙和系统选择器保持待验证。下一版接续点为 2.4.0，须经确认后再做。

## 2.3.0 验收修复 · 2026-12-20

对照独立验收的 8 项缺陷做了修复，仍停在 2.3.0。未进入 2.4.0。

- 完整周期的对照期取上一整段。未完周期仍按已经过的天数截断。LocalDate.MIN / MAX 的路由和翻页不再抛 DateTimeException，页面使用「报告日期无效，返回后重选」。
- 抽稀先按真实缺日分段，段内同时保留日均和 7 日均线的首尾与极值。被丢掉的日期不再把同一段切成断线。点击仍查完整序列。
- 同设备、同秤端时间、同体重的迟到阻抗在静默超过 8 秒后仍视为同一次称重：有已存体重行则补阻抗，否则不另插一行。没有秤端时间时，安静 8 秒后仍是新称重，补全窗口也不被重复帧延长。
- 日均先按十进制累加，显示时再四舍五入。70.07 与 70.08 为 70.08。已发布的 72.80、72.44、71.33 未改。
- 原趋势和日均共用可刷新时钟与显式时区。同日里晚于时钟的记录不进入两边。分钟时钟落后时取较新的墙钟，避免刚写入的读数短时消失。原摘要标题改为「按记录」。
- 报告写出两期天数和条数。对照期只有 1–2 天时说明「有效天数不足 3 天」，不再只写「环比 —」。查看明细列出本期每一个记录日。选中日期放在 SavedStateHandle，进入记录详情前不清空。读取失败可重试，并在本地午夜重算未完周期。以上界面未在真机点过。
- 四个指标和两期窗口在后台一次分组。趋势图按点的下标取横坐标。5 万条的耗时没有当作达标证据，真机掉帧未测。

全量 `./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 通过：200 项，0 失败、0 错误、0 跳过。Lint 末行 0 错误、10 警告，仍是既有 targetSdk、Manifest、Gradle 与依赖版本。不把警告数量不变写成已修复。未提交、未推送、未安装、未接触 phone-backups。真实 Room、进程中断、蓝牙收包时刻、图表点按、滚动、旋转和系统返回仍待验证。

## 2.3.0 第二轮修复 · 2026-12-21

对照[复验报告](review-2.3.0/RECHECK.md)处理 6 项。可靠秤端时间下，按设备、时间、原始重量和单位识别同一次测量，先核对身份再处理下秤间隔。历史同步和迟到广播通过原 dedupKey 索引查重，持锁检查回收站、容量和已有阻抗。无秤端时间的记录继续限制补写窗口。不自动合并既存重复历史。未改 Room 版本、表结构和备份格式。

原趋势与日均共用十进制均值及显示舍入。首页从同一时刻生成本地日期和过滤截止时间，报告用实际时刻计算距下次午夜的延时，每分钟检查时区变化。报告流使用 collectLatest 取消旧计算，汇总和明细共用记录、时区和时刻快照，读取失败时清除旧报告并保留重试入口。

复验用例已适配新的时间接口并加入 app/src/test/java/com/miweight/ui/Recheck230Test.kt，不再复制旧版同名文件。原 17 项和新增的下秤边界、去重键、断流重试共 20 项通过。5 万条四指标聚合 5 次中位数 12.27 ms，仅为 JVM 计算采样。执行 `./gradlew --offline --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 成功，220 项通过，失败、错误和跳过均为 0。Lint 0 错误、10 警告。已检查 Room 生成查询与绑定，未运行真实数据库测试。实际蓝牙收包、真机界面及系统时区切换仍待验证。未提交、推送或安装。

## 2.4.0 实施

versionName 2.4.0，versionCode 8。候选包 `app/build/outputs/apk/debug/app-debug.apk` 的包信息为 versionCode 8、versionName 2.4.0。Room 4，迁移顺序 1→2、2→3、3→4。measurements 增加 `tagsMask INTEGER NOT NULL DEFAULT 0`。归档写入 QINGHENG/3，仍可读 QINGHENG/1 与冻结的 QINGHENG/2。恢复日志标记仍为 QINGHENG/1。3→4 在 ALTER 前按旧行写 QINGHENG/2 快照，标签按 0。真实 SQLite 迁移未执行。

`./gradlew --offline :app:testDebugUnitTest`、`:app:lintDebug` 和 `:app:assembleDebug` 均成功。最终测试 232 项，0 失败、0 错误、0 跳过。其中 RecordTagsTest 6、HistoryQueryTest 3、ComparisonTest 3，GoalArchiveTest 仍为 14。Lint 末行 0 错误、10 警告，仍是既有 targetSdk、Manifest、Gradle 与依赖版本，新增源码无警告。不把警告数量不变写成已修复。Kotlin 关于 JDK 25 降到 JVM 24 的提示不是失败。

改动路径：`app/build.gradle.kts`，`RecordTags.kt`，`HistoryQuery.kt`，`Comparison.kt`，`CompareScreen.kt`，`MeasurementEntity.kt`，`AppDatabase.kt`，`Archive.kt`，`LegacyRows.kt`，`Snapshots.kt`，`Csv.kt`，`ImportPlan.kt`，`ScaleRepository.kt`，`HistoryScreen.kt`，`ManualMeasurementScreen.kt`，`DetailScreen.kt`，`ReportScreen.kt`，`Root.kt`，`ViewModels.kt`，`GoalArchiveTest.kt`，`RecordTagsTest.kt`，`HistoryQueryTest.kt`，`ComparisonTest.kt`，`qingheng-v2-goal.qh`，`qingheng-v2-nogoal.qh`。

历史可按备注、日期、时段、来源、标签和有无体脂取交集。同一条记录可多选标签，空腹与餐后不能同时留下。秤测和 CSV 记录只能改备注和标签。对比按测量时间和 id 排序，差为后减前。报告和对比先预览同一段纯文本，确认后才走 ACTION_SEND，确认前不写外部文件。

未提交、未推送、未安装、未接触 phone-backups。真实 Room 3→4、进程中断、文件选择器、日期控件、键盘、旋转、图表点按、长按选择、系统返回、分享面板和蓝牙保持待验证。下一版接续点为 2.5.0，须经确认后再做。

## 2.4.0 验收修复与复测 · 2026-12-21

[首次验收](review-2.4.0/README.md)中的 9 项已修改。复测直接运行仓库的 `app/src/test/java/com/miweight/ui/Acceptance240Test.kt`，保留首次验收的文本附件用于追溯。

- 1–3。历史查询即时更新，日期重置共用同一状态，计算中禁用导出。按确认条件和时区在锁内重取筛选结果，逐条校验，拒绝相同数量换记录、软删、标签变化及跨时区确认。「我的」仍为全量导出。
- 4、8、9。报告按选中指标生成预览，对比显示单位。预览可滚动，启动分享失败可重试。历史筛选项支持换行并提供选中语义。对比用两个绑定参数单次查询未删除记录，区分加载、缺失和读取失败。
- 5–7。完整恢复按源格式计算容量。备份优先写 v3，仅在空标签导致 v3 超出 32 MiB 且旧格式可无损容纳时回退，v1 还要求没有目标。上限不变，临界旧数据添加标签前可能需要清理空间。仅改注释保留原时间及去重键。外部备份拒绝超过 500 字的备注，私有回滚快照保留原读取策略。

执行 `./gradlew --offline --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 成功。249 项通过，含 17 项针对性回归，失败、错误、跳过均为 0。Lint 0 错误、10 条既有警告。检查生成的建表语句，tagsMask 默认值为 0。32 MiB 样本验证了解码、容量判断和重新编码。按本地数据库约束未运行 Room 迁移、写库及恢复测试。小屏、读屏、输入、系统分享、时区切换与蓝牙仍待真机验证。未安装或改动手机数据。
