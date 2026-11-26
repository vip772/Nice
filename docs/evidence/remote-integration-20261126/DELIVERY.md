# 远端整合交付：2026-11-26

## 结果与版本

- 分支：`dev`；整合基线：`7d2383018798194b883b6be7c592b0f33538b7e0`（远端四个提交已快进合入）。
- 本次源码版本：Nice **1.0.122（131）**。
- 整合保留：首页文字颜色、消息气泡及消息文本颜色本地工作；同时保留远端首页悬浮底栏、关闭清理／共存修复、依赖解析与 CI 配置。
- 资源上限：缓存声明从整合前远端 234 MiB 调整为 **366 MiB**，计算为既有基线 98 + 首页文字颜色 4 + 消息气泡 128 + 首页底栏 136 MiB。各功能申报未削减。该数值是准入容量，不是 RAM 实测。附件预算按气泡方案保留。
- 整份整合前工作树备份：`/storage/emulated/0/1-Nice备份/remote-integration-20261126-084355`。临时保护 stash `pre-remote-integration-20261126` 保留。

## 本地验证

将保留的原生方法转储／编译日志尾随空白做了格式性清理，以通过仓库差异检查；验证正文和源代码语义未改。

以下在整合后当前工作树运行，均未运行 Gradle 或构建 APK：

| 检查 | 命令／范围 | 结果 |
|---|---|---|
| 项目结构与回归 | `python3 scripts/check_project.py` | 退出 0，包含功能目录、生命周期、首页底栏依赖守卫等 |
| 消息目标与 API102 | `NICE_MESSAGE_WORK=/tmp/nice-message-bubble/remote-integration-20261126 python3 scripts/check_message_details.py --skip-unavailable-host-dex --skip-kxml-parser-smoke` | 退出 0；缺失的冻结微信 DEX 哈希和 KXML smoke 明确跳过，不视作验证 |
| 支付／共享 API102 | `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | 退出 0；434 个 Java、265 个 Kotlin 源码联合编译及生产共享回归 |
| 底栏资源预算 | `python3 scripts/check_home_bar_runtime.py --suite resources --work /tmp/nice-homebar-resources-integration-20261126` | 退出 0 |
| 底栏中央资源及共享 Hook | `python3 scripts/check_home_bar_runtime.py --suite central --sdk /tmp/nice-message-bubble/remote-integration-20261126/sdk --work /tmp/nice-homebar-central-integration-20261126` | 退出 0；生产中央资源、Owner 与共享目标回归 |
| 消息文本颜色 | `python3 scripts/check_message_text_color.py --reuse-message-work /tmp/nice-message-bubble/remote-integration-20261126` | 退出 0 |
| 首页文字颜色 | `python3 scripts/check_home_text_color.py --reuse-message-work /tmp/nice-message-bubble/remote-integration-20261126` | 退出 0 |
| 消息气泡 | `python3 scripts/check_message_bubble.py --reuse-message-work /tmp/nice-message-bubble/remote-integration-20261126` | 退出 0；14 图片槽、绑定、清理／附件、双功能共存回归 |
| 宿主状态及恢复 | `python3 scripts/check_host_runtime_status.py`、`python3 scripts/check_payment_restore_runtime.py` | 均退出 0 |
| 备份归档 | `python3 scripts/check_payment_backup_archive.py` | 退出 0 |
| 差异格式 | `git diff --check`、`git diff --cached --check` | 退出 0 |

### 未通过／阻塞检查

- `python3 scripts/check_payment_page_sdk.py` 未通过：完整 app/runtime SDK 编译未包含底栏新增 `MaterialSymbols`、`ProgressiveBlur`、`org.intellij.lang.annotations.Language` 依赖。
- 为补齐依赖尝试执行 `python3 scripts/check_home_bar_ui.py --deps-only --report-dir /tmp/nice-homebar-integrate-deps` 两次，均在解析 AndroidX Lifecycle Maven POM 时发生 TLS/读取超时，无法取得依赖锁并重跑全设置页 Compose 编译。因此全量设置页 SDK/Compose 检查标记为阻塞，不将相关错误归为已修复或已通过。
- 未运行 Android/R8、Gradle、APK；未做微信 ART／真实显示／触摸和长期性能验收。

## 最终提交状态

整合源码提交：`8d1b53c5cf6f140081163c478ad92438bd96ac7a`（`整合远端并接入首页文字颜色与消息气泡`）。本交付记录单独补充；远端推送及最终工作区状态由会话交付记录核验。实机验收仍待用户执行。
