# 代码评审报告（v1.0.0 → v1.1.0）

**评审日期**：2026-12-08
**范围**：全部 Kotlin / Gradle / XML 源文件（修复前约 2100 行 Kotlin，修复后约 2500 行）
**方法**：逐文件静态审查 + 依赖图核对 + 关键路径推演。评审后已安装 Android SDK 并完成真实编译（`assembleDebug` / `assembleRelease` / `lintDebug` 均通过），编译期修复记录见 `BUILD_REPORT.md`；运行时真机回归仍待执行。

## 一、结论摘要

| 等级 | 数量 | 说明 |
|---|---|---|
| P0 阻断/数据损坏/安全 | 10 | 含 2 个必然编译失败、3 个数据不可恢复风险 |
| P1 架构/交互缺陷 | 11 | 分层污染、误删、生命周期错配 |
| P2 工程化/文档 | 2 | 威胁模型、平台固有限制 |

**总体判断**：初版功能覆盖完整、分层骨架正确，但**不可直接交付**——存在 2 处编译错误和多处会导致数据丢失的路径。本轮已修复 21 项，2 项作为遗留风险附推荐方案。

---

## 二、问题清单与修复对照

### P0 — 阻断 / 数据 / 安全

| ID | 位置 | 问题 | 影响 | 修复 |
|---|---|---|---|---|
| CR-01 | `AuthUseCases.kt:50` | `hash: String?` 上直接调用 `isBlank()` | **编译失败**（可空接收者） | 改为 `hash.isNullOrBlank()` |
| CR-02 | `AuthUseCases.kt:96` | `crypto.UNLOCK_TOKEN` 通过实例访问 companion 常量 | **编译失败**（Kotlin 不支持） | 改为 `CryptoManager.UNLOCK_TOKEN` |
| CR-03 | `NoteEditViewModel.save` / `NoteRepositoryImpl.toEntity` | 编辑时构造新 `Note` 未携带 `createdAt`，默认值取当前时间 | 每次保存都把创建时间改写；备份与排序语义失真 | ViewModel 保留 `original.createdAt`；Repository 再以库中原值兜底（双保险） |
| CR-04 | `NoteRepositoryImpl.replaceAll` | `clear()` 后逐条 upsert，**无事务** | 恢复备份中途失败 → 全部笔记被清空，不可逆 | `database.withTransaction { ... }` |
| CR-05 | `LockoutRemainingUseCase` / `LockViewModel.refreshLockout` | 用例返回"剩余毫秒"，VM 却赋给"绝对时间戳"字段 | 进程重建后倒计时恒为 0，UI 与实际锁定状态不一致 | 改为 `LockoutStateUseCase` 返回绝对时间戳；`Locked` 分支统一走 `refreshLockout()` |
| CR-06 | `NoteEntity.toDomain` | 单条密文解密抛异常未被捕获，`map` 直接终止 Flow | Keystore 密钥失效或一条数据损坏 → **整个笔记列表打不开** | 逐条 `runCatching` 隔离 + `MutableSharedFlow(replay=1)` 上报，列表页显示告警横幅 |
| CR-07 | `BiometricAuth.kt` | `remember { BiometricPrompt(activity, …) }` 无 key，长期持有 Activity | 配置变更后回调打到旧 ViewModel；Activity 泄漏 | 每次调用新建 Prompt；回调走 `rememberUpdatedState`；`DisposableEffect` 中 `cancelAuthentication()` |
| CR-08 | `SettingsViewModel.changePassword` | 直接调用 `SetupPasswordUseCase`，不校验旧密码 | 进入设置页即可重置启动密码 | 新增 `ChangePasswordUseCase`（先验旧密码），成功后强制重新解锁 |
| CR-09 | 各密码用例 / `BackupManager` | `CharArray` 用后不清零 | 明文口令驻留堆内存 | 新增 `CharArray.wipe()`，用例与编解码器在 `finally` 中擦除 |
| CR-10 | `SecurityPreferences` | 用 `apply()` 异步写凭据 | 设完密码即被杀进程可能丢失摘要，重启误判为"首次使用" | 全部改为 `commit = true` 同步落盘 |

### P1 — 架构 / 分层 / 交互

| ID | 位置 | 问题 | 修复 |
|---|---|---|---|
| CR-11 | `NoteUseCases.kt` | 领域用例直接收 `Context`/`Uri`，且依赖 data 层 `BackupManager`，违反依赖规则、不可单元测试 | 新增 `BackupTarget`（纯字符串）+ `BackupDataSource` 接口；`AndroidBackupDataSource` 承担 SAF IO；`BackupManager` 退化为纯字节流编解码器 |
| CR-12 | `domain/usecase/auth/SessionManager.kt` | 状态容器放在 usecase 包，职责混乱 | 迁至 `domain/session/` |
| CR-13 | `build.gradle.kts` / DAO / LockViewModel | 未使用的 `security-crypto` 依赖、重复 coroutines 声明、未使用的 DAO 方法与注入 | 清理 |
| CR-14 | `NoteListScreen` | 删除按钮直接删，无确认 | `AlertDialog` 二次确认 + `pendingDeleteNoteId` 状态 |
| CR-15 | `NoteEditScreen` | 系统返回/顶部返回直接丢弃未保存内容 | `BackHandler` + `hasUnsavedChanges()` + 放弃确认对话框 |
| CR-16 | `LockScreen` | `LaunchedEffect(Unit) { while(true) delay(1000) }` 常驻死循环，每秒重组整页 | 以 `lockoutUntil` 为 key，仅在锁定期内循环 |
| CR-17 | `NoteListScreen` | `itemsIndexed` 无稳定 key；`SimpleDateFormat` 每个 item 每次重组都新建 | `items(tags, key = { it })`；格式化器 `remember` 上提 |
| CR-18 | `SetupPasswordUseCase` vs UI | 用例允许 4–16 位，UI 限制 ≤8 位 | 抽出 `PasswordPolicy` 单一来源，UI 与用例共用 |
| CR-19 | `BackupManager` | 无魔数/版本、`split("\n")` 遇 `\r\n` 失败、`optLong` 缺字段得 0、未导出 `isEncrypted` | 加 `SNBKP/1` 头 + `lines()` 解析 + 缺失字段回退 + 完整字段导出（含 `isEncrypted`） |
| CR-20 | `DatabaseModule` | 数据库口令解密失败直接抛出底层异常 | 明确抛 `IllegalStateException` 并提示"从加密备份恢复，不要卸载 App"，避免静默新建空库 |
| CR-21 | `CryptoManager` | GCM 无 AAD，不同用途密文可互换；每条笔记都查一次 Keystore | 缓存 `SecretKey` 句柄；`updateAAD()` 绑定 `CONTEXT_NOTE` / `CONTEXT_DB_KEY`；IV 在 `doFinal` 前显式保存 |

### P2 — 遗留风险（本轮未改，附方案）

| ID | 问题 | 推荐方案 |
|---|---|---|
| CR-22 | `MainActivity.onStop` 计时在系统弹窗（SAF 文件选择、生物识别）时也会触发，回前台可能误锁屏 | 用带超时的"临时系统交互"标记（如 `SessionManager.suspendAutoLockFor(120s)`），在 SAF launcher 前后置位，超时后自动失效以兼顾安全；或改用 `ProcessLifecycleOwner` + 前台任务白名单 |
| CR-23 | Compose 的 `String` 状态不可变，密码一旦进入 `TextField` 就无法真正擦除；当前 `wipe()` 只能覆盖派生出的 `CharArray` | 高安全场景改用 `TextFieldValue` + 可变缓冲，或接受平台限制并在文档写明；避免把密码写进日志/崩溃上报 |

---

## 三、关键修复前后对比

**① 备份恢复的事务保护**
```kotlin
// 修复前：中途异常 = 数据全丢
dao.clear()
notes.forEach { dao.upsert(...) }

// 修复后
database.withTransaction {
    dao.clear()
    entities.forEach { dao.upsert(it) }
}
```

**② 领域层去 Android 化**
```kotlin
// 修复前（领域用例签名）
suspend operator fun invoke(context: android.content.Context, uri: android.net.Uri, ...)

// 修复后
suspend operator fun invoke(target: BackupTarget, passphrase: CharArray)
// UI 边界：vm.export(BackupTarget(uri.toString()))
```

**③ 解密容错**
```kotlin
fun List<NoteEntity>.toDomainList(): List<Note> {
    val failures = mutableListOf<Throwable>()
    val result = ArrayList<Note>(size)
    forEach { e -> runCatching { e.toDomain() }.onSuccess(result::add).onFailure(failures::add) }
    reportFailure(failures)   // 只跳过坏数据，不终止 Flow
    return result
}
```

---

## 四、威胁模型（补充文档）

| 攻击者能力 | 现状 |
|---|---|
| 拿到 APK / 反编译 | 无风险：密钥在 Keystore，代码中无硬编码密钥 |
| 拿到应用沙箱文件（未 root） | 无风险：`allowBackup=false` + SQLCipher 整库加密 |
| 已 root 设备、应用数据可读 | **部分风险**：`db` 口令由主密钥加密，主密钥不可导出，但攻击者可在设备上调用 Keystore（无需用户认证）解密。数字密码摘要可离线爆破，但爆破结果并不能直接打开库 |
| 已解锁设备、可操作 UI | 无防护：设计上解锁后即信任会话；靠自动锁定 + 立即锁定按钮缩短窗口 |
| 网络 / 云端 | 当前无网络权限、无云同步；备份文件由独立口令加密，可安全外带 |

**结论**：适合"防随手查看、防丢机、防备份泄露"的个人私密笔记定位；**不是**对抗具备 root 与运行时注入能力的攻击者的方案。若需该等级，应把主密钥设为用户认证绑定（`setUserAuthenticationRequired(true)`）并接受每次读写都要认证的代价。

---

## 五、兼容性提醒

- **AAD 是格式不兼容变更**：本轮 GCM 密文加入 `updateAAD`，旧版本产生的密文无法用新代码解开。当前工程从未发布，无需迁移；若未来已上线，必须增加密文版本前缀与迁移路径。
- **备份格式升级**：`SNBKP/1` 魔数已就位，后续改格式时递增版本号并在 `decode` 中分支处理。

---

## 六、交付前验证清单

1. `./gradlew :app:assembleDebug` —— ✅ 已执行并通过（KSP / Room / Hilt 代码生成均正常，详见 `BUILD_REPORT.md`）。
2. 真机（API 26、API 34 各一台）安装，跑通：首次设密码 → 新建加密笔记 → 杀进程 → 密码解锁 → 编辑（验证 `createdAt` 不变）。
3. 连续输错 5 次 → 倒计时显示正确；杀进程重启后倒计时仍正确（CR-05 回归）。
4. 导出备份 → 清空数据 → 恢复备份，验证条数、标签、`isEncrypted`、`createdAt` 一致。
5. 启用生物识别 → 锁屏用指纹解锁；在系统设置里**新增指纹**后验证凭据失效提示是否可读。
6. 旋转屏幕期间触发生物识别，确认回调仍命中当前 ViewModel（CR-07 回归）。
7. 手动破坏一条笔记的密文（adb 改库需 SQLCipher 工具），确认列表仍可打开且出现告警横幅（CR-06 回归）。
