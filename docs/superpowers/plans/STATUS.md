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
| V280-1 | 数据迁移与归属 | MemberMigrationTest | 待验证 | 2 项通过。合成 v3 逐行保留，主人键兼容，名称及归档限制。Room 迁移待测。 |
| V280-2 | 隔离与切换 | MemberScopeTest | 待验证 | 4 项通过。成员流、导出校验、提醒及目标草稿。切换首帧、通知与桌面待测。 |
| V280-3 | 待确认与重分配 | AssignmentPolicyTest | 待验证 | 2 项通过。样本数、时间窗、边界、冲突、重复确认及清除旧估算。真实秤待测。 |
| V280-4 | 家庭备份 | FamilyArchiveTest | 待验证 | 5 项通过。明文及口令往返、非法归属、限定合并、CSV、日志恢复。实际写库待测。 |
| V290-1 | 深色与阅读 | AccessibleSummaryTest | 待验证 | 2 项读数与方向测试通过，6 种预览配置已编译，读屏和实机布局待测。 |
| V290-2 | 长历史性能 | LargeHistoryTest | 待验证 | 5 项通过，含 5 万行、查重、取消和抽样。[原始测量](review-2.9.0/PERFORMANCE.md)，真机待测。 |
| V290-3 | 版本回归与发布说明 | ArchiveCompatibilityTest | 待验证 | 3 项旧格式和损坏文件测试通过。[候选说明](review-2.9.0/RELEASE.md)，升级实测待验证。 |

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

## 2.5.0 设备选择、同步结果与排障 · 2026-12-21

基于 main 的 df6c1af，开工时工作区干净。app/build.gradle.kts 改为 2.5.0 / 9。未引入依赖、权限、后台服务或配置开关。生产源码路径相对 app/src/main/java/com/miweight，测试路径相对 app/src/test/java/com/miweight。

### V250-1 设备路由

- ble/DevicePolicy.kt、ble/ScaleRepository.kt、data/DeviceStore.kt。设备地址规范化，按常用、最近出现、信号强度排序。使用扫描事件的单调时钟，超过 30 秒淘汰，拒绝倒序的旧广播。单台未绑定时保留自动记录，在处理前留 600 ms 收集同时到达的广播并复查。多台时必须确认常用秤，已经开始的称重只继续接收原秤。常用设备离线时不转到其他设备。用户仍可手动点选其他设备同步其历史。
- 常用地址由应用单例仓库持有的独立 Preferences DataStore 写入 noBackupFilesDir。加载失败暂停接收，可重试。取消常用不清记录。复核 MiWeightApplication.kt 的恢复后 arm 和前后台入口，沿用现有仓库生命周期。
- ble/DevicePolicyTest.kt 共 6 项，覆盖同名、地址去重、弱信号优先、离线、30 秒边界、会话中第二台秤出现、同地址重连和旧令牌。

### V250-2 同步记账

- ble/SyncProgress.kt、ble/SyncSummary.kt、ble/ScaleSession.kt、ble/ScaleRepository.kt。每次连接捕获设备和令牌，回调入口与队列取出时均校验。仅 counted 历史帧进入分母，先登记待处理，再按实际存储结果归类。新增和原记录补全阻抗分开。确认仍由原协议结束信号触发，取消、退后台、数量不符、待写、无效或写入失败均阻止确认。重试沿用原去重键。最近一次结果仅存内存。
- ble/SyncSummaryTest.kt 共 4 项。10 帧中新增 5、更新 1、重复 2、无效 1、失败 1，待写清零仍为部分成功。另测未完成的末帧、重复结束、取消、超时、非计数写入异常及退后台。

### V250-3 设备页

- ui/Root.kt、ui/MeasureScreen.kt、ui/AccountScreen.kt、ui/DeviceScreen.kt、ui/DeviceStatus.kt、ui/ViewModels.kt。今天的蓝牙图标和我的体脂秤进入 devices。支持授权与设置返回复查、开启蓝牙、重新扫描、设备详情、常用设置、手动同步、取消、重试、预览后复制诊断。沿用 ui/MeasurementStatus.kt 的单条记录文案，设备会话另行展示。
- ui/DeviceStatusTest.kt 共 3 项。验证缺权限优先、永久拒绝、取消保留新增数、断开重试，以及诊断不回显合成地址、体重、姓名或原始帧。连接日志去掉地址、报文字节和未处理异常。

### 验证与限制

首次定向运行在编译测试时按预期失败，缺少 selectDevice、SyncLedger、DeviceAction。补充会话锁定及过期广播断言时也先确认测试失败。实现后执行以下命令，定向 13 项通过。

```sh
./gradlew --offline :app:testDebugUnitTest --tests com.miweight.ble.DevicePolicyTest --tests com.miweight.ble.SyncSummaryTest --tests com.miweight.ui.DeviceStatusTest
./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

全量命令退出码 0。JUnit XML 共 262 项，失败、错误、跳过均为 0。首次全量发现 1 条新增 UseKtx，改用 toUri 后重跑，Lint 0 错误、10 条警告，逐条与 2.4.0 工作区基线一致。aapt 核对 app/build/outputs/apk/debug/app-debug.apk 为 com.miweight，versionName 2.5.0，versionCode 9。git diff --check 通过。

- G01、G02、G04、G05、G10、G11 沿用全量 JVM 回归。Room 4、迁移链、QINGHENG/1～3 读写、CSV 及两处导出确认入口未变。检查本机 Docker MySQL 正在运行。生产 Room 与 MySQL 不同，未执行数据库测试、实际恢复及文件选择器测试。
- G03、G06、G07、G12 有状态机、诊断文本测试与入口静态核查。实际蓝牙、DataStore 持久化、进程终止、权限与剪贴板待验证。成员、提醒和组件尚未引入，不适用。
- G08 未做真机截图、横屏、小屏、大字或读屏操作。G09 在 arm64、JDK 21 上沿用 Acceptance240Test 的合成筛选采样，0、1、500、50000 条各 5 轮中位数约 0.002、0.005、0.64、23.78 ms。未计数据库、蓝牙吞吐、界面耗时或峰值内存。
- 真机待验路径为今天 → 我的体脂秤 → 拒绝权限与设置返回 → 唤醒两台秤 → 选择弱信号常用秤 → 常用秤离线 → 重新唤醒并同步 → 中途取消、断开、退后台后重试 → 检查已存记录和秤端确认 → 预览、取消、确认复制 → 重启核对偏好与摘要。还需核对手动指定另一台秤的历史同步和取消常用后记录保持不变。
- 未操作手机、真实备份，未提交、推送或发布。下版接续点为 2.6.0 称重日历、习惯提醒与桌面组件。

## 2.6.0 称重日历、习惯提醒与桌面组件 · 2026-12-21

从本地 2.5.0 / 9 继续实施，HEAD 仍为 df6c1af。保留未提交的 2.5.0 工作，当前候选包含两版变更。app/build.gradle.kts 升为 2.6.0 / 10。以下源码路径相对 app/src/main/java/com/miweight。

### V260-1 日历与日程

复用 ui/TrendsScreen.kt 中现有日历及日期明细。ui/Streak.kt 按有效自然日去重，按所选月统计完成天数，当前连续允许从昨天起算，最长连续覆盖全部历史。data/ReminderSchedule.kt 使用本地日期，严格计算未来时刻，夏令时空洞移动到首个有效时刻，重叠取较早偏移。StreakTest 2 项、ReminderScheduleTest 4 项通过。

### V260-2 本地提醒

ui/AccountScreen.kt、ui/Root.kt、ui/ReminderScreen.kt、MainActivity.kt、MiWeightApplication.kt、ReminderReceiver.kt、data/ReminderStore.kt、data/ReminderDelivery.kt、AndroidManifest.xml 和 res/drawable/ic_reminder.xml。保存时才申请通知权限，拒绝保留当前页面草稿。独立 DataStore 位于 noBackupFilesDir，星期、时间、代次和已处理日期不进用户备份。单次非精确闹钟，系统可能延迟。前台启动、开机、升级、时间与时区变化重新调度。换日广播仅刷新组件，避免替换午夜待送提醒。

保存、删除和接收串行处理。新代次写入前保留旧闹钟，落盘失败取消新闹钟。接收先排下次，再检查计划与当天记录。当天已记录或记录不可读时跳过；发送前先持久化已处理日期，防止通知重复。若此后进程被杀，当次可能漏发。ReminderDeliveryTest 7 项通过，含重复、跨日、旧代次、时间不符、权限撤销、标记失败、记录删除和删除计划后的模拟回调。真实系统调度与重启未测。

### V260-3 桌面组件

TodayWidget.kt、ui/WidgetModel.kt、data/MeasurementDao.kt、ble/ScaleRepository.kt、res/layout/widget_today.xml、res/xml 与 res/xml-v31 下的 today_widget.xml、res/drawable/widget_surface.xml、res/values/strings.xml。组件只显示日期与当天状态，读取失败显示「打开轻衡查看」。点击和通知共用显式不可变 PendingIntent。新增、修改、移入回收站、撤销、合并、恢复后合并刷新请求。存在组件时才安排下一次本地午夜刷新。WidgetModelTest 3 项通过。核对 Room 生成 SELECT EXISTS 绑定日初与当前时间，排除已删除行。无日期索引时无匹配可能扫描全表，未增加索引或更改库版本。

### 本地证据与待验

首次定向编译测试因缺少 Streak、nextOccurrence、ReminderSchedule 和 todayWindow 按预期失败。实现后首批 14 项定向通过，再增加 2 项交付异常测试。最终全量包含 16 项本版测试。

```sh
./gradlew --offline :app:testDebugUnitTest --tests com.miweight.data.ReminderScheduleTest --tests com.miweight.ui.StreakTest --tests com.miweight.data.ReminderDeliveryTest --tests com.miweight.ui.WidgetModelTest
./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

- 全量退出码 0，JUnit XML 278 项，失败、错误、跳过均为 0。首轮 Lint 新增 targetCellWidth 和 targetCellHeight 两项兼容警告，拆分 Android 12 资源后复跑 0 错误、10 条既有警告。aapt 确认 app/build/outputs/apk/debug/app-debug.apk 为 com.miweight 2.6.0 / 10，两个接收器、通知和开机权限存在，无精确闹钟权限。git diff --check 通过。
- G01、G02、G04、G05、G06、G10、G11 复用全量 JVM 逻辑测试及静态核对。Room 4、旧备份 QINGHENG/1～3、CSV 和导出确认入口未改变。本机 Docker MySQL 已运行，无法代验生产 Room，未执行数据库测试。实际迁移、恢复、文件选择器及蓝牙仍待验证。
- G03、G07、G08、G12 复核入口、隐私文案、过期代次与异常路径。未用合成截图替代真机。待手验趋势翻月和日期明细、提醒拒绝后再授权、旋转、编辑替换、删除重启、系统延迟、跨时区、通知冷暖启动、桌面 2×1 尺寸及删除末条后刷新。另验小屏、大字、横屏、深色与读屏。家庭成员尚未引入。
- G09 在 arm64、JDK 21 运行既有合成历史筛选，0、1、500、50000 行各 5 轮中位数约 0.002、0.005、0.90、17.41 ms。此为历史筛选采样，未实测桌面刷新耗时、日历渲染、数据库和峰值内存。
- 未提交、推送、安装或操作用户备份。下版接续点为 2.7.0 备份隐私与恢复演练。

## 2.7.0 备份隐私与恢复演练 · 2026-12-21

从 main 1d58563、2.6.0 / 10 的干净工作区实施。app/build.gradle.kts 改为 2.7.0 / 11。沿用已有 JCA、Compose、SAF 和 JUnit。源码路径相对 app/src/main/java/com/miweight。

### V270-1 口令封装

data/ProtectedArchive.kt 新增 QHE1。文件头为 4 字节标识、16 字节随机盐、12 字节随机 nonce，完整头作为 AAD。使用 PBKDF2WithHmacSHA256、600000 次、256 位密钥、AES/GCM/NoPadding 及 128 位认证标签。只在认证完成后调用 ArchiveCodec。口令原文比较，12 至 128 个 Unicode 码点，禁止全空白。清除调用方传入的口令数组、派生规格和临时密钥数组。外层最多 34 MiB，保留内层 32 MiB 与 50000 条限制。Archive.kt 和 Snapshots.kt 未改，沿用 2.4.0 临界无损编码策略与本机私有 .qh 快照。

ProtectedArchiveTest 6 项覆盖中英文与补充字符、空格、独立 JCA 解读、随机性、错误口令、截断、各段变更、超限及分块短读。仅有 JVM 互读证据。参考 Android [SecretKeyFactory](https://developer.android.com/reference/javax/crypto/SecretKeyFactory) 和 [Cipher](https://developer.android.com/reference/javax/crypto/Cipher) 文档。API 26 与目标 API 36 的实际跨机互读仍待验证。

### V270-2 导出与检查

ui/DataViewModel.kt、ui/SettingsScreen.kt、ui/BackupFlow.kt、ui/BackupDialogs.kt。新建完整备份先校验内层内容并加密，再启动文件选择器。只保留密文等待结果。取消不显示成功，若进程重建丢失密文则重新输入并按当时数据生成。写入后对文件逐字节回读，区分已校验、无法回读、不一致、只读、权限不足和空间不足。口令框不使用可保存状态，切后台清空输入并取消敏感计算。已解锁的导入预览切后台作废。

旧明文 .qh 和新 .qhe 以文件头识别。导入预览和仅检查共享解析。检查只返回格式、保护状态、有效和回收站数量、目标有无及容量判断，不调用原数据读取回调，不提供合并、覆盖按钮，也不承诺实际存储空间足够。BackupFlowTest 7 项。含目标、标签及回收站的样本首次误将旧样本已删除行当成有效行，修正合成数据后按 1 条有效、1 条回收站重新验证通过。未更改旧样本文件。

### V270-3 数据与隐私

ui/AccountScreen.kt、ui/Root.kt、ui/PrivacyScreen.kt 增加「我的 → 数据与隐私」。PrivacyCopyTest 1 项检查本机数据、CSV 与分享、加密文件、快照和系统备份说明。解析合并后的 AndroidManifest.xml，allowBackup 仍为 true，无 INTERNET 权限。FileProvider 未导出，允许临时 URI 授权，res/xml/file_paths.xml 仅含 cache-path exports/。核对 ViewModels.kt 的 CSV 分享使用单文件只读授权。未修改系统备份、权限与迁移范围。

### 复测与待验

首次定向编译因缺少 ProtectedArchive、备份流程和隐私映射而预期失败。下列两条命令最终退出码均为 0。

```sh
./gradlew --offline :app:testDebugUnitTest --tests com.miweight.data.ProtectedArchiveTest --tests com.miweight.ui.BackupFlowTest --tests com.miweight.ui.PrivacyCopyTest
./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

- 定向 14 项。全量 JUnit XML 292 项，0 失败、0 错误、0 跳过。Lint 0 错误、10 条原有警告。aapt 确认 app/build/outputs/apk/debug/app-debug.apk 的包名 com.miweight，2.7.0 / 11。git diff --check 通过。
- G01、G02、G05、G06、G10、G11、G12 沿用既有逻辑测试和静态核对。Room 4、QINGHENG/1～3、恢复日志和 CSV 契约不变。已检查本机 Docker MySQL 正在运行，不能代验 Room，未执行数据库测试或操作手机数据。蓝牙、通知、桌面组件、实际写库与恢复中断均未做真机验证。成员尚未引入。
- G03、G04、G07、G08 具备纯逻辑与静态证据。仍需真机检查选择器取消、切后台、进程重建、口令输入法、旋转与大字、只读和磁盘不足、SAF 回读、旧文件与加密文件的只读检查和导入确认。用合成数据操作，避免覆盖真实记录。
- G09 arm64、JDK 21，既有历史筛选 0、1、500、50000 条 5 轮中位数约 0.002、0.006、0.57、16.15 ms。加密导出和解密会在内存中处理整个文件，低内存手机上的峰值内存与口令派生耗时待测。
- 尚未提交、推送或安装。下版接续点为 2.8.0 家庭成员与称重归属。

## 2.8.0 家庭成员与称重归属 · 2026-12-21

基线为 main 的 d9923d1（2.7.0）。本地工作区在 app/build.gradle.kts 升到 2.8.0 / 12。未新增权限、外部服务或配置开关。成员只分组，无身份鉴别。未提交、推送、安装或使用真实手机记录。

### 实施与兼容性

以下源码路径相对 app/src/main/java/com/miweight。测试同名包位于 app/src/test/java。

- V280-1 启动经 MiWeightApplication、ble/ScaleRepository、data/AppDatabase 和 LegacyRows。注册 1→2→3→4→5。旧恢复日志先检查版本再按旧结构回写，校验不匹配则阻断。4→5 保存 v3 快照，原 DataStore 资料和旧目标归主人，旧记录不改编号、键和原帧。对照 KSP 生成的 AppDatabase_Impl，members 的 displayName 唯一，weight_goal 主键为 memberId，measurements.memberId 可空且默认 1，增加成员、删除时间、测量时间联合索引。沿用全局去重键唯一索引，不新增外键。
- V280-2 我的 → 家庭成员以及今天顶部连接 ui/MemberScreen、Root 和 ViewModels。data/MemberEntity、MemberDao、MeasurementDao、GoalDao 及各页面按成员读取，切换清空旧导航和页面状态。DeviceStore 在本机保存选择。ReminderReceiver、ReminderStore、ReminderDelivery 及 ui/ReminderScreen 沿用本机一个提醒，绑定保存者，替换他人提醒前提示。多人桌面隐藏记录状态。
- V280-3 称重完成或今天 → 待确认，详情 → 重新分配。ui/WeighScreen、AssignmentScreen、DetailScreen 连接 ble/AssignmentPolicy 和 ScaleRepository。仅有主人时保持自动入账，其他成员即使全部归档也须确认。打开单条记录时查询活跃成员近 30 天各最近 5 条。至少 3 条且唯一中位数相差不超过 2 kg 才给建议。快照后事务复核原归属并按新成员重算。
- V280-4 我的 → 数据管理 → 全部成员备份、仅检查、恢复和 CSV。ui/DataViewModel、SettingsScreen、BackupFlow、BackupDialogs 连接 data/Archive、ArchiveCapacity、ImportPlan 和 Snapshots。读取 v1…4 与 QHE1，默认写 QHE1 包裹 v4。仅默认名称且只有主人、所有记录归主人、容量临界时允许无损沿用旧格式。v4 仅全量恢复，旧包完整恢复替换为单主人，合并和 CSV 先选成员。恢复后返回主人并清旧提醒。自动快照为本机私有明文，最多 5 份。
- 改编码前用 2.7.0 写出的合成样本 app/src/test/resources/qingheng-v3-family.qh，SHA-256 为 61d026ed7bb6ada43c6164ab63b534d3a1883691db052eeb2b83476743a47f5f。含软删、标签、原帧和目标。新增测试初次编译缺成员类型和方法，之后补测非主人目标编辑出现草稿丢失成员编号，已修复并复测。

### 复测与手验边界

```sh
./gradlew --offline :app:testDebugUnitTest --tests com.miweight.data.MemberMigrationTest --tests com.miweight.ui.MemberScopeTest --tests com.miweight.ble.AssignmentPolicyTest --tests com.miweight.data.FamilyArchiveTest
./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

两条命令均退出 0。定向 13 项通过，全量 305 项通过，0 失败、0 错误、0 跳过。JUnit XML 位于 app/build/test-results/testDebugUnitTest/。app/build/reports/lint-results-debug.txt 为 0 错误、10 条原有警告，与基线逐条一致。git diff --check 通过。aapt 核验 app/build/outputs/apk/debug/app-debug.apk 为 com.miweight 2.8.0 / 12。

- G01、G02 沿用空状态、日期与固定时钟单测。待在无资料的新成员下观察首页、跨日和未来时间处理。
- G03、G08 无界面截图。待用合成成员 A、B 在 320/360dp、横屏、大字号、读屏下反复执行 A→B→A，检查首帧、旋转、草稿、双击保存、选择器取消和称重打断。
- G04、G05、G10、G12 具备字节往返、临时目录日志回滚、过期请求、合并去重、KSP 和迁移 SQL 静态证据。已确认本机 Docker MySQL 运行中，无法替代 Android Room，未执行数据库测试。实际逐版迁移、空间不足、恢复进程被杀、归档和撤销、软删和永久删除均待实测。
- G06 已跑去重和归属逻辑。待实秤验证广播再同步同一帧、先确认后补阻抗、断线重连和权限拒绝。
- G07、G11 导出范围、隐私文案和提醒绑定有单测。待验证两处导出入口、系统分享、桌面刷新、归档后闹钟取消和真实通知。建议使用不同成员的合成备注及标签核对。
- G09 arm64、Temurin 21.0.13，已有历史筛选测试 0、1、500、50000 行中位耗时为 0.0017、0.0048、0.75、8.47 ms。未测家庭备份、建议查询在手机上的峰值内存及耗时。
- 候选包不代表发布验收。回退前须保留升级前旧版备份和新增数据，不能让旧程序直接打开 Room 5。下一版接续 2.9.0 深色与阅读、长历史性能、回归与发布说明。

## 2.9.0 可访问性、性能与交付收口 · 2026-12-22

从 main 的 e471899 实施 V290-1～3。版本 2.9.0 / 13，未安装、提交、推送或发布。未操作手机数据。详见[候选说明](review-2.9.0/RELEASE.md)与[性能测量](review-2.9.0/PERFORMANCE.md)。

- 深色和阅读改动在 ui/theme/Theme.kt、res/values-night、ui/ChartData.kt、TrendsScreen、MeasureScreen、WeighScreen、HistoryScreen、CompositionRing、Components、DetailScreen、ReportScreen 和各页面配色。ui/ReadingPreviews.kt 使用合成示例。
- 长历史优化涉及 ui/JournalData、HistoryQuery、ViewModels、DataViewModel、TrendsScreen 和 data/ImportPlan。初次新增测试因缺少 spoken、sampledReadings、dailyPlot 而预期编译失败。修复后定向 10 项通过。
- app/build.gradle.kts 递增版本，AccountScreen 从包信息读取。Manifest、Room 和归档格式沿用原有实现。全量 JUnit XML 315 项，0 失败、0 错误、0 跳过。Lint 0 错误、10 条原有警告，逐条对照无新增。两条命令均退出 0，git diff --check 通过。

```sh
./gradlew --offline :app:testDebugUnitTest --tests com.miweight.ui.LargeHistoryTest --tests com.miweight.ui.AccessibleSummaryTest --tests com.miweight.data.ArchiveCompatibilityTest
./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

报告位于 app/build/test-results/testDebugUnitTest/ 和 app/build/reports/lint-results-debug.txt。本轮规划止于 2.9.0，下一步为补齐下列设备和交互验证。

## 2.9.1 代码审查修复 · 2026-12-22

工作区承接尚未提交的 2.9.0，versionCode 14。Room 5、备份 v4、权限和调试签名沿用原有方案。没有更改手机或历史数据。

- 旧备份合并按设备、秤上时间、原始重量和单位核查物理记录。阻抗不同也能识别同一次称重，跨成员、待确认和回收站命中均拒绝新增。主人旧手动及 CSV 键只在比较时统一前缀，保留原记录和备注差异。复现脚本从新增 1 条变为冲突 1 条、新增 0 条。
- 完整恢复在提交前记录待清理状态。若仍有回滚标记则恢复原数据，否则只补做提醒清理、返回主人。清理失败阻断使用，重试无需再次换库。提醒查询释放提醒锁后再等待存储，投递时复核代次。
- 疑似重复列表保留最近 8 条快速匹配，密集数据按重量范围索引查询。高精度样本为同秒 5 万行、10 组相邻重量分别加极小偏移。同一 JVM 复现脚本两次独立运行的查重单次耗时分别为修复前 17046.68 ms、修复后 48.35 ms，均得到 49990 对。全量测试中该样本耗时 64.61 ms。属于合成压力场景，未在手机上测量。
- 趋势定时刷新保留原图表、日历和明细，按日期与早晚时段恢复选中点。变更指标、区间或筛选仍重新计算。
- Review291Test 新增 7 项，TrendRefreshTest 新增 1 项。已覆盖日志故障注入、旧键、物理记录、两类重量阈值与时间边界、密集输入和焦点定位。未进行实际 Room 写入、中途杀进程、系统通知、真秤及趋势跨分钟界面验证。
- ./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug 退出 0。323 项通过，无失败、错误或跳过。Lint 0 错误、9 条警告，依赖版本提示与上次有变化。git diff --check 通过。aapt 与 apksigner 确认 com.miweight 2.9.1 / 14，证书摘要与 2.9.0 相同，APK SHA-256 为 f491e46ec976bd54f540f499307cabc34c9b16151a851db824c41658f43ae9e3。
