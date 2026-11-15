# 一键强停白色图标调整

基准：Nice/dev `002632ebbf56a762aebcc1ec2b3e88172546fc3c`，只读参考 pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`。版本为 Nice 1.0.59（68）。用户在提出本次颜色调整时明确确认 Nice 1.0.58（67）“一键强停”验收成功；旧交付文档中的待验收状态保留为当时快照。用户未提供性能或 Android/R8 数据，此确认不转记为本版白色图标验收。

## 修改和边界

微信 8.0.78／3180 主进程：按真实 `rg.getView(int, View, ViewGroup)` 方法及 `rg.d:wg` 字段安装成功返回观察。原生方法每次新建菜单行，先按本代 helper、当前 adapter、菜单数组、行对象和私有 ID 确认归属，再对该行控件 `0x7f0a38f8` 的 Drawable 隔离状态并设置白色；不持有 View，不修改普通菜单行或宿主方法返回值。DEX 声明与哈希由菜单专项核查；方法体依据原始 [host-body-evidence.json](../host-body-evidence.json) 和 `/tmp/nice-stop-smali/com/tencent/mm/ui/rg.smali`（相同 SHA256）审阅，其中第 96–104 行新建布局、第 118–128 行定位图标、第 198–210 行设置图片资源。

功能预算为 2 个独占修改目标、1 个 after 订阅、4 个功能通用句柄（含 1 个转交句柄）；共享观察管理器另计 1 个物理句柄。三个目标全安装完成才就绪；安装失败回滚、关闭释放、卸载失败保留额度及重试。未新增工作线程、任务、缓存或轮询。生产源码搜索未发现其他功能使用此精确目标；动态插件可能请求任意目标，冲突时拒绝而非覆盖，不能保证任意第三方插件组合无冲突。

## 验证记录

- [本次三个命令](verified/results.json)分别退出 0：项目／配置检查、全新 SDK/API102 编译与菜单行为／相关功能组合、Compose 页面编译。日志分别为 [project](verified/project.log)、[terminate](verified/terminate.log)、[compose](verified/compose.log)；现有编译警告保留。
- 菜单 JVM 替身覆盖白色、普通项和共享 Drawable 不受污染、不同 helper／adapter、伪造身份、缺图标、宿主异常、着色异常、关闭后迟到回调、20 次启停、双向目标冲突及三个安装点失败回滚。关联 11 消费者／118 目标和 80 次整图重开通过。这些是替身测试，不代表 Android 实际绘制、性能或实机验收。
- [输入稳定性记录](verified/input-stability.json)显示检查期间唯一变化为 `README.md` 的顶部说明，故执行器整体 `state` 保持 `failed`，不篡改原始汇总。其余 917 项快照前后一致，交付前重新核对当前哈希与检查后快照也一致；README 差异仅追加本版文字，检查脚本没有读取 README。`docs/` 与 `AGENTS.md` 不属于该快照。
- [首次检查](final/results.json)项目及菜单命令失败：项目既有 `FrameworkChecks:119` 并发断言失败，随后项目复跑通过，无法仅凭此次现象断定其原因或宣布修复；菜单测试代理漏处理 API102 无参数 `proceed()`，已修正。首次页面编译通过，失败证据保留。第二次快速检查时测试文件被我在编译中途修改，夹具版本不一致，导致编译失败，见 [attempt-2](attempt-2/terminate.log)；随后固定输入重跑得到上述结果。

本版白色图标及普通行颜色隔离尚待用户实机确认；未运行 Gradle、未构建 APK、未操作手机，Android/R8、真实 ART 绘制和长期性能未验证，推送后不追踪 CI。
