# 运行时

原生 libxposed API102，依赖 core，不依赖 Compose 或设置 UI。
包含注入入口、宿主控制线程、配置存储和受限 IPC；已打包进 app。
具体范围与尚待验收边界见 docs/STAGE2.md。

艾特扩展位于 `features/mention`，平台 UI 与头像装饰位于 `platform`，均由 FeatureContext 归属清理；API 102 修改型 Hook 经独占目标和失败保护适配。当前适配微信 8.0.78（3180）主进程，完整证据和待验收范围见 [移植记录](../docs/MENTION_EXTENSION.md)。
