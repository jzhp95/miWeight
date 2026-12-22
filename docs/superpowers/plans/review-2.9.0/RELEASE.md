# 轻衡 2.9.0 候选说明

今天、趋势、我的三个入口保持不变。界面随系统切换明暗模式。今天可展开近七天读数，身体报告可查看文字版组成，趋势和周月报可浏览文字明细。趋势提供前后记录日按钮。长历史图表保留各像素列的首尾和极值，完整原始数据仍用于统计和查看。

## 兼容性

| 版本 | Room | 归档 | 主要增量 |
|---|---|---|---|
| 2.1.0、2.1.1 | 2 | v1 | 导入恢复、日志保护与安全分享 |
| 2.2.0 | 3 | v2 | 体重目标 |
| 2.3.0 | 3 | v2 | 趋势与周期报告 |
| 2.4.0 | 4 | v3 | 标签、筛选、两次对比 |
| 2.5.0 | 4 | v3 | 常用秤与同步结果 |
| 2.6.0 | 4 | v3 | 提醒、桌面组件、称重日历 |
| 2.7.0 | 4 | v3 与 QHE1 | 口令备份和只读检查 |
| 2.8.0 | 5 | v4 与 QHE1 | 家庭成员与待确认 |
| 2.9.0 | 5 | v4 与 QHE1 | 深色、阅读与长历史 |

升级沿用 1→2→3→4→5。2.8.0 升级到此构建无需新迁移。旧包单主人，v4 包含成员和待确认记录。完整恢复会替换本地数据。保留升级前备份和原签名构建，回退前保护新增记录，勿用旧版直接打开新库。

ArchiveCompatibilityTest 使用 app/src/test/resources 中的合成固定文件，逐字节核对解压后的载荷，逐字段核对转为 v4 后的对象，验证加密与明文一致，拒绝截断、未知版本和损坏的加密文件。新增两份样本均由未修改的 2.8.0 编码器生成。测试口令仅用于合成夹具。

    3ae4427e834b75855d8ab72b0a76487338481d12fa8a299561d5b981bde4338d  app/src/test/resources/qingheng-v1-sample.qh
    5d821ecdc3591c2d20388ae1294075008155dcd0af9d9a44aa7d538810963df2  app/src/test/resources/qingheng-v2-goal.qh
    746a82d6d015054e26a6cc398903d1927f4f2b5e062351ccae9d4740cc24eb11  app/src/test/resources/qingheng-v2-nogoal.qh
    61d026ed7bb6ada43c6164ab63b534d3a1883691db052eeb2b83476743a47f5f  app/src/test/resources/qingheng-v3-family.qh
    dd1d01b2092815e99edb77b4b3df029214ee4a902a54a955716f8e204f9f2a83  app/src/test/resources/qingheng-v4-sample.qh
    4093ef01fd125e9800f32fcb7a8e2041bc89ba10039c30b1610c995a2f492617  app/src/test/resources/qingheng-v4-sample.qhe

## 构建核验

- aapt 已核对 app/build/outputs/apk/debug/app-debug.apk，包名 com.miweight，2.9.0 / 13。文件 SHA-256 为 623b9f14142a25cf106543e52ad803df0efb0c319bf0c3094f272a09b0988b61。
- apksigner 验签通过。调试包证书 SHA-256 为 ecfa4016fdf01fc1988f9d6eebda161e5b9cfaab6a80c0a5206e8885f3e8b467。未比对已安装应用证书，不能据此确认可覆盖安装。
- 合并权限沿用 POST_NOTIFICATIONS 发称重提醒、RECEIVE_BOOT_COMPLETED 恢复计划、BLUETOOTH_SCAN 和 BLUETOOTH_CONNECT 发现与连接体脂秤。旧版 BLUETOOTH、BLUETOOTH_ADMIN、ACCESS_FINE_LOCATION 限 API 30 及以下。另有包内 DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION。无新增联网权限或外部数据流。

## 验证边界

| 项目 | 已有证据 | 仍需验证 |
|---|---|---|
| G01 | 缺值、零、变化方向和单位单测 | 无资料、空记录、单次补录和缺体脂首页 |
| G02 | 原有日期边界、早晚和时区单测 | 系统切换时区、跨日刷新 |
| G03 | 取消与过期结果测试 | 快速切换过滤条件、旋转及称重打断保存 |
| G04 | 损坏、截断、版本拒绝、恢复日志测试 | 空间不足、选择器取消、恢复时杀进程 |
| G05 | 备份和合并对象测试 | 真库恢复、软删和撤销后统计一致性 |
| G06 | 既有蓝牙逻辑回归 | 真秤断连、同步取消、权限拒绝 |
| G07 | 隐私与导出字段单测 | 用合成哨兵检查通知、桌面与系统分享 |
| G08 | ReadingPreviews.kt 配置 320/360 dp 各 1.0、1.3、2.0 倍，含深浅两色，编译通过 | 未渲染截图。实机核对横竖屏、日期选择器、操作区、TalkBack 顺序和明暗切换 |
| G09 | [基准与原始数据](PERFORMANCE.md) | 低内存手机、大文件与滚动性能 |
| G10 | 固定跨版样本和迁移链静态核对 | 未执行数据库测试，Docker MySQL 无法验证 Android Room 迁移 |
| G11 | 两入口沿用导出确认和成员范围校验 | 我的与历史页分别核对导出数量和授权 |
| G12 | 日志回滚、成员过期与提醒绑定单测 | 中断重启、归档后晚到的回调和通知 |

仅交付本地候选。未在手机上安装、读取或改写用户记录。
