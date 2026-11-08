# 首版工程验证

- 验证源码：7a588a6（官方 Wrapper 与发行包 SHA256 校验）。
- 本地：XML、应用 ID、初始模块边界检查、javac --release 17 -Xlint:all -Werror 通过。
- 行为：逆序清理、清理及报告异常隔离、幂等关闭、迟到资源、容量拒绝、100 轮登记关闭竞态、配置校验通过。
- 云端：[run 42435762323](https://github.com/vip772/Nice/actions/runs/42435762323)。Lint、Debug、R8 Release、runtime 构建、调试 APK 及报告上传均通过。
- 首轮 SDK tools 下架、第二轮旧 Wrapper 校验失败均保留在历史 CI 中；第三轮使用官方 Wrapper 后通过构建。
- 本地没有运行 Gradle、没有构建 APK。
- 尚未执行设备安装、浅深色及字体缩放、桌面裁剪和启动检查；不宣称实机验收。
- 无微信注入、备份导入导出、完整功能状态机，无内存和流畅度收益证明。

## 第二项 API102 框架

用户确认第一项实机验收成功。
第二项源码 1a81591：本地 CoreChecks、FrameworkChecks、SDK 定向 javac 通过。
[CI run 42438704941](https://github.com/vip772/Nice/actions/runs/42438704941) 的 Lint、Debug、R8 Release、runtime 构建、最终 APK 入口和作用域检查通过。
SDK37 不可获取和 R8 编译期依赖缺失的失败记录保留，分别修正为 SDK36 + 官方 API classes 编译期依赖及应用侧 R8 接口依赖。
尚待第二项实机验收，未取得宿主内存或流畅度数据；整体完成数 1/5。

统一验收：安装0.2.0，在支持API102的框架启用Nice并选微信，重启微信后刷新Nice中的宿主读取记录；
修改总开关和安全模式后刷新读取记录；导出备份、改设置、恢复备份并确认模块关闭且安全模式开启；
损坏文件恢复应被拒绝且原配置不变；重启Nice确认配置持久化；重置后保持默认安全状态。
尚无微信业务功能，不能据此验证具体业务Hook或长期性能。

用户已确认第二项实机验收成功；以上待验收描述为当次交付历史。已验收清单 2/5，第三项单独验证。

## 第三项示范功能
源码 619f849：CoreChecks、FrameworkChecks、KeepScreenOnChecks 及 SDK36/API102 定向 javac 通过。
[CI run 42440366903](https://github.com/vip772/Nice/actions/runs/42440366903)：Lint、Debug、R8 Release、runtime 与最终 APK 入口检查通过。
测试 APK 0.3.0 已下载并通过 ZIP CRC 检查。未执行新版实机行为及长期性能验收；已验收清单 2/5。

## 第三项用户验收确认
用户在 0.3.0 交付后明确确认“验收通过，开始下一项”，第三项记为已验收，清单完成数 3/5。
本轮未另外执行设备行为测试或性能测量；无新增长期内存或流畅度数据。
第四项进入需求确认，具体功能清单及优先级待确定。
