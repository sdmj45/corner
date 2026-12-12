# CLAUDE.md

## 项目定位与技术栈
The Corner：家庭礼品卡管理 Android 应用，离线优先、本机加密、零运营成本。
Kotlin + Jetpack Compose (Material 3) + Room + Hilt + WorkManager；ML Kit 本地 OCR/条码；
Gradle (Kotlin DSL)，JDK 17，minSdk 26 / targetSdk 36。界面默认法语（内置英/简中），文档用中文。

## 核心目录结构（一级）
- `app/` — 唯一 Android 模块 `:app`，包名 `com.thecorner`
  - `src/main/java/com/thecorner/{core,data,domain,presentation,di}` — 分层：domain 可脱离 Android 测试
  - `src/test/` JVM 单测；`src/androidTest/` 仪器测试；`schemas/` Room 迁移 schema
- `firebase/` — Firestore 规则、规则测试（`test-rules.sh`，需 JDK 21+）；家庭共享为预留功能
- `legacy-python-scaffold/` — 旧 Python 脚手架，已弃用，勿改
- `gradle/` — 版本目录与 wrapper

## 常用命令（优先最小范围）
- 单测（单类）：`./gradlew :app:testDebugUnitTest --tests "com.thecorner.xxx.YyyTest"`
- 全量单测：`./gradlew testDebugUnitTest`
- 仪器测试（需设备）：`./gradlew connectedDebugAndroidTest`
- Lint：`./gradlew lint`
- Typecheck：无独立命令，用 `./gradlew :app:compileDebugKotlin`
- 构建：`./gradlew assembleDebug`
- Firestore 规则测试：`firebase/test-rules.sh`

## 工作规则（省 token）
- 先用 grep/Glob 定位，只读相关文件；不通读仓库，不重复读未改动文件。
- 跳过 `build/`、`.gradle/`、`.idea/`、依赖与生成物、`schemas/` 与数据文件。
- 命令输出用 `tail`/`grep` 过滤，不输出整个文件。
- 最小改动，只用局部编辑，保持现有分层架构，不改无关代码。
- 复杂任务先说方案再动手；先跑相关测试，范围大或高风险再跑全量。
- 改动 Room 实体须同步迁移与 `schemas/`。

## 红线与约定
- 严禁输出或提交密钥/凭据：`google-services.json`、`gs-*.json`、`secrets.properties`、`*.api_key`、`*.jks`/`*.keystore`、`local.properties`、`.env`、`.dev.vars`。
- 卡号/PIN 只能加密存储，不得写入日志或明文输出。
- 余额变动只追加账本，不得修改历史记录。
- 不删除平台验证文件；不覆盖无关改动；未经授权不 commit/push。
- 不编造测试结果。

## 文档索引（按需读取，勿通读）
- `README.md` — 项目概览、进度、技术选型、构建命令
- `ARCHITECTURE.md` — 分层架构与数据模型详解
- `REQUIREMENTS.md` — 功能需求
- `DEVELOPMENT_PLAN.md` — 分阶段开发计划
- `SECURITY.md` — 加密、威胁模型与安全策略
- `FIREBASE_SETUP.md` — Firebase 配置步骤

## 压缩上下文时
保留：已改文件列表、关键决策、测试结果、未完成事项。
