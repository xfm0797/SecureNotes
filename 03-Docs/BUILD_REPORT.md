# 构建与测试报告（v1.1.0）

**日期**：2026-12-08　**目标**：在隔离沙箱中安装完整安卓工具链，对 `SecureNotes` 执行真实编译与静态测试。

## 一、结论

| 任务 | 结果 | 说明 |
|---|---|---|
| `./gradlew assembleDebug` | ✅ BUILD SUCCESSFUL（32s） | 41 个任务，13 执行 / 28 缓存 |
| `./gradlew assembleRelease` | ✅ BUILD SUCCESSFUL（1m35s） | 含 R8 混淆与资源压缩，产出**未签名** APK |
| `./gradlew lintDebug` | ✅ 通过（无 Error） | 3 条提示：2 Warning + 1 Information |
| `./gradlew testDebugUnitTest` | ✅ BUILD SUCCESSFUL | **NO-SOURCE**：项目当前没有单元测试源 |

此前评审报告中的“未执行真实编译”已由本报告取代：项目现已能在真实 Android SDK 环境下完整构建。

## 二、环境与工具链

| 组件 | 版本 / 来源 |
|---|---|
| OS | Ubuntu 22.04 linux/amd64，8.2 GiB 内存 |
| JDK | Zulu OpenJDK 20（20+36）；`compileOptions`/`jvmTarget` 仍为 17 |
| Gradle | 8.7（Wrapper 从 `mirrors.cloud.tencent.com/gradle` 下载） |
| Android Gradle Plugin | 8.5.2 |
| Kotlin / Compose Compiler / KSP | 2.0.20 / 2.0.20 / 2.0.20-1.0.25 |
| Hilt / Room / SQLCipher | 2.51.1 / 2.6.1 / 4.5.4 |
| Android SDK | Platform 35 (rev.2)、Build-Tools 34.0.0、Platform-Tools 35.0.2 |
| Maven 仓库 | 阿里云 `google`/`public`/`gradle-plugin` + 腾讯云 `maven-public`（官方域名在本沙箱不可达） |

安装过程中处理的三个环境问题：

1. 环境预置的 `/root/.gradle/init.gradle` 存在语法错误（未加引号的 URL、`mavelCentral()` 拼写），会使任何 Gradle 构建在初始化阶段失败 → 已修正为合法脚本。
2. 官方 Gradle/Maven 域名解析到同一代理 IP 且连接超时，`sdkmanager` 拉取 manifest 反复握手失败 → 改为从腾讯镜像直接下载 SDK zip 并解压到标准目录；仓库地址改走国内镜像（见 `settings.gradle.kts` 注释，可一行还原官方源）。
3. 原项目缺少 `gradlew`、`gradlew.bat`、`gradle-wrapper.jar`，无法用 Wrapper 构建 → 已用 Gradle 8.7 生成并纳入源码包；新增 `local.properties` 指向本机 SDK（不应提交到版本库）。

## 三、本轮修复的真实编译错误

| # | 错误 | 修复 |
|---|---|---|
| 1 | `Could not find net.sqlcipher:android-database-sqlcipher:4.5.4` | SQLCipher 4.5.4 的 Maven **groupId 是 `net.zetetic`**（Java 包名仍是 `net.sqlcipher.database.*`）。修正 `app/build.gradle.kts` 依赖坐标。此为原代码必然失败的阻塞项，评审阶段未发现。 |
| 2 | 3 × `This material API is experimental`（`NoteListScreen` / `NoteEditScreen` / `SettingsScreen` 的 `TopAppBar`） | 三份 Compose 文件顶部加 `@file:OptIn(ExperimentalMaterial3Api::class)`。 |
| 3 | AGP 警告：`compileSdk = 35` 仅测试到 34 | `gradle.properties` 增加 `android.suppressUnsupportedCompileSdk=35`（仅抑制提示，不改变行为）。 |

编译通过后的非阻断警告：`setUserAuthenticationValidityDurationSeconds` 与 `Window.statusBarColor` 在 Java 侧已废弃；`libsqlcipher.so` 无法被 strip（正常，native 库需保留）。

## 四、APK 产物校验

| 产物 | 大小 | SHA-256 | 签名 |
|---|---|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | 31 MB | `dc0e4a05af6211f6cf76d872f11e0cb384ce1b18724742436fe2b5a291dc6903` | v2 签名有效（Android Debug 证书，RSA 2048） |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | 15 MB | `4dc0ac638ea57858fa97a5f4f846505035cb66a62ac2f84a80111c8d32d7e1d9` | **未签名**（项目未配置 release signingConfig，上架前必须签名） |

Debug APK 结构已确认包含 `lib/arm64-v8a/libsqlcipher.so` 等 native 库及 16 个 dex 文件。Release 包经 R8 后体积约为 Debug 的一半。

## 五、lint 结果

共 3 条，均在 Manifest，**无 Error、无安全相关警告**：

- `RedundantLabel`（Warning）：Application label 与组件 label 重复，可删除其一。
- `DataExtractionRules`（Warning）：`android:allowBackup` 在 Android 12+ 已废弃；当前显式设为 `false` 是私密笔记的刻意选择，建议后续补 `dataExtractionRules` 以覆盖 Android 12+ 设备。
- 1 条 Information 级提示。

## 六、尚未执行的验证与建议

1. **真机/模拟器回归**：沙箱无 Android 模拟器，未安装 APK 运行。需按 `CODE_REVIEW.md` 第六节清单在 API 26 与 API 34 真机验证首次设密码、解锁、备份恢复、生物识别与锁定倒计时。
2. **单元测试缺失**：`testDebugUnitTest` 为 `NO-SOURCE`。建议优先补 `CryptoManager` 的加解密往返/篡改检测、`BackupManager` 的 `SNBKP/1` 格式解析、`SessionManager` 状态切换；Keystore 相关用例可选 Robolectric，其余用纯 JVM + fake repository。
3. **Release 签名**：当前仅有 unsigned APK；正式发布需配置 `signingConfigs` 并妥善保管 keystore。
4. **AGP 版本**：AGP 8.5.2 对 compileSdk 35 为“可构建但未正式测试”。生产环境建议升级到 AGP 8.6+（与 Gradle 8.7 兼容）后移除抑制开关。
5. **合规交付**：`local.properties` 含本机 SDK 路径，不应提交版本库；源码包中保留它是为了在当前沙箱复现构建。

## 七、复现命令

```bash
cd /workspace/SecureNotes
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
./gradlew assembleDebug assembleRelease lintDebug testDebugUnitTest --no-daemon --console=plain
```
