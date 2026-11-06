# Firebase 配置指南（Phase 4 · 家人共享）

> 本文档面向项目拥有者，记录 Firebase 控制台一次性配置步骤。
> 配置完成后，加入新家庭成员**不需要**再碰控制台。

## 为什么是这套选型

| 决策 | 结论 | 理由 |
|---|---|---|
| 计划 | **Spark（免费，不绑卡）** | 超额行为是停用服务到月底，**不是扣费**。结构上不可能产生账单。 |
| 数据库 | **Cloud Firestore** | 安全规则可跨文档读取（`get()`），足以在无服务端的前提下表达家庭成员校验。 |
| 服务端代码 | **完全不用** | Cloud Functions 不在 Spark 计划内，必须绑卡。全部授权逻辑放进安全规则。 |
| 卡片照片 | **不同步，仅存本机** | Cloud Storage 自 2026-02-03 起即使零用量也必须绑定付款账户。 |
| 登录方式 | **邮箱 + 密码** | 免费、无配额，且不需要 SHA-1 签名指纹和 OAuth 同意屏幕。 |
| 卡号 / PIN | **端到端加密后同步** | 服务器只存密文；密钥由家庭口令在本机派生，永不上传。 |

## 免费额度（2026-11 核实）

| 项目 | Spark 额度 | 本项目预估（3 人） |
|---|---|---|
| Firestore 存储 | 1 GiB | < 5 MB |
| Firestore 读 | 50,000 次/天 | < 500 次/天 |
| Firestore 写 | 20,000 次/天 | < 100 次/天 |
| Firestore 删 | 20,000 次/天 | 极少 |
| Firestore 出流量 | 10 GiB/月 | < 100 MB/月 |
| Authentication | 无配额限制 | — |
| App Check | 无配额限制 | — |

**余量约 100 倍。** 超额只会暂停同步，本地数据（Room）始终可读写。

**未来定价变化风险**：Google 已两次把原本免费的产品移到必须绑卡（Cloud Functions、Cloud Storage）。
若 Firestore 某天也如此，本项目的退路是：应用在无同步时功能完整，可直接退回单机模式，或改用其他后端——
因为同步层与领域层是分离的。

---

## 控制台配置步骤

### 1. 注册两个 Android 应用

debug 版包名带 `.debug` 后缀，**两个都要注册**，否则调试版连不上。

> 项目设置 → 你的应用 → 添加应用 → Android

| 字段 | 应用 1 | 应用 2 |
|---|---|---|
| 软件包名称 | `com.thecorner` | `com.thecorner.debug` |
| 应用别名 | The Corner | The Corner (debug) |
| SHA-1 | **留空** | **留空** |

SHA-1 只有 Google 登录、电话登录、Dynamic Links 才需要，邮箱密码登录不需要。

### 2. 下载 google-services.json（两个都下）

> 项目设置 → 常规 → 你的应用 → 每个应用卡片下方的「下载 google-services.json」

控制台为每个应用各提供一个下载按钮。文件格式里的 `client` 数组**可以**同时容纳多个
包名，Gradle 插件在构建时按当前包名挑选匹配的那一条；但控制台到底导出项目级文件
（含两条）还是单应用文件（只含一条），不同版本的行为并不一致。

**因此两个都下载，不要猜**，分别另存为仓库根目录下的：

| 来源应用 | 另存为 |
|---|---|
| `com.thecorner` | `gs-release.json` |
| `com.thecorner.debug` | `gs-debug.json` |

然后按内容二选一处理：

- 若任一文件已同时包含两个包名 → 直接重命名为 `app/google-services.json`
- 若各自只含一个 → 合并两者的 `client` 数组成单个文件（`project_info` 必然相同，
  合并是安全的），或分别放入 `app/src/release/` 与 `app/src/debug/`

以上四个路径均已被 `.gitignore` 覆盖。

> 验证命令：`grep -o '"package_name": "[^"]*"' app/google-services.json`
> 应当列出 `com.thecorner` 与 `com.thecorner.debug`。
> 若构建时报 `No matching client found for package name`，就是少了一条。

### 3. 开启邮箱密码登录

> Authentication → 开始使用 → Sign-in method → 电子邮件/密码 → **启用**

**不要**启用下方的「电子邮件链接（无密码登录）」。

### 4. 创建 Firestore 数据库

> Firestore Database → 创建数据库

- **位置：`eur3 (europe-west)`** —— ⚠️ **不可逆，建好无法更改**。选欧洲是为了延迟和 GDPR。
- 模式：**以生产模式启动**（规则默认拒绝一切）

⚠️ **不要选「测试模式」**：测试模式的规则是 30 天内允许任何人读写你的全部数据。

### 5. 确认留在 Spark 计划

左下角应显示 **Spark**。不要升级到 Blaze。

---

## 关于 google-services.json 的安全说明

这个文件**不是密钥**，和 Gemini API key 性质完全不同：

- 它包含的 `api_key` 只是项目标识符，用于路由请求，**不授予任何数据访问权限**
- 它本来就会被打包进 APK，任何人反编译都能拿到，这是设计如此
- 真正的防线是 **Firebase Authentication + Firestore 安全规则**：
  没有有效登录态、且不在家庭成员表里，拿着这个文件也读不到任何一个字节

仍然将它加入 `.gitignore`，理由是避免把项目标识符公开到代码仓库，而非它是机密。

---

## 家庭口令（由应用内设置，不在控制台）

卡号和 PIN 在上传前用家庭口令派生的密钥加密：

- 派生算法 PBKDF2-HMAC-SHA256，高迭代次数，每个家庭独立随机盐（盐存在 Firestore，盐不是机密）
- 加密算法 AES-256-GCM，与本机 Keystore 加密使用同一套原语
- 派生出的家庭密钥随后封存进本机 Android Keystore，**不需要每次启动重输**

⚠️ **家庭口令丢失则密文永久无法解密。** 服务器没有副本，Google 没有副本，我也没有。
这是端到端加密的必然代价，也正是它的意义。
