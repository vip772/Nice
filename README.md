# Nice

面向微信功能模块的独立 Android 项目。应用名 **Nice**，包名 **com.nice.mm**。
Material 3 设置界面支持系统浅色、深色和 Android 12+ 动态取色。
应用图标采用固定橙色背景与黑色 Nice 字样，提供自适应、传统及单色图标。

## 当前范围

第 1 至 3 项已由用户实机验收，清单进度 3/5。
已实现原生 API102 注入、功能生命周期、有界任务、统一配置持久化、只读通信、备份恢复及安全停用。
首个业务功能为微信前台保持亮屏，默认关闭，支持微信 8.0.78（3180）主进程，接入配置备份和关闭清理。
第三项源码 619f849，CI run 42440366903 的 Android/R8 构建及 APK 检查通过。
第四项进入功能范围确认，第五项未开始；没有长期内存或流畅度收益结论。
参见 [第二项范围与边界](docs/STAGE2.md)、[第三项实现与验收](docs/STAGE3.md)。
## 验证

本地执行 `python3 scripts/check_project.py`，检查基础架构边界并编译执行纯 Java 行为测试。
GitHub Actions 执行相同检查、Android Lint、Debug 及 R8 Release 构建。
Debug APK 使用 CI 调试签名，仅供测试；Release 未签名，正式发布需单独配置签名。

参见 [开发规范](AGENTS.md)、[架构](docs/ARCHITECTURE.md)、[进度](docs/ROADMAP.md)。
尚未指定公开许可证。
