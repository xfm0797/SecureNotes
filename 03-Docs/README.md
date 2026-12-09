# 安全笔记（SecureNotes）

轻量、私密的安卓个人笔记 App。Kotlin + Jetpack Compose + Clean Architecture + MVVM，支持加密存储、密码/生物识别解锁与加密备份。目标 Android 8.0+（API 26+）。

## 技术栈

| 层 | 技术 |
|---|---|
| UI | Jetpack Compose + Material3 + Navigation Compose |
| 架构 | Clean Architecture + MVVM，依赖方向 `ui → domain ← data` |
| DI | Hilt |
| 异步 | Coroutines + Flow |
| 本地存储 | Room + SQLCipher（整库 AES-256） |
| 加密 | Android Keystore + AES-256-GCM（字段级）+ PBKDF2-HMAC-SHA256 600k（密码摘要） |
| 测试 | JUnit4 + kotlinx-coroutines-test + Mockito（JVM）、Room MigrationTestHelper（instrumentation） |

## 目录结构

```
app/src/main/java/com/example/securenotes/
├── data/
│   ├── local/          # NoteEntity / NoteDao / NotesDatabase（schema 导出至 app/schemas/）
│   ├── crypto/         # CryptoManager / BackupManager
│   ├── backup/         # AndroidBackupDataSource（SAF 文件读写）
│   ├── preferences/    # SecurityPreferences（实现领域端口 CredentialStore）
│   ├── util/           # SystemAuthClock / AppLogger
│   └── repository/     # NoteRepositoryImpl
├── domain/
│   ├── model/          # Note / AuthConstants
│   ├── repository/     # 端口：NoteRepository / BackupDataSource / CredentialStore /
│   │                   #       PasswordHasher / NoteCipher / AuthClock
│   ├── session/        # SessionManager
│   ├── util/           # SecureWipe
│   └── usecase/        # auth（密码/锁定/生物识别）、note（CRUD/搜索/备份）
├── ui/                 # navigation / lock / notelist / noteedit / settings / theme
├── di/                 # AppModule / DatabaseModule
└── MainActivity.kt     # FLAG_SECURE + 后台自动锁定
```

领域层不依赖任何 Android SDK 或 data 层类型——所有平台能力通过端口接口注入，便于纯 JVM 单测。

## 安全设计

- **双层加密**：字段级 AES-256-GCM（密钥在 Keystore，不可导出）+ SQLCipher 整库加密。
- **AAD 上下文隔离**：笔记字段与数据库口令的密文绑定不同 AAD，不可互换。
- **启动密码**：6–12 位字母或数字，PBKDF2-HMAC-SHA256 600,000 次迭代 + 随机盐，摘要落库。
- **指数退避**：连续 5 次错误锁定 30s → 60s → 300s（封顶），成功解锁归零。
- **生物识别**：独立 Keystore 密钥，每次使用需认证；解锁令牌经认证后的 Cipher 解密校验。
- **防泄露**：`FLAG_SECURE` 禁止截屏与最近任务预览；`allowBackup=false`；密码字符数组用完即擦除。
- **加密备份**：独立口令派生密钥，`SNBKP/1` 格式，可安全外带；云同步通过 `BackupDataSource` 端口预留。

> ⚠️ **格式不兼容变更**：PBKDF2 迭代（120k→600k）与密码策略（4–8 位数字→6–12 位字母数字）均已调整。项目尚未发布故无历史数据；若未来已上线再改，必须加摘要版本前缀与迁移逻辑。AAD 的引入同理。

## 构建与测试

当前工程在隔离沙箱中用国内镜像构建（官方 Gradle/Maven 域名不可达），仓库配置见 `settings.gradle.kts` 注释。

```bash
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
./gradlew assembleDebug assembleRelease lintDebug testDebugUnitTest --no-daemon --console=plain
./gradlew compileDebugAndroidTestKotlin --no-daemon
```

- Debug 产物：`app/build/outputs/apk/debug/app-debug.apk`
- Release 产物：`app/build/outputs/apk/release/app-release-unsigned.apk`（**未签名**，上架前需配置 signingConfig）
- 单测报告：`app/build/reports/tests/testDebugUnitTest/index.html`
- lint 报告：`app/build/reports/lint-results-debug.html`

## 相关文档

- `CODE_REVIEW.md` — 代码评审问题清单与修复对照
- `BUILD_REPORT.md` — 工具链安装与首次编译验证
- `P0_IMPLEMENTATION.md` — P0 迭代实施明细与兼容性提醒
- `ITERATION_PLAN.md` — 后续迭代路线图（P1/P2）
