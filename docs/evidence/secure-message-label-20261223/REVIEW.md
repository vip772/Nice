# 反安全消息：名称与配置兼容性回归
> **历史阶段快照**：以下 BLOCK／候选结论只对应当时工作树，不代表当前准入。后续双版本适配和验证见[2026-12-24 交付](../secure-message-8080-full-20261224/REVIEW.md)。

基于 `dev@826326e67a` 加[发送侧候选](../secure-message-8080-outbound-20261223/REVIEW.md)的工作树。下列检查在改名后运行，命令、返回码与输出摘录见 [results.json](results.json)。没有覆盖此前候选的回执。

- `SecureMessageSettings.ANTI_TITLE` 同时供 `SecureMessagePage` 和目录关键词使用。编译产物中第二张开关卡显示“反安全消息”，仍绑定 `ANTI`。页面标题“安全信息”、路由 `secure-message`、功能 ID `secure_message`、键 `secure_message.anti`、默认关闭及备份策略均保持不变。
- `SecureMessageChecks.catalog()` 新增 5 条断言：标题、唯一搜索结果、父项与路由、原配置键、已有值在已开启目录中的归属。安全信息 8,942 条断言、RuntimeServices/API102 替身 1,803 条断言通过。`SecureMessageFeature` 仅改注释。
- SDK/API102/Compose 编译通过，复核 1,154 个生产输入无变动。旧版 `3ba937ce31` 与当前配置的 4 组合 × 4 条保存／备份路径、双版艾特、JDK 17 项目检查和 69 项宿主准入矩阵均通过。
- 未增加 Hook 或资源。功能仍申报 11 个独占修改目标和 15 个句柄；全局缓存声明 941,761,672 / 941,794,440 字节，余量 32,768 字节。预算与改名前相同，不是实测 RAM。

[准入矩阵](../../HOST_COMPATIBILITY_MATRIX.md)不变：仅 3180 允许，3220 和未知版本拒绝。此次未调整接收、菜单或发送行为。未运行 Gradle 或构建 APK；Android/R8、ART、设置页显示、配置通知、覆盖安装、真实双端行为及 60 分钟性能尚未实机验收。
