# 共用设计与实现契约

## 代码导航

项目根下主源码位于 app/src/main/java/com/miweight/，测试位于 app/src/test/java/com/miweight/。JVM 17，minSdk 26，targetSdk 36，compileSdk 37，Gradle wrapper 9.6.0。沿用现有 Compose、Material 3、Navigation、ViewModel、协程、Room、Preferences DataStore 和 JUnit 4。

| 修改位置 | 必守行为 |
|---|---|
| MiWeightApplication.kt、MainActivity.kt | 复用现有单例初始化和前后台事件。恢复检查完成前不启动扫描或订阅可能触发重算的数据。避免主线程读档。 |
| ui/Root.kt 中 MiWeightRoot、Journal | 保留 today、weigh、history、manual、detail/{id}、profile、settings 和 Today/Trends/Account。新增二级页走 NavHost。只传 id、日期及枚举，不传实体、口令或地址。 |
| ui/ViewModels.kt、ui/DataViewModel.kt | 新流程独立状态，页面负责展示和意图。表单用可保存草稿，敏感口令除外。一次事件只消费一次，失败保留可重试输入。 |
| ble/ScaleRepository.kt | 沿用 metricsLock 协调资料、导入、称重、目标、归属。IO 在 Dispatchers.IO，计算在 Default。锁内复查原版本，事务短，禁止锁内等待权限、文件选择器或用户确认。 |
| ble/ScaleSession.kt、protocol/ScaleParser.kt、protocol/BodyMetrics.kt | 保持已有协议、单位、阻抗与计算口径。无有效来源的指标保持 null。禁止为展示补造体脂等数值。 |
| data/MeasurementDao.kt、data/MeasurementEntity.kt | 正常读限定 deletedAt IS NULL。按 measuredAt DESC, id DESC。回收站只读软删。归档读取全量通过 archiveRows。物理删除只允许明确确认的回收站操作和受保护的完整替换。 |
| data/ImportPlan.kt、data/Csv.kt、data/Archive.kt | 沿用 parseCsv、planImport、ArchiveCodec 和原中文列名。CSV 为交换格式，只有完整备份承诺完整恢复。不得因缺失字段覆盖已存值。 |
| data/ProfileStore.kt、data/Snapshots.kt | 保护 needsRecalculation、旧资料与原始测量。快照在 noBackupFilesDir/snapshots，升级、批量导入、恢复、资料更新前保存。先写临时文件、读回比对、原子发布，再保留最近 5 份。 |

## 交互与视觉

保持当前扁平风格。复用 ui/theme/Theme.kt 的 MiPalette 和 ui/Components.kt。浅色页面 #FFFAF1，主要文字 #10281E，次文字 #59665D，强调 #00633F，分割线 #E1E0D4，辅助面 #FFFDF7。页面左右 20dp，区块间距 24dp，行内间距 8–12dp，触控至少 48dp，标题 22–26sp，正文 16sp，说明 13–14sp。既有相邻组件优先沿用原尺寸。以分隔线组织信息，不叠加渐变、阴影、悬浮卡片。主读数永远先于目标和摘要。数字后单位不挤压主动作。

```text
今天                     体脂秤   ＋
[最新体重] kg             [时间]
[与上次同一时段的差值]
距目标 [差值] kg                 ›
[原有近期曲线]
上周 [天数] 天有记录              ›
今日称重                    查看全部
身体组成
────────────────────────────────
      今天        趋势        我的

趋势                     周报  月报
体重    体脂    肌肉    水分
7天   30天   90天   1年   全部
全部时段      早晨       晚上
原始记录     日均趋势
[曲线 + 单位 + 图例 + 选中日]
[统计口径与样本数]        查看明细
称重日历

我的
个人资料                     ›
体重目标                     ›
历史记录                     ›
数据管理                     ›
称重提醒                     ›
家庭成员                     ›
数据与隐私                   ›
轻衡 [实际版本]
```

上图是各版本完成后的信息顺序。只在对应功能可用后添加入口。保留已有其他菜单。未设目标、上周无记录时隐藏对应首页摘要。任何新页面处理加载、空、正常、部分缺失、失败重试以及操作中状态。错误文案指出用户下一步。无数据用「—」，缺项和真零必须可区分。返回先收起弹层、再退出选择、再回上一页。编辑页、导入确认、口令页不因新称重强行丢失输入。核对 Root.kt 的 session.token 自动导航，对敏感流程延后跳转，结束后仅处理仍有效的会话。

## 计算和来源

- 区间计算显式传 now、ZoneId、LocalDate。时间戳用 measuredAt，录入时间 recordedAt 不替代测量时间。当地 [00:00,12:00) 为早晨，其余晚上。日界按下一自然日零点排除，不用固定秒数。非有限值、未来、删除、无归属值不进入普通统计。连续性用天数，趋势先筛选再聚合。
- 复用 Metric.read 和 digits。体重及肌肉显示两位 kg，体脂和水分一位 %，比例差用百分点。只在输出舍入，消除负零。比较按后减前，不将上升一律标红。旧趋势摘要按全部有效记录，新增报告按每日等权。标题必须标明「按记录」或「按天」。
- 现有 CSV 导入 source 与手动共用 ManualMeasurement.SOURCE，deviceName 为「CSV 导入」。只有手动且设备名为空才能编辑重量和时间。秤原始值、阻抗和原始报文不能因备注编辑变化。匹配使用现有 originLabel 和设备地址，120 秒含端点，同来源 0.005kg，跨来源 0.051kg。近似仅提示，不能自动合并或删除。
- 主动分享使用明确预览和系统选择器。摘要、日志、截图、错误文本、测试报告不得夹带用户的地址、资料、口令、备注、个人记录或原始帧。禁止埋点、联网、擅自缩短回收站期限或静默清理用户文件。

## 迁移兼容表

| 开始版本 | Room | 完整归档 | 读取要求 |
|---|---|---|---|
| 2.1.0、2.1.1 | 2 | QINGHENG/1 | 保持现有 GZIP、DataOutputStream、字段顺序和 CRC 校验 |
| 2.2.0、2.3.0 | 3 | QINGHENG/2 | v1 目标为空；v2 在原全部行后追加目标 |
| 2.4.0…2.6.0 | 4 | QINGHENG/3 | v1/2 标签为 0；v3 每行追加 tagsMask |
| 2.7.0 | 4 | 内层 v3，外层 QHE1 | 同时识别原明文文件和口令封装 |
| 2.8.0、2.9.0 | 5 | QINGHENG/4 | v1…3 分配给主人，v4 校验成员引用，外层保持兼容 |

1. 在改动格式之前用纯 Kotlin 构造该版合成 Archive，生成固定样本并记录 SHA-256。以后测试从固定文件读，禁止用新写入器现场生成“旧样本”。未知版本拒绝，绝不尝试按最新结构猜读。
2. 每个 Migration(n,n+1) 按旧结构读取所有列和关联表，完整保存旧格式快照，失败中止。不能复用只懂 v1 的 legacyRow 去读 v2+。每跳验证表、索引、默认值、主键和外键，保留 1→2 注册。禁止 destructive migration。跨版本有未完成恢复时先匹配旧格式与旧结构执行恢复或阻断升级，不能打开新库后才判断。
3. v2 目标尾段为 Boolean 存在位，存在时 Long startAt 毫秒、Int startCentiKg、Int targetCentiKg、Boolean 日期存在位和可选 Long epochDay。v3 标签用 Int。v4 写 Int 成员数，每成员 Long id、UTF 名称、沿用 v1 的三项资料、Boolean 归档存在位与可选 Long 毫秒、目标尾段；Int 行数后每条 v3 行加 Boolean 成员存在位及可选 Long id。所有数值沿用大端。总量和解压上限贯穿各代。
4. 只有完整替换能清库。确认绑定预览时的资料、记录、目标和成员快照。变更即作废。合并只写新增项。可选字段、回收站、原始字节和去重键都要往返一致。设备偏好、通知授权、桌面组件和提醒计划留在本机。
5. 降级不可直接让旧程序打开新库。保留旧构建及升级前同版本备份，出现风险先冻结写入，优先前向修复。任何真实回退需另获授权并保全新增数据。不得通过卸载、清数据、改包名或换签名强装。
