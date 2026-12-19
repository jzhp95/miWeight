# 轻衡执行台账

初始状态仅交付计划。执行者逐项更新，状态取未实施、开发中、待验证、失败、已通过。证据列写报告相对路径与测试名。

| ID | 工作项 | 主要测试 | 状态 | 证据 |
|---|---|---|---|---|
| V211-1 | 恢复日志与启动保护 | RecoveryPolicyTest | 待验证 | [修复复验](review-2.1.1/FIXES.md) RestoreCoordinatorTest、RecoveryPolicyTest、ReviewTest。真实 Room 和进程中断未实测。 |
| V211-2 | 导入兼容与容量 | TransferBoundaryTest | 待验证 | [修复复验](review-2.1.1/FIXES.md) TransferBoundaryTest、ReviewTest、FixtureTest、CsvScopeTest。真实落库未实测。 |
| V211-3 | 分享最小化 | CsvScopeTest | 待验证 | [修复复验](review-2.1.1/FIXES.md) CsvScopeTest、ReviewTest、HistoryViewModel 编译产物检查。系统选择器授权与取消未实测。 |
| V220-1 | 目标算法 | GoalTest | 未实施 | — |
| V220-2 | 目标持久化与备份 | GoalArchiveTest | 未实施 | — |
| V220-3 | 目标界面 | GoalUiStateTest | 未实施 | — |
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
