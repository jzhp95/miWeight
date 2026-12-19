# 轻衡 2.1.1 独立验收 · 2026-12-19

**结论为不通过，暂缓发布和覆盖安装。** 范围为本地未提交工作树 2.1.1 / 5，对照 [本版计划](../2026-12-19-2.1.1.md)、[契约](../CONTRACTS.md)、[验收手册](../VERIFY.md)。台账原有三项「已通过」是实施方自测记录，本次独立复核如下。2.2.0 及以后未纳入本次验收。

| 任务 | 已核对的实现 | 独立判定 |
|---|---|---|
| V211-1 | 启动先检查，正常路径校验原档、资料、重算位和记录，失败界面有快照列表与重试 | 不通过，见 1、3、5 |
| V211-2 | 归档除 id 逐字段比较，CSV 根据列和精度比较，预览前后复查，验证行数与解压字节上限 | 部分通过，快照轮换失败，见 6 |
| V211-3 | HistoryScreen.kt:59、96 和 AccountScreen.kt:39–42 共用确认框，默认五列摘要，完整导出提示敏感字段，BOM、引号和换行测试通过 | 不通过，见 2、4、7 |

源码位置均相对 app/src/main/java/com/miweight。下列风险为静态控制流结论或合成测试结果，未观察到用户实际丢失数据或泄露。

## 发布阻断

1. **恢复未成功却提示已恢复**。ble/ScaleRepository.kt:331–341、358–380。完整替换异常后 rollbackLocked 可能正常返回 Block 或 Proceed，调用方只看 rolled.isFailure。原档损坏时 Block 没有写回数据，仍会提示「已退回原数据」并放行。315 行 publish 在 try 外，329 行取消异常直接抛出，也须覆盖已发布标记的失败窗口。仅在明确 RollBack 且两端读回一致时给出成功提示。其余状态保留文件、阻塞写入并进入重试界面。复验应在原档发布后注入损坏、标记丢失、取消和清标记失败，断言阻塞状态与用户文案，不得只测状态枚举。
2. **分享范围超过选择结果**。ui/ViewModels.kt:102–121。先对所有匹配应用逐个 grantUriPermission，再启动选择器，无对应 revoke。用户取消或只选一个应用时，其他候选仍被授予该 URI 的读取权。完整 CSV 含身体数据、备注、设备信息。并无证据显示其他应用实际读取。删除全量显式授权，依靠系统针对最终接收方传递 ClipData 和临时只读标志。以两个测试接收方复验取消、选 A、未选 B 和无可用接收方。参见 [Android FileProvider 官方说明](https://developer.android.com/reference/androidx/core/content/FileProvider)。

## 高优先级

3. **阻塞后未统一封锁后续写入**。ble/ScaleRepository.kt:250–265、273–283、384–421、666–678。已进入队列的帧、补录、编辑、资料更新等在拿到 metricsLock 后没有再次验证 recoveryBlocked。停止扫描不能撤销排队事件。MiWeightApplication.kt 的 retryRecovery → rollbackDatabase 使用独立 gate，已初始化仓库的重试未与上述写入共用锁。应统一写入检查和串行恢复。复验先排队帧和补录，再触发阻塞与重试，确保阻塞期间业务写入为零，旧请求不在重试后回放。
4. **确认内容与实际导出可不一致**。ui/ViewModels.kt:78–107 只保存条数，ble/ScaleRepository.kt:430–436 在确认后重新查询全部有效记录。确认期间新增、修改或等量替换时，可能导出未预览的数据。绑定确认时记录快照或版本，发生变化作废重预览，文件与标题同源。复验相同条数不同内容及新增一条。
5. **启动遇到异常标记可能放行**。data/RestoreJournal.kt:18–26、cleanupIdle。已复现 pending 路径为目录时 inspect 返回无标记，随后清理可能删除独立备份。标记 readText 也在异常保护之外。应区分确认不存在与存在但不可读或类型异常。后者一律阻塞并保留资料。另核对 ui/Root.kt:111–115，称重导航只排除了称重和补录页，未保护导入确认。需验证新称重到达时不会打断确认。

## 中低优先级

6. **快照排序错误**。data/Snapshots.kt:10–21。固定同一毫秒与原因连续保存 10 次，按文件名字符串降序保留 9、8、7、6、5，期望 10、9、8、7、6。第十份被立即清理。改用数值顺序及不碰撞名称，覆盖同毫秒不同原因、旧文件名及跨实例。
7. **清理范围偏宽**。data/Csv.kt:35–40。超过 24 小时的 exports/other.txt 也被删除。当前影响限定在应用缓存 exports 子目录，未发现删除外部文件。限定本应用生成的文件名，更新旧测试中的 stale.csv 为实际命名。MiWeightApplication 和 ScaleRepository.arm 还重复清理相同目录，保留一处即可。

## 证据与复验

在独立临时目录复制工作树源码，复核 app/src/main 与仓库一致。执行 ./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug，构建成功，原 63 项全通过，0 失败、错误、跳过，lint 0 错误、8 警告。git diff --check 通过。未逐项比对历史 lint 警告，不能以总数下降替代增量检查。

按 [手册](../VERIFY.md) 复制合成 CSV 与 FixtureTest。另将 [ReviewTest.kt.txt](ReviewTest.kt.txt) 复制到临时副本 app/src/test/java/com/miweight/data/ReviewTest.kt。运行以下命令，修复前应出现 3 个失败。保留失败断言，修复后应全部转绿。

```sh
./gradlew --offline :app:testDebugUnitTest --tests '*ReviewTest' --tests '*FixtureTest'
```

| 补测 | 实测 |
|---|---|
| mixedFileAndSecondPreview | 通过，首次 4/1/1/3，再次 0/5/1/3 |
| realArchiveLimit | 通过，真实编码的合成归档恰好 32 MiB 可往返，增加 1 字节拒写 |
| largeSparse | 通过，50000 条间隔一小时的合成对象全部识别为新增，单次 JVM 预览 66ms，仅计 planImport |
| latestFiveSameMillis | 失败，见 6 |
| invalidMarkerIsBlocked | 失败，见 5 |
| cleanOnlyOwned | 失败，见 7 |

原 RecoveryPolicyTest 的 replayRecovery 和 RestoreJournal.recover 并非运行时实际执行的回滚入口。建议把生产的回滚编排抽成可注入函数，以纯 Kotlin 存储替身测同一条路径。原分享单测验证的是字段和提示，未覆盖授权范围。

## G01–G12 检查结果

| 编号 | 结论与证据范围 |
|---|---|
| G01 | 部分，空档与缺指标有纯逻辑测试，四种 UI 未手验 |
| G02 | 部分，时间窗边界与混合日期样例通过，时区和日期选择 UI 未测 |
| G03 | 待验证，busy 防重复存在，称重抢占导航有风险，见 5 |
| G04 | 不通过，见 1、5，磁盘耗尽及系统进程终止未实测 |
| G05 | 部分，预览幂等、回收站冲突有测试；真实跨存储写入未测 |
| G06 | 部分，已有 BLE 状态机测试通过，真实断连和在途帧未测 |
| G07 | 字段脱敏测试通过，授权范围不通过。通知和桌面组件本版不适用 |
| G08 | 待验证，未做小屏、大字、横屏与读屏实测 |
| G09 | 部分，5 万条稀疏样例通过。ImportPlan.kt:69–89 同分钟逐行查找且构建候选列表，密集分布有二次复杂度风险。Archive.kt:19–30 先完整缓冲再校验和复制，峰值内存未实测 |
| G10 | Room 仍为 2，QINGHENG/1 未换格式，本版无新增迁移。旧库升级和固定历史文件跨版本恢复待验证 |
| G11 | 两个入口共用确认框通过，后续授权和导出一致性不通过，见 2、4 |
| G12 | 不通过，见 1、3、5。成员归档属后续版本 |

静态核对 MeasurementDao 的正常查询排除软删，按 id 参数绑定，永久删除限回收站。全表清除用于完整替换及回滚，跨 Room 与 DataStore 的一致性依赖恢复日志。未发现本版新增远程接口、服务配置或控制开关。Manifest 新增分享查询范围，未见新增网络权限。跨服务契约不适用。

已检查本机 Docker，存在运行中的 MySQL。按项目约束未用 SQLite 或其他替代库执行本地数据库测试。MySQL 不能验证 Android Room 事务。未安装或操作手机，未读取真实备份。建议先修复 1–5，再复跑全部用例并补齐获准的系统交互验证。
