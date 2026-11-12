> 后续实机反馈与修复：用户确认1.0.41仅微信ID生效，其余四项不生效。本文件保留首次源码交付与八组本地检查的历史证据，不能据此认定五项实机通过。1.0.42新增修复及最终三组本地证据见[修复审查](repair/REVIEW.md)与[修复交付](repair/DELIVERY.md)。

# 资料页扩展本轮交付核对

Nice 1.0.41（50），目标微信8.0.78（3180）主进程。Nice实施基准为`b0acf344b1c0c393a21acab942c28b9787956697`，pl/dev只读参考基准为`678d1bf887926c077eceacdd17f0989f3bd402dc`。

本轮源码与本地交付按①原版业务／真实宿主链路、②统一配置与Nice主题页面、③生产实现与资源／组合回归、④最终证据与统一Git交付推进。①至③已完成；④以包含本记录的中文提交成功推送、origin/dev同哈希、工作区干净及差异检查通过闭环后计4/4。可用`git log -1 --format='%H %s' -- docs/evidence/profile-extension/DELIVERY.md`定位包含本记录的交付提交；Git结果以仓库实际记录为准，本记录不预填推送结果。实机验收0/1，Android/R8与长期性能继续待验收。

## 已完成范围

- 「功能区 → 黑科技 → 资料页扩展」独立入口与二级设置页，三级颜色页及前缀／颜色弹窗使用Nice Material 3/Compose；五个子开关默认关闭，任一开启只计一个功能，十项用户设置均进入统一备份。
- 微信ID、添加时间、实名尾字、进群时间及邀请人按原版数据与业务链移植；保持原生请求、roomdata、绑定、退出下限、历史补缺和建群捕获，重接libxposed API102与Nice代际所有权。
- 核查全部实际声明与候选路径；常驻10个资料目标，原77图关联组合87，补查动态1。完成两种启停顺序、80轮重开、10处资料安装故障、六个既有功能反向故障、清理失败重试和跨代载荷计费。
- 删除通用Preference setter探测和重复通知；内容／颜色／样式未变复用资料行。群ID点击补绑定限定标题，不改父容器与相邻条目，关闭恢复原状态并保留宿主新监听器。
- pl只读，未触碰其他仓库或用户手机。修改既有生产文件限于版本、统一定义／安装器、功能入口／返回路由及共享颜色编辑器的双色支持；原三色默认调用保留。既有组合fixture保留77图基线，新增87图在资料页专项验证；容量fixture增加独立测试Method池，不放宽生产限额。

## 最终本地证据

[checks.json](checks.json)的八组命令全部退出0：项目、生产SDK/API102联合编译、全部设置页Compose编译、运行状态、原功能组合、真实脚本解释器、插件服务及资料页专项。日志SHA256逐项核对。682个非文档、非证据输入在检查前后及交付前完全一致；见[inputs-before.json](inputs-before.json)、[inputs-after.json](inputs-after.json)及[precommit.json](precommit.json)。文档链接与空白差异检查通过；凭证与个人数据模式扫描中的6处手机号形态命中均位于同一源码SHA256字段，已核对实际源码摘要，属于哈希数字片段。其余扫描无命中；这是提交审查，不等同于覆盖所有数据类型的自动证明。

此前方法池不足的失败记录保留initial-*；点击补绑定修订前完整8/8保留[pre-click-review/checks.json](pre-click-review/checks.json)及同目录日志；新增点击回归首轮通知断言失败记录保留[click-review-initial-profile.log](click-review-initial-profile.log)。它们均为历史快照，最终通过仅以根目录checks.json和其日志为准。详细说明见[REVIEW.md](REVIEW.md)。

## 待验收与适配边界

未运行Gradle、未构建本地APK，未执行Android Lint／manifest合并／R8；提交后不跟踪CI。真实ART/API102、Tinker当前类、微信布局／渐变／点击、beforetransfer及群协议、数据库事务和真实多功能业务，以及至少60分钟同条件帧耗时／CPU／GC／内存仍待集中实机验收。本地替身行为和SDK编译不转换成实机或量化性能结论。

Nice运行观察数据替换为no-backup私有有界文件，不迁移pl SharedPreferences历史缓存，也不属于十项设置备份；容量拒绝与覆盖面限制见[功能说明](../../PROFILE_EXTENSION.md)。任意可信脚本的反射／SQL／JNI副作用必须逐插件审核，本轮87图不代表任意脚本兼容。用户实机步骤见[集中验收](../../PROFILE_EXTENSION.md#集中实机验收)。
