# The Corner

家庭礼品卡管理 Android 应用。用于集中保存、使用和跟踪家庭成员手中的礼品卡、代金券与预付卡。

> 应用界面默认语言为**法语**，并已内置英文与简体中文翻译。
> 本文档使用中文，代码与技术标识符使用英文。

---

## 1. 项目概览

The Corner 解决一个具体问题：家里散落着各种礼品卡，没人记得哪张还有余额、哪张快过期、PIN 码放在哪里。

核心能力：

- 集中保存所有礼品卡，区分**原始面值**与**剩余余额**
- 每次余额变动都记入**只追加的交易账本**，历史永不丢失
- 过期日期计算与提醒，过期后自动归档但**保留全部记录**
- 卡号与 PIN 在设备上**加密存储**，查看前需身份验证
- 截图导入与拍照，**完全在本机**完成文字识别与条码读取
- 二维码/条形码全屏展示，自动拉满亮度供收银台扫描
- **可选** AI 助手：用日常语言提问，筛选和金额全部在本机计算
- **完全离线可用**：无网络时所有核心功能照常工作
- 不依赖任何付费服务，目标运营成本 €0/月

### 当前进度

| 阶段 | 内容 | 状态 |
|---|---|---|
| Phase 1 | 核心应用：数据库、CRUD、仪表盘、余额与账本、过期与归档 | ✅ 已实现 |
| Phase 2 | 相机、截图导入、本地 OCR、二维码/条码 | ✅ 已实现 |
| Phase 3 | 商户官网余额查询（适配器架构） | ⬜ 未开始 |
| Phase 4 | 家庭共享（Firebase + 端到端加密） | ⬜ 未开始 |
| Phase 5 | 可选 AI（Gemini，BYOK） | ✅ 已实现 |

Phase 3–5 的接口与边界已预留，详见 [ARCHITECTURE.md](ARCHITECTURE.md)。

---

## 2. 技术选型

| 领域 | 选择 | 理由 |
|---|---|---|
| 语言 | Kotlin | Android 官方首选 |
| UI | Jetpack Compose + Material 3 | 声明式、支持动态取色 |
| 本地数据库 | Room (SQLite) | 唯一数据真相，离线优先 |
| 异步 | Coroutines + Flow | 与 Room / Compose 原生集成 |
| 文字识别 | ML Kit text-recognition（**模型随 APK 打包**） | 离线、无配额、图片不出设备 |
| 条码读取 | ML Kit barcode-scanning（模型随 APK 打包） | 同上 |
| 条码生成 | ZXing core | 纯本地绘制 |
| 相机 | CameraX | 拍摄卡片 + 实时扫码 |
| 依赖注入 | Hilt | 让 domain 层可脱离 Android 测试 |
| 偏好设置 | DataStore | 替代 SharedPreferences |
| 后台任务 | WorkManager | 每日过期检查与归档 |
| 加密 | Android Keystore + AES-256-GCM | 密钥不可导出，硬件支持时走 StrongBox |
| 身份验证 | AndroidX Biometric | 生物识别或设备锁屏凭据 |
| 最低版本 | minSdk 26 / targetSdk 36 / compileSdk 37.2 | java.time、通知渠道、Keystore 完整可用 |

全部为免费开源组件，无任何付费 API、付费网关或必需的服务器。

---

## 3. 数据模型

详细说明见 [ARCHITECTURE.md](ARCHITECTURE.md)，此处列要点。

### `gift_cards`

分为**两个严格分离的区域**：

1. **公开元数据**（明文存储）：商户、类别、金额、日期、状态。需要在 SQL 中排序和筛选，且单独泄露无法用于消费。
2. **机密凭证**（仅密文）：`cardNumberCipher`、`pinCipher`、`qrCodeCipher`、`barcodeCipher`。AES-256-GCM 信封，密钥存于 Android Keystore。

关键字段：

| 字段 | 说明 |
|---|---|
| `originalAmountMinor` / `remainingBalanceMinor` | **以分为单位的 Long**，绝不使用浮点数 |
| `validityRule` | `FIXED_DATE:<date>` / `MONTHS_AFTER_ACTIVATION:<n>` / `PERMANENT` / `UNKNOWN` |
| `resolvedExpirationEpochDay` | 派生字段，仅用于 SQL 排序筛选；无法确定时为 `NULL` |
| `status` | `ACTIVE` / `EXPIRED` / `EMPTY` / `ARCHIVED` / `INACTIVE` |
| `syncState` | `LOCAL_ONLY` / `PENDING` / `SYNCED` / `CONFLICT` |

### `gift_card_transactions`

**只追加**，永不 UPDATE 或 DELETE（卡片被彻底删除时级联删除除外）。纠错方式是追加一条 `CORRECTION`。

卡片显示的余额是这张账本的**投影**，不是独立存储的权威值。这带来三个好处：历史完整、并发编辑可合并、余额异常可审计。

---

## 4. 构建与运行

### 前置条件

- JDK 17
- Android SDK：`platforms;android-37.2`、`build-tools;37.0.0`、`platform-tools`
- Gradle 由 wrapper 自动管理（9.8.2）

### 版本组合说明

AGP 9 **内置 Kotlin 支持**，因此本项目不再声明 `org.jetbrains.kotlin.android` 插件。
Kotlin 编译器插件（Compose）与 KSP 的版本统一对齐到 AGP 9.5.1 自带的 KGP 版本：

| 组件 | 版本 |
|---|---|
| Gradle | 9.8.2 |
| Room Gradle Plugin | 2.8.5（导出 schema 并供迁移测试使用） |
| Android Gradle Plugin | 9.5.1 |
| Kotlin（AGP 内置） | 2.2.10 |
| KSP | 2.2.10-2.0.2 |
| Compose BOM | 2026.09.00 |
| Hilt | 2.60.1 |
| Room | 2.8.5 |

这样做比用 `buildscript` classpath 强行升到更新的 Kotlin 更稳妥，也避免编译器插件与 KGP 版本错配。

`gradle.properties` 中的 `android.disallowKotlinSourceSets=false` 是 Google 提供的过渡开关：
KSP 目前仍通过 `kotlin.sourceSets` 注册生成目录，而 AGP 9 的内置 Kotlin 默认拒绝这种做法。
它不改变编译结果，待 KSP 适配 AGP 9 后即可移除。

### 配置 SDK 路径

在项目根目录创建 `local.properties`（该文件已被 `.gitignore` 忽略）：

```properties
sdk.dir=/path/to/Android/Sdk
```

### 常用命令

```bash
./gradlew assembleDebug        # 构建 debug APK
./gradlew testDebugUnitTest    # 运行 JVM 单元测试（无需设备）
./gradlew connectedDebugAndroidTest   # 运行仪器测试（需真机或模拟器）
./gradlew lint                 # 静态检查
```

产物位于 `app/build/outputs/apk/debug/`。

**当前构建状态**

| 检查 | 结果 |
|---|---|
| `assembleDebug` | ✅ 成功 |
| `assembleRelease`（R8 + 资源裁剪） | ✅ 成功 |
| `testDebugUnitTest` | ✅ **164 个测试，0 失败** |
| `lintDebug` | ✅ **0 错误** |
| `compileDebugAndroidTestKotlin` | ✅ 仪器测试编译通过（执行需真机） |

**APK 体积**：ML Kit 的识别模型以原生库形式随包提供（四种 ABI 合计约 58 MB），
因此启用了 **ABI 拆分**，每台设备只安装自己那一份：

| 产物 | 大小 |
|---|---|
| `app-arm64-v8a-release`（绝大多数现代手机） | **21.8 MB** |
| `app-armeabi-v7a-release`（老旧 32 位设备） | 15.8 MB |
| `app-x86_64-release`（模拟器） | 23.4 MB |
| `app-universal-release`（不确定目标时） | 67.4 MB |

Lint 配置为 `abortOnError = true` —— 错误会直接中断构建。两类检查被显式关闭并写明了理由：
`Typos`（拼写检查按英文规则工作，而界面是法语，只会产生噪音）和 `UnusedResources`
（部分文案是为后续阶段预先翻译的）。剩余 4 条警告均为提示性质：targetSdk 未取最新、
两个依赖有更新版本、图标目录的 `-v26` 限定符。

### 测试分层

| 位置 | 需要设备 | 覆盖内容 |
|---|---|---|
| `app/src/test/` | 否 | 全部业务逻辑：金额运算、过期计算、余额投影、用例、SQL 构造 |
| `app/src/androidTest/` | **是** | Room DAO、Keystore 真实加解密 |

业务逻辑全部下沉到不依赖 Android 的 `domain` / `core` 层，因此绝大多数测试可在纯 JVM 上秒级运行，不需要 Robolectric。

---

## 5. 安全模型

完整说明见 [SECURITY.md](SECURITY.md)。要点：

- 卡号、PIN、二维码/条码内容使用 **AES-256-GCM** 加密后才写入数据库；密钥由 Android Keystore 生成且不可导出，支持 StrongBox 时自动启用。
- 明文凭证只在用户**主动请求并通过身份验证**后，短暂存在于内存中；离开详情页立即清除。
- `CardSecrets.toString()` 已被重写为脱敏输出，`LogRedactor` 保证日志与崩溃报告不含敏感信息。
- `FLAG_SECURE` 默认开启：禁止截屏，并在最近任务列表中隐藏内容。
- `allowBackup=false`：Keystore 密钥不可导出，云备份只会产生无法解密的数据，同时避免元数据外泄。
- 应用在 Phase 1 **不申请 INTERNET 权限**，网络能力随 Phase 3/4 一并引入。

---

## 6. 成本

| 组件 | 费用 | 备注 |
|---|---|---|
| 全部 Phase 1 功能 | €0 | 纯本地，无网络 |
| ML Kit 本地 OCR（Phase 2） | €0 | 设备端运行，无配额 |
| ZXing（Phase 2） | €0 | 开源库 |
| Firebase Auth + Firestore（Phase 4） | €0 | Spark 免费层，用量远低于配额 |
| Gemini API（Phase 5） | €0 | 免费层，用户自备密钥 |

⚠️ **免费层并非永久承诺**。Google 可随时调整 Firebase Spark 与 Gemini 免费层的配额与条款。应用的设计保证：即使这些服务全部不可用，核心功能仍然完整。

⚠️ Gemini 免费层的数据使用条款与付费层不同，免费层的内容**可能被用于改进产品**。因此 Phase 5 会在设置页明确提示，且绝不上传卡号、PIN 或任何可兑换的码。

---

## 7. 已知限制

1. **OCR 的准确率取决于图片质量**：解析器在识别不确定时**宁可留空也不猜**，并在表单顶部列出待补充与存疑的字段。模糊照片、花哨字体、斜向拍摄都会降低识别率。
2. **尚无家庭同步**：数据仅存于本机。`syncState` 字段与 repository 接口已预留。
3. **仪器测试未在本环境执行**：开发环境（WSL2）缺少 KVM，无法运行 Android 模拟器。`androidTest` 下的测试（Room DAO、Keystore 真实加解密）已编写并**通过编译验证**，但需要你在真机或带硬件加速的模拟器上执行。
4. **targetSdk 仍为 36**：已按 AndroidX 要求用 compileSdk 37.2 编译，但未把 targetSdk 提到 37 —— 那会启用一批尚未在真机上验证过的运行时行为变更。真机验证后可直接上调。
5. **多币种仅为模型预留**：`CurrencyCode` 支持多币种，但仪表盘只汇总参考币种（默认 EUR）的卡片，不做汇率换算。
6. **代码注释为法语**：与法语界面保持一致，但与"代码使用英文"的约定存在偏差，可按需统一改为英文。

---

## 8. 后续改进方向

- Phase 2–5（见上表）
- 口令加密的本地导出 / 导入，作为云同步之外的备份与共享手段
- 数据库整体加密（SQLCipher），在字段级加密之上再加一层
- Room 迁移测试（schema 已配置导出至 `app/schemas/`）
- Compose UI 测试与无障碍审查

---

## 9. 文档索引

| 文档 | 内容 |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | 分层结构、关键架构决策与取舍 |
| [REQUIREMENTS.md](REQUIREMENTS.md) | 需求清单与实现状态对照 |
| [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) | 分阶段计划与验收标准 |
| [SECURITY.md](SECURITY.md) | 威胁模型与安全措施 |
