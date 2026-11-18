# 1.0.79 选择恢复与刷新

用户确认1.0.78实机通过；本轮三项调整待新版实机验收。

- 点赞与评论按当前动态记录恢复选择，稳定置顶已选联系人；复用ForwardUi已有空选择与清空入口。空选择直接保存，评论无需输入正文。
- 评论保存以当前选择和正文替换该动态伪评论；写入时携带旧条目清除旧伪节点，真实节点由原codec保留。
- 伪转发成功后主线程读取当前ImproveSnsTimelineUI的getUiComponents，定位ImproveDataUIC.J7列表并调用既有MvvmList.w刷新。原生3180 smali确认签名；只扫描本页最多64个组件，列表仅弱引用。
- 日志shared.callback/HostEnvironment.requireWorker存在确定调用路径：FakeForwardNative.active在主线程保护及刷新回调中调用directory.account。改用ForwardHost.sameAccount原生账号校验及安装账号快照，避免主线程数据库访问。
- 无新增Hook、无预算扩展；共享选择参数默认确定，其他消费者行为不变。转发全组覆盖关联九功能双顺序、80次重开和失败回滚；项目与SNS防撤回关联检查退出0；SDK/API102联合编译结果以本次最终命令为准。

未运行Gradle/APK、未操作手机、不追踪CI。真实UI、自动刷新时序、ART/R8和性能仍待验收。
