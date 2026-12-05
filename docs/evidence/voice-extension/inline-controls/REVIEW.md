# 语音扩展同页开关

基准为 `dev@fbdf89887af0dde25296daa936c126adf4093a9c`。开工重新核查分支、HEAD、工作区和暂存区；`git fetch origin dev` 后与远端差异为 `0 0`，工作区干净，`git diff --check` 退出 0。用户要求按 N转发截图在语音扩展页直接开关，指定使用 Nice 与 HERO 技能，完成后统一中文提交推送。

## 实现范围

- `VoiceExtensionPage.kt`：移除两个功能各自的设置子页，标题固定为「语音扩展」。本页同时展示「语音转文字」和「语音消息预览」，直接复用 N转发的 `PaymentSwitchRow`，继承相同主题、条目尺寸和页面间距，不新增外层卡片或说明文字。
- 两个开关分别调用既有 `SettingsModel.update` 写入 `voice_to_text.enabled` 与 `voice_preview.enabled`，保留原独立状态、默认值、即时落盘、宿主通知和已开启目录更新。转文字开启后在下方显示「指定联系人和群聊」，关闭只隐藏入口，不清空名单。
- `FeatureScreens.kt`：分组、搜索／已开启目录的原功能路由都显示同一设置页；旧路由与已保存导航状态可继续使用，不再显示单功能中间页面。
- 名单仍复用原全高 `PaymentContactSelection`。保存、取消、系统返回及开关被关闭时均回到 `voice-extension`；从分组或两个目录别名返回均为 `category-chat`。
- 原语音转换、播放器、原生调用、Hook、共享菜单、配置定义及备份、运行时、生命周期和版本号均未修改。版本仍为 `1.0.139（148）`。

## 生效链、资源与关联边界

当前开关仍沿用既有 `SettingsModel.update → pendingUpdates/flushEdits → ConfigStore → 宿主配置通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures` 绑定。两个真实安装器及微信 8.0.78（3180）主进程、ClassLoader 和签名约束沿用[首次移植审查](../REVIEW.md)。本轮只替换设置页的直接操作入口，没有新增资源、Hook 目标、回调阶段或共享适配器，因此复用仍有效的运行时及关联消费者证据，不重新扩大组合测试范围。

预算前后相同：转文字 `256 KiB`，预览 `24 MiB`；全局缓存声明 `693,272,576 B`，上限 `693,305,344 B`，余 `32 KiB`。这些数字是准入权重，不是设备 RAM 测量。本轮无新增线程、队列、缓存、运行时临时文件、功能或配置字段。

## 当前工作树验证

验证使用 JDK17，顺序执行 SDK/API102/Compose 编译和项目检查，不运行 Gradle、不构建 APK、不操作微信、不跟踪 CI。实际命令、返回码与输入核对归档于本目录 `results.json`、`sdk-validation.json` 和 `source-review.json`；日志为 `sdk.log`、`project.log`。源码核查覆盖两开关的独立配置写入、名单显隐／保存／取消／系统返回、目录旧路由及 N转发共享组件保持。

| 本轮检查 | 返回码与结果 |
| --- | --- |
| `python3 scripts/check_payment_page_sdk.py` | 0；983 个生产输入，SDK/API102/Compose 与 javac 通过，重复类 0，编译期间及最终核对输入变化 0 |
| `python3 scripts/check_project.py` | 0；项目静态守卫、配置／备份及既有 JDK 回归通过 |
| 当前工作树源码／导航核查与 `git diff --check` | 0；两个独立开关、目录别名与名单所有返回路径已核查，运行时及共享组件无差异 |

本地检查与真实显示分别记录：静态源码和 SDK/Compose 编译不证明设备像素或触控通过。上一版运行时专项和共享消费者结果保持其原 JVM 替身边界，不冒充本轮重跑结果。

## 用户验收与交付

用户在要求本轮布局调整前已明确反馈两个语音功能「验收成功」，据此上一提交基本实机验收记为 `2/2`；旧证据中的待验收数量保留为历史时点。新的同页布局、点击开关、名单显隐及返回体验尚待用户实机确认；Android/R8、完整原生组合及量化长期性能未补测，不能从基本验收或本地检查推导通过。

固定备份目录为 `/storage/emulated/0/1-Nice备份/voice-extension-inline-20261205/`，含修改前基线、最终文件和 Git 闭环回执。源码清单依次为①现场与需求、②页面与导航、③本地验证、④统一提交推送；第④项以真实中文提交、远端 `dev` 同 SHA 和干净工作区作为完成凭据，见该备份目录最终 `git-close.json`。
