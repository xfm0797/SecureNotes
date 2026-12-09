# P0 迭代实施报告

**日期**：2026-12-09　**范围**：`ITERATION_PLAN.md` 中 P0 的 6 项　**结果**：5 项代码落地完成，1 项受环境限制部分完成。

## 一、总览

| 项 | 内容 | 状态 | 验证 |
|---|---|---|---|
| P0-1 | 真机回归 7 项 | ⚠️ 部分完成 | 沙箱无模拟器/真机，改由 16 个 JVM 单测 + instrumentation 骨架覆盖可自动化的部分；7 项真机步骤仍需人工执行 |
| P0-2 | `FLAG_SECURE` 防截屏/防任务预览 | ✅ 完成 | `MainActivity.kt:31`，编译通过 |
| P0-3 | 密码强度 + PBKDF2 600k + 指数退避 | ✅ 完成 | 密码 6–12 位字母数字；退避 30s→60s→300s；6 个专项单测通过 |
| P0-4 | 领域层去除 data/Android 依赖 | ✅ 完成 | `grep` 确认 domain 目录无 `android.*` / `data.*` import |
| P0-5 | 核心逻辑单元测试 | ✅ 完成 | **16 个用例全部通过**（此前 NO-SOURCE） |
| P0-6 | Room Migration 骨架 | ✅ 完成 | v1 schema 已导出到 `app/schemas/`，instrumentation 测试源码编译通过 |

全量验证：`assembleDebug` + `assembleRelease` + `lintDebug` + `testDebugUnitTest` = **BUILD SUCCESSFUL**，lint 无 Error（2 Warning + 1 Info，均为既有 Manifest 提示）。

## 二、逐项改动明细

### P0-2 防截屏
- `MainActivity.kt`：onCreate 加 `window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)`。单 Activity 架构下覆盖锁屏页与所有笔记页；代价是禁用用户主动截屏（安全优先的刻意取舍）。

### P0-3 密码强度与锁定策略
| 位置 | 改动 |
|---|---|
| `PasswordPolicy` | 6–12 位、字母或数字（`isLetterOrDigit`）；保留 `isValidPin` 别名兼容旧调用 |
| `CryptoManager` | PBKDF2 迭代 120,000 → **600,000**（OWASP 建议） |
| `VerifyPasswordUseCase` | 锁定改**指数退避** 30s → 60s → 300s（封顶）；新增 `lockoutLevel` 持久化连续锁定次数；成功解锁归零 |
| `SecurityPreferences` | 新增 `lockoutLevel` 字段（SharedPreferences，commit=true） |
| UI | LockScreen/SettingsScreen 文案与输入过滤改为字母数字，键盘类型 `NumberPassword` → `Password` |

### P0-4 领域层解耦（架构债）
新增 4 个领域端口 + 1 个常量归属：

| 新增文件 | 作用 |
|---|---|
| `domain/repository/CredentialStore.kt` | 认证凭据存储端口 |
| `domain/repository/PasswordHasher.kt` | 密码派生/校验端口 |
| `domain/repository/NoteCipher.kt` | 字段加解密端口 |
| `domain/repository/AuthClock.kt` | 时间源端口（函数式接口） |
| `domain/model/AuthConstants.kt` | `UNLOCK_TOKEN` 常量归属领域层 |
| `domain/util/SecureWipe.kt` | `CharArray.wipe()` 归属领域层 |

data 层实现：`SecurityPreferences : CredentialStore`、`CryptoManager : PasswordHasher, NoteCipher`、`SystemAuthClock : AuthClock`；`AppModule` 补 4 个 `@Binds`。`NoteRepositoryImpl` 改依赖 `NoteCipher` 接口。日志调用抽到 `AppLogger`（容错包装，便于纯 JVM 测试）。

**收益**：认证用例与 Repository 现在可在纯 JVM 上完整测试，这是 P0-5 能落地的前提。

### P0-5 单元测试（16 个）
| 测试类 | 覆盖 |
|---|---|
| `AuthUseCasesTest`（10） | 密码策略边界、设置密码擦除数组、正确/错误解锁、失败计数、**指数退避三级**、锁定期内拒绝、自然结束重试、成功重置退避 |
| `NoteRepositoryImplTest`（4） | 保存时加密、**编辑保留 createdAt**、单条密文损坏隔离 + 告警、未加密笔记明文读取 |
| `SessionManagerTest`（2） | 初始锁定态、unlock/lock 切换 |

依赖：`junit4`、`kotlinx-coroutines-test`、`mockito-core`。用 `TestClock` 可控时间精准验证退避，无需真实等待。

### P0-6 Room Migration 骨架
- `NotesDatabase`：`exportSchema = true`；`ksp { arg("room.schemaLocation", "$projectDir/schemas") }`。
- v1 schema 已导出到 `app/schemas/.../1.json`（纳入版本控制）。
- `app/src/androidTest/.../DatabaseMigrationTest.kt`：验证 v1 基线表结构，并预留 v1→v2 迁移模板。后续任何 schema 变更若未写 Migration，Room 会编译期告警。

## 三、⚠️ 兼容性提醒（重要）

本次 P0 包含两处**格式不兼容变更**：

1. **PBKDF2 迭代 120k → 600k**：旧版生成的密码摘要无法通过新算法校验，用户会被锁在门外。
2. **密码策略 4–8 位纯数字 → 6–12 位字母数字**：旧密码长度/字符不满足新规则。

**之所以现在可以安全修改，是因为项目从未发布、无历史用户数据。** 若未来 App 已上线再调整这些参数，必须：给密码摘要加版本前缀、新旧算法双验证、登录成功后用新参数重签摘要。同理，之前的 AAD 变更也属于此类。

## 四、P0-1 真机回归：仍需人工执行

沙箱无 Android 模拟器/真机，无法完成 `CODE_REVIEW.md` 第六节的 7 项运行时验证。其中可自动化的部分已由单测覆盖（密码锁定、数据一致性、备份恢复逻辑），但以下**必须真机**确认：

1. 首次设密码 → 新建笔记 → 杀进程 → 密码解锁 → 编辑（`createdAt` 不变）
2. `FLAG_SECURE` 生效：截屏失败、最近任务卡片无内容预览
3. 5 次错误后倒计时显示正确；杀进程重启后倒计时仍在（跨进程持久化）
4. 导出加密备份 → 清空数据 → 恢复，字段一致
5. 生物识别解锁；系统新增指纹后凭据失效提示
6. 旋转屏幕期间触发生物识别，回调命中当前 ViewModel
7. 手动破坏一条密文，列表仍可打开且显示告警横幅

建议在 API 26 与 API 34 各一台设备上执行。

## 五、验证命令

```bash
cd /workspace/SecureNotes
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
./gradlew assembleDebug assembleRelease lintDebug testDebugUnitTest --no-daemon --console=plain
./gradlew compileDebugAndroidTestKotlin --no-daemon   # instrumentation 源码编译
```
