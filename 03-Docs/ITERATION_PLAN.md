# 代码迭代路线图

**基线**：v1.1.0，2510 行 Kotlin。P0 已实施（见 `P0_IMPLEMENTATION.md`）。本文件记录 P1/P2 建议，尚未实施。

## 一、时间窗口提醒（已完成）

项目尚未发布时是唯一「零迁移成本」窗口——P0 已在此窗口内完成 PBKDF2 迭代提升、密码策略升级、指数退避与 Room schema 导出基线。这些改动若放在发布后，都需要版本化迁移路径。窗口现已关闭：**后续任何加密格式/摘要算法变更，必须同时提供版本前缀与双算法兼容**。

## 二、P1 — 第一个功能迭代（建议）

| # | 建议 | 现状依据 | 工作量 |
|---|---|---|---|
| 1 | Markdown 渲染 | `NoteEditScreen` 占位写着"支持简单 Markdown"，实际只原样存储。加编辑/预览双 Tab，用轻量自绘或 compose-markdown；不要上 WebView | M |
| 2 | 搜索性能优化 | `NoteRepositoryImpl.search()` 全量解密后内存 filter，千条笔记每次输入都全量解密。短期在仓库内缓存解锁期间的解密列表 | M |
| 3 | 回收站/软删除 | 当前删除不可恢复。加 `deletedAt` + 30 天清理 + 回收站入口（需 Room Migration） | M |
| 4 | 备份导入策略 | `replaceAll` 全量覆盖，误导入会清空现有笔记。加"将替换 N 条"确认与"按 `updatedAt` 合并"模式 | M |
| 5 | 多标签与文件夹 | 当前 `Note.tag: String?` 单标签。先做 `note_tags` 关联表，文件夹用 `folder:*` 前缀复用；触发 DB v2 与备份 `SNBKP/2` | L |
| 6 | 遗留风险闭环 | SAF/生物识别弹窗期间 `onStop` 误触自动锁定 → 加系统弹窗豁免标记；密码状态改用 `TextFieldValue` 缓冲 | S–M |

## 三、P2 — 中期演进（建议）

| # | 建议 | 说明 |
|---|---|---|
| 1 | 高安全模式（可选开关） | 威胁模型明确 root 设备可调用 Keystore 解密主密钥。用生物识别密钥封装主密钥副本，冷启动解封到内存；默认关闭避免体验崩坏 |
| 2 | 云同步 | `BackupDataSource` 端口已预留，同一加密字节流可直接接远端。实现 RemoteBackupDataSource + 冲突解决，口令永不上传 |
| 3 | AGP 升级 | 8.5.2 → 8.6+/8.7，移除 `suppressUnsupportedCompileSdk` |
| 4 | Release 签名 + CI | 配置 signingConfig 与 keystore 保管；GitHub Actions 跑 assemble+lint+test |
| 5 | 工程化 | `libs.versions.toml` 统一版本；清理废弃 API（statusBarColor、setUserAuthenticationValidityDurationSeconds） |

## 四、不建议做

自研加密算法、用 RSA 加密正文、为搜索上可搜索加密（SSE 复杂度远超收益且弱化机密性）、拆多模块（2510 行单模块收益低于维护成本）、KMP 跨平台。

## 五、执行顺序建议

P1-1 Markdown → P1-2 搜索缓存 → P1-3 回收站 → P1-6 遗留风险闭环；之后按用户反馈决定 P1-5 多标签 / P2 云同步。
