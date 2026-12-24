# 屏蔽热更新

入口：「功能 → 黑科技 → 屏蔽热更新」。独立开关，默认关闭。切换后请完整重启微信，让已退出的私有进程控制器重新读取配置。

## 生效范围

- 针对微信 8.0.78 / 8.0.80 已确认的 Tinker 热补丁。开启并完成安装后，在自动更新处理器和原已覆盖的手动更新处理器中，阻止类型 2 的补丁进入下载任务或应用方法。类型 1、3、4、未知类型和缺失类型交回宿主。
- 不改普通版本升级、回滚分支、全局网络回调、结果服务或启动加载器。不删除补丁文件，不撤销已经安装的补丁，不取消已经提交给底层服务的工作。旧补丁仍可在重启时加载。
- 没有新补丁下发时，版本号不变不能证明拦截成功。开启可能推迟包括安全修复在内的补丁，按需关闭并重启。

## 安装与退出

`disable_hot_update.enabled` 仍是 Boolean，默认 false，INCLUDE 备份。`FeatureDefinitions` 声明、`RuntimeFeatures` 绑定，主进程经 `HostRuntime.refresh`、私有进程经 `HostChildRuntime` 读取配置和授权并走注册器。DPI 的进程限制和启动快照不变。

工作线程使用 `FeatureContext` 的 DEX 租约定位。每个入口都必须是当前加载器中匹配完整合同的唯一方法；先核实四个方法及两个实例字段，再装两个应用拦截和两个下载拦截。任一失败按本功能回滚，不能仅靠结果回调上报启用。失效代次直接放行，清理失败保留计费和重试。

每进程本功能声明 4 个修改目标、5 个通用句柄（4 个修改及 1 个 DEX 租约）、1 个所有权句柄、1 个能力租约。无新增线程、业务缓存、任务槽或轮询。运行回调只读取预先解析的字段，不做文件访问、DEX 查找或逐次日志。

- [本次双版本定位、证据和复验边界](evidence/disable-hot-update/repair-20261224/REVIEW.md)
- [历史移植范围](evidence/disable-hot-update/REVIEW.md) · [配置兼容记录](evidence/disable-hot-update/compatibility/REVIEW.md) · [首版提交](evidence/disable-hot-update/publish-20261206/REVIEW.md)
