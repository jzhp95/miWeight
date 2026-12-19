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
| V230-1 | 日聚合和移动均值 | DailyStatsTest | 未实施 | — |
| V230-2 | 周月对照 | PeriodReportTest | 未实施 | — |
| V230-3 | 图表与追溯 | ChartSelectionTest | 未实施 | — |
| V240-1 | 标签与来源 | RecordTagsTest | 未实施 | — |
| V240-2 | 历史筛选 | HistoryQueryTest | 未实施 | — |
| V240-3 | 比较与报告分享 | ComparisonTest | 未实施 | — |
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
