# 首版工程验证

- 验证源码：7a588a6（官方 Wrapper 与发行包 SHA256 校验）。
- 本地：XML、应用 ID、初始模块边界检查、javac --release 17 -Xlint:all -Werror 通过。
- 行为：逆序清理、清理及报告异常隔离、幂等关闭、迟到资源、容量拒绝、100 轮登记关闭竞态、配置校验通过。
- 云端：[run 42435762323](https://github.com/vip772/Nice/actions/runs/42435762323)。Lint、Debug、R8 Release、runtime 构建、调试 APK 及报告上传均通过。
- 首轮 SDK tools 下架、第二轮旧 Wrapper 校验失败均保留在历史 CI 中；第三轮使用官方 Wrapper 后通过构建。
- 本地没有运行 Gradle、没有构建 APK。
- 尚未执行设备安装、浅深色及字体缩放、桌面裁剪和启动检查；不宣称实机验收。
- 无微信注入、备份导入导出、完整功能状态机，无内存和流畅度收益证明。
