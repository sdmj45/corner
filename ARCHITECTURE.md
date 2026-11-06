# 架构说明

本文解释 The Corner 的分层方式，以及几个**非显而易见的架构决策**和它们的取舍。

---

## 1. 模块划分

项目使用**单 Gradle 模块** `:app`，内部按包严格分层。

对 2–3 人使用的家庭应用而言，拆分多个 Gradle 模块只会增加构建时间与配置复杂度，换不来实际收益。分层边界由包结构 + Hilt 的接口绑定保证；当某一层确实需要独立复用时，按现有包结构拆分不会产生循环依赖。

```
com.thecorner
├── core/
│   ├── security/      SecretCipher · BiometricGate · LogRedactor
│   ├── notification/  通知渠道 · CornerNotifier · WorkManager Worker
│   └── utils/         Money · ExpirationCalculator · AppClock · DomainResult
├── domain/
│   ├── model/         纯 Kotlin 模型，零 Android 依赖（含 model/ocr/）
│   ├── ocr/           法语卡面解析器，纯 Kotlin，可完整单测
│   ├── repository/    接口
│   └── usecase/       业务规则的唯一归属地
├── data/
│   ├── local/         Room 实体 / DAO / 查询构造 · DataStore · 图片存储
│   ├── ocr/           ML Kit 封装 · 图像解码 · 扫描结果传递
│   ├── mapper/        实体 ↔ 领域模型
│   └── repository/    接口实现 · BalanceProjection
├── di/                Hilt 模块
└── presentation/      Compose 界面与 ViewModel
```

**依赖方向严格单向**：`presentation → domain ← data`。
`presentation` 永远只依赖 `domain` 的接口，因此 Phase 4 把本地 repository 换成带同步的实现时，界面层一行都不用改。

---

## 2. 关键架构决策

### 决策 1：金额一律用 `Long`（分），绝不使用浮点数

**问题**：二进制浮点数无法精确表示 0.1。`100.00 - 35.00` 在 `Double` 下可能得到 `64.99999999999999`，连续运算后误差会累积成用户看得见的错账。

**方案**：`Money(minorUnits: Long, currency: CurrencyCode)`。所有运算在整数域完成，格式化时才转成 `BigDecimal`。`Math.addExact` / `subtractExact` 保证溢出会抛异常而非静默回绕。

**取舍**：用户输入需要显式解析（`Money.parseUserInput` 同时支持 `12,50` 与 `12.50`、千分位空格与点号）。这点额外工作换来的是财务数据的绝对准确，完全值得。

---

### 决策 2：余额是账本的投影，不是独立存储的权威值

**问题**：如果 `remainingBalance` 是一个可以被直接 UPDATE 的字段，那么：历史会丢失；两个家庭成员同时修改时后写覆盖先写；余额出错时无法追查原因。

**方案**：`gift_card_transactions` 是**只追加**的账本。`gift_cards.remainingBalanceMinor` 只是投影，由 `BalanceProjection` 从账本重算，并且与账本写入处于**同一个数据库事务**中。

投影规则区分两种语义：

| 类型 | 语义 | 原因 |
|---|---|---|
| `USAGE` / `RELOAD` / `DEPLETION` | **相对**：应用差额 | 两笔并发消费应当累加，而不是互相覆盖 |
| `INITIAL` / `MERCHANT_CONFIRMATION` / `CORRECTION` | **绝对**：直接设为该值 | 商户官网确认的余额、用户的显式更正，对之前的一切有最终话语权 |

**效果**（对应需求中的冲突场景）：余额 100 €，成员 A 离线记录消费 35 €，成员 B 离线记录消费 20 €。同步后账本有两条记录，余额为 45 € —— 两笔消费都真实发生过。若用"最后写入获胜"，结果会是 65 € 或 80 €，两者都是错的。

**健壮性**：投影的起点不是 0，而是账本首条交易的 `previousBalance`。正常情况下首条是 `INITIAL`（previous = 0），结果相同；但若账本不完整（导入的卡片、同步中断），余额不会错误地归零。

**取舍**：每次写入都要重算一遍账本。对一张卡几十条记录的规模，成本可忽略；换来的是数据永远自洽。

---

### 决策 3：机密凭证不进入领域模型

**问题**：如果 `GiftCard` 直接持有 `cardNumber: String`，那么每一次列表渲染、每一次日志打印、每一次序列化，都带着全家的卡号在内存里流动。只要有一处疏忽就会泄露。

**方案**：

- `GiftCard` 只携带 `CredentialAvailability`（四个布尔值，说明**存在哪些**凭证，不含任何值）。
- 明文值通过 `CardSecretsRepository.reveal(cardId)` 单独获取，由 `RevealCardSecretsUseCase` 调用，界面层在调用前必须先通过 `BiometricGate`。
- 返回的 `CardSecrets` 的 `toString()` 被重写为脱敏输出，离开详情页时 ViewModel 立即从状态中清除。

**取舍**：详情页展示凭证需要一次额外的异步调用。这正是我们想要的——让"查看机密"成为一个显式、可审计、可加门禁的动作。

---

### 决策 4：过期"无法确定"是一等状态

**问题**："Valable 12 mois après activation" 而激活日期未知时，大多数实现会猜一个日期（比如用创建日期代替），结果可能把还能用的卡标成过期。

**方案**：`ExpirationStatus` 显式包含 `Indeterminate(reason)`，原因区分"缺少激活日期"与"规则不可识别"。

后果贯穿全局：

- 仪表盘单独统计"待补充"的卡片数，引导用户补全；
- **自动归档永远跳过 `Indeterminate`**，绝不猜测；
- 列表中这类卡片以琥珀色标注，但仍然可用（不因未知信息而限制用户）。

---

### 决策 5：状态变更只能由**已确认的事实**触发

这是整个应用最重要的安全不变量，直接对应需求中反复强调的约束。

| 触发源 | 允许的状态变更 |
|---|---|
| 已知且已过的到期日 | → `EXPIRED` |
| 已确认的零余额（用户确认或商户官网确认） | → `EMPTY` |
| 用户显式操作 | → `ARCHIVED` |
| 在线查询超时 / 解析失败 / 验证码 / 网络错误 | **无** |

实现上的保障：

1. `ArchiveExpiredCardsUseCase` 只读取本地日期，不调用任何远程服务 —— 它在结构上就不可能因网络失败而归档。
2. `UpdateBalanceUseCase` 只在 `confirmed == true` 时才把卡片置为 `EMPTY`。未确认的读数会被记录为交易（供审计），但不改变状态。
3. 这两条都有专门的单元测试覆盖。

---

### 决策 6：Room 的 `RawQuery` + 查询构造器

列表需要支持搜索、类别、持有人、状态、到期时间、余额六个维度的组合筛选，再乘以 7 种排序。穷举 `@Query` 不现实，把全表读进内存再过滤则随数据量劣化。

`GiftCardQueryBuilder` 把领域层的 `GiftCardQuery` 翻译成参数化 SQL，`@RawQuery(observedEntities = [...])` 保证 Flow 仍会在表变化时重新发射。

**安全性**：所有用户输入都走绑定参数 `?`，只有来自枚举的列名和排序方向被拼接进 SQL。这一点有专门的测试验证（包含一个 SQL 注入尝试）。

---

### 决策 7：派生列 `resolvedExpirationEpochDay`

按到期日排序必须在 SQL 中完成，但到期日可能需要由"激活日 + N 个月"算出，SQLite 无法表达这个规则。

因此在每次写入时由 `GiftCardMapper` 计算并落库，无法确定时写 `NULL`。排序子句 `resolvedExpirationEpochDay IS NULL ASC, resolvedExpirationEpochDay ASC` 让日期未知的卡片排在最后。

**取舍**：这是一份冗余数据，必须与 `validityRule` / `activationDate` 同步更新。风险被限制在单一位置——`GiftCardMapper.toEntity` 是唯一的写入路径。

---

## 2bis. Phase 2 的架构决策

### 决策 8：识别逻辑与 ML Kit 彻底解耦

ML Kit 只负责一件事：把像素变成 `OcrDocument`（带坐标的文本行列表）。**所有判断**——
哪个数字是金额、哪句话是有效期、哪串数字是卡号——都在 `domain/ocr/` 里，是纯 Kotlin。

收益是直接的：Phase 2 新增的 50 个测试全部跑在 JVM 上，用真实法语卡面文本当 fixture，
几秒钟完成，不需要模拟器。如果将来换掉 ML Kit，解析逻辑和它的测试一行都不用动。

### 决策 9：识别结果是「提案」，不是「数据」

`GiftCardExtraction` 的每个字段都是 `ExtractedField<T>?`：既可能为空，又带着置信度和
**产生它的原文**。保留原文让用户能判断建议从哪来，也让开发者不必记录图片就能诊断误判。

贯穿实现的一条规则：**宁可留空，不可猜测**。识别不出的字段保持 `null`，表单顶部的横幅
列出「待补充」和「存疑」两类字段。一个空字段十秒就能补上；一个被默默接受的错误卡号，
要到收银台才会发现。

### 决策 10：提案不走导航参数

导航参数最终会进 `SavedStateHandle`，而系统保存界面状态时会把它写到磁盘——明文。识别
结果里有卡号和 PIN。因此提案通过 `ScanResultHolder` 传递：一个只在内存中存在、读取即清空
的单例。

### 决策 11：区分「值」与「符号系」

条码内容是机密（终端凭它扣款），但条码的**符号系**（EAN-13 / Code 128）不是。两者因此
分开存放：内容进加密列，符号系 `barcodeFormat` 作为公开元数据进普通列。

这正是第一次真正的数据库迁移（1 → 2）的由来。迁移是显式编写的 `ALTER TABLE`，并有
`CornerDatabaseMigrationTest` 验证升级后数据完好——这条规则不靠自觉，靠测试。

### 决策 12：没有网络权限，这是可验证的

Phase 2 引入了相机和两个 Google 的库，但合并后的清单里**依然没有 `INTERNET`**。ML Kit
的模型随 APK 打包，识别在本地完成；清单中用 `tools:node="remove"` 显式移除了依赖库可能
引入的 `INTERNET`，并在构建中核对。

这把「图片不会外传」从一句承诺变成了一个**操作系统层面强制的事实**。代价是体积：模型
以原生库形式存在，四种 ABI 合计约 58 MB，因此启用 ABI 拆分，单设备安装包 21.8 MB。

---

## 3. 为后续阶段预留的接口

| 阶段 | 预留内容 |
|---|---|
| ~~Phase 2 OCR~~ | ✅ 已实现 |
| Phase 3 商户查询 | `TransactionType.MERCHANT_CONFIRMATION` + `TransactionSource.MERCHANT_CHECK`；`confirmed` 标志用于区分已确认与未确认读数 |
| Phase 4 同步 | `SyncState` 枚举；`version` 字段；`familyId` 已贯穿所有实体；repository 接口可替换 |
| Phase 5 AI | `TransactionSource` **故意不包含 AI 取值** —— AI 的建议必须经用户确认，从而变成 `MANUAL`。这从类型层面保证 AI 无法直接改写余额 |

---

## 4. 线程与并发

- Repository 实现统一通过 `@IoDispatcher` 切到 IO 线程，ViewModel 与界面层无需关心线程。
- 账本写入与余额投影在 `database.withTransaction { }` 内完成，进程被杀也不会留下不一致状态。
- 交易写入使用 `OnConflictStrategy.IGNORE` + UUID 主键，因此**幂等**：重放同一条交易（同步重试、网络重发）不会产生重复，也不会改变余额。
- 时间通过 `AppClock` 注入，`FixedAppClock` 让所有日期相关逻辑可确定性测试。

---

## 5. 本地化

- 默认语言法语（`values/strings.xml`），另有 `values-en` 与 `values-zh-rCN` 完整翻译。
- 日期与金额格式跟随系统语言：`Formatters` 根据当前 locale 选择格式，中文环境显示 `yyyy/MM/dd`，法语/英语环境显示 `dd/MM/yyyy`。
- 通知文案使用 `plurals`，正确处理单复数。
