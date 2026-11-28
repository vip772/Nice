# 失败与验证条件记录

- 首个输入颜色行为回归复现旧整代重装后input_hint=FAILED；修正为原位配置后七变量通过。chat-v3仍因旧断言要求“模板必须重装”退出1，随后改为检验生产统计所有者不变，并补合并／拒绝重试／迟到隔离，最终chat-v4退出0、23148断言。
- 早期底栏夹具缺SDK实际存在的getFirstVisiblePosition；补齐真实平台签名后通过，最后工作树home-r2再次退出0。未更改生产条件来迁就夹具。
- 首轮项目检查退出1：共享颜色保存增加validHex门控，头衔检查仍只匹配旧enabled表达式。已更新真实回调抽取和夹具selected／hex，保留旧源码对照的匹配能力；project-r2为0。
- 首轮宿主状态检查退出1：HostRuntime新增configure调用而其独立测试缺InputHintRuntime服务替身。按该检查既有服务边界补签名，status-r2为0；实际业务另由聊天专项验证。
- 头衔完整回归默认硬编码的Compose1.8.0 AAR不在本机；随后旧编译器reflect路径、SDK目录缺外置collection依赖分别失败。新增显式--sdk复用现有生产依赖解析，保持默认旧模式，完整member-page-r5和最终source-only均为0。真实Foundation和当前保存／取消回调执行，不将其称作触摸／像素验收。
- 曾出现终端分页占用、前置rg正则错误、工作目录复用拒绝，以及Python等待子进程OSError(38)。分别退出分页、使用新工作目录并核验独立rc；不将无标签“8”或中间PASS计作整组结果。最终ui-r3为0，sdk-final实际rc和result.json均为0。
- 原整仓归档仅留下72MiB partial.tar，不是完整备份。本轮交付使用相对于已发布基准的全部变更文件ZIP＋binary diff＋清单，完成ZIP CRC与逐文件内容复核，保留partial历史文件且不当作有效备份。

原始失败／成功日志按原名存于固定备份目录的run-logs.zip；不将失败记录改写为成功。新版实机及旧历史异常仍按REVIEW.md保留边界。
