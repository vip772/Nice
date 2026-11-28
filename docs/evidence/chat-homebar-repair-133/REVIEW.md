# Nice 1.0.133（142）聊天与首页底栏修复

## 范围、基准与状态

- 基准：`dev@5244466395b27280f5b4262b7f0495dafe5f65b4`，开始时工作区干净。本轮保留全部源码、夹具及失败记录；远端联网复核无新增提交。
- 用户授权：全部完成后统一中文提交推送；实机由用户操作。固定源码清单①定位、②实现、③允许的本地验证完成3/4；④备份、提交树核对、普通推送及远端同SHA后闭环。Git实际结果另写固定接续文件，不以本文代替提交结果。
- 本轮修正已证实的源码缺口；**新版实机仍待验收**。历史 `e06df1b` 异常仍未定位，不计为已修复。

## 1. 修改菜单与设置页面

微信8.0.78（3180）主进程、宿主ClassLoader下，原生 `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,android.view.View,android.view.ContextMenu$ContextMenuInfo):void` 从行tag取得 `ps`，调用实例零参 `ps.c():com.tencent.mm.storage.e9`。旧Nice只接受直接消息或字段声明类型为e9的包装层，漏掉该真实方法访问路径。

`EditMessageRuntime` 安装时解析并校验精确方法，回调复用；保留直接消息和字段备用路径。新增无直接e9字段的ps夹具。原生菜单调用次数、清理、条目对象身份、修改位置、文本／引用／本地转账编辑、首次原文与恢复均不改变。设置页删除原有两段说明；安全边界保留在功能文档，不再显示在该设置页。

不新增或替换Hook、共享名单与全局额度；共享菜单仍按原适配顺序，宿主至多执行一次，异常与独立关闭保持。回归覆盖N转发／群聊分析／脚本菜单的直接适配协议，peer业务体为替身，非全部真实业务验收。

## 2. 输入模板、变量与颜色

- 七个变量点击文字在当前光标处插入，存在选区时替换选区；4096字符上限不变。独立“颜色”按钮进入原主题页面；各变量行最小52dp，不增加第二层页面滚动。
- 共享 `GradientEditor` 原保存回调只编码已应用色阶，直接输入合法十六进制后点保存会漏掉草稿。现将草稿写入当前选中色阶再保存，非法草稿禁止提交；取消、恢复默认、其他色阶与调用方回执保持。共享消费者包括输入提示、消息／首页文字颜色、群员头衔、资料扩展、艾特扩展、首页扩展和侧屏；其共同一／二／三色阶保存体已检查，整批设置源码经真实SDK/Compose编译，头衔草稿批量保存／取消回调另有执行验证。
- JVM回归曾复现颜色变化触发整代重装，在旧代主线程清理未结束时新代处于FAILED。现注册器仅以开关和统计选项决定重装；`HostRuntime` 应用配置后调用 `InputHintRuntime.configure`，弱运行时引用＋按key合并的主线程更新即时刷新模板／颜色，不重建统计所有者。覆盖A→B→A合并、拒绝后相同配置重试、关闭后迟到配置隔离。
- 原生ChatFooter→输入代理→MMFlexEditText／CustomTextView存在CharSequence／Spanned链。**未证明宿主剥离Span，也未用JVM配色通过证明实际像素已着色**；新版真实颜色待设备确认。

统计口径、17项配置与备份、账户隔离、首次原文和共享WCDB协议不变。输入提示默认关闭；无全局TextView着色Hook、延时重刷或轮询。

## 3. 首页底栏自动隐藏

对照 `e06df1b` 和本轮基准，底栏相关生产代码无差异；时间关联不当作根因。此前变更移除了Pager祖先匹配，Recycler真实消费dy被首可见位置／top替代且列表共用方向状态。

本轮恢复Pager祖先身份优先，Activity归属作备用；仅接收当前真实触摸拖动的具体列表弱身份。Recycler以非零消费dy判断方向，ListView以拖动起点首位置／top比较；只在隐藏状态改变时发布，离开首页和切换相关配置时重置。去掉无用Recycler首位置反射，不修改冷启动挂载、玻璃高亮及磨砂／渲染清理逻辑。

JVM专项覆盖无Activity上下文但挂在Pager下的列表、拖动向下隐藏／向上恢复、非触摸／空闲事件不隐藏、双窗口隔离、原生四页与点击、80次沉浸协作和失败资源保留／重试。夹具只执行明确的平台／宿主替身，不证明设备现场唯一根因或真实滚动流畅度。

## 4. 历史异常：仍未定位

旧日志记录一个无具体站点的 `RejectedExecutionException`，以及各两条 `HomeBarOwner$WindowSession.claimFrost:93`、`HomeBarRenderResources.close:15` 的 `IllegalStateException`。现源码分别有每窗口磨砂登记最多4项和图形预约未归还时拒绝关闭的条件，但缺完整异常消息、调用栈及与旧构建匹配的完整现场，不能唯一映射到具体触发分支。

用户提供的映射已在本机解压，R8版本9.1.31；映射ZIP SHA-256 `da8f7448c48d9b3edd73b668c923ccf449d5082b16440816bf5d0855d2b229fb`。旧附件本轮接续时已不存在，继承记录不伪称重新读到原件。**不把这份旧异常归给当前APK，不放宽磨砂额度、不吞异常、不做推测性清理补丁。**

## 5. 预算、独立性与失败清理

- 全目录40功能、缓存准入479 MiB保持；输入20 MiB、编辑8 MiB、底栏136 MiB保持。声明边界不是实测RAM。FeatureDefinitions、FeatureResourcePlan、Hook共享名单、工作线程数均不变。
- `ChatMainQueue` 两消费者仍各有20个独立总额度：更新局部上限18→19，清理预留1保持。输入峰值为16个按footer身份合并键＋footer跨线程键＋统计键＋外观键＝19；再加清理1＝20。不是扩大总队列，不能借用其他功能分区。编辑直接消费者也纳入聊天专项。
- 外观只保留当前与待应用两份有界模板／七对颜色，均由原状态所有者管理；关闭弱运行时引用清空、待执行更新取消，恢复失败继续计费并按原机制重试。无新增线程、持续唤醒或图片资源。
- 修改菜单／发送统计共享适配器、底栏滚动与沉浸／分组相关入口不改物理目标或回调阶段。聊天专项覆盖所有直接Footer与菜单适配消费者，两序启停、80配对启停、13处物理安装失败、卸载失败保留计费、容量拒绝与恢复；底栏专项覆盖窗口资源、两窗口及80次沉浸协作。悬浮标题栏／输入框生产安装恢复另跑；平台、SQL和peer业务替身边界明确。

## 6. 本地验证（仅当前源码）

以下最终有效命令退出码均为0，详见 [results.json](results.json) 和 logs/；日志中间的PASS行不替代整组退出码。

| 检查 | 命令／证据 | 已验证范围 |
| --- | --- | --- |
| 项目 | `python3 scripts/check_project.py`；project.log | 框架／资源／配置备份与静态守卫；后续测试脚本调整再跑source-only合同 |
| SDK/API102/Compose | `python3 scripts/check_home_bar_ui.py --classes-dir /tmp/nice-repair-sdk-final --report-dir /tmp/nice-repair-sdk-final-report`；sdk.log、sdk-result.json | Kotlin和javac均0；822输入、80依赖、无重复类；生产输入交付前复核无漂移 |
| 聊天 | `python3 scripts/check_chat_records.py --sdk /tmp/nice-repair-sdk-final --work /tmp/nice-repair-chat-v4`；chat.log | 23148断言、七变量配色、菜单、双向启停、统计所有者、容量／回滚／原文／共享写入 |
| 设置交互 | `python3 scripts/check_chat_record_ui.py --sdk /tmp/nice-repair-sdk-final --work /tmp/nice-repair-ui-r3`；ui.log | 当前真实回调体、七变量插入、光标／反选／上限、一至三色保存、非法值门控；非渲染UI |
| 底栏 | `python3 scripts/check_home_bar_runtime.py --sdk /tmp/nice-repair-sdk-final --work /tmp/nice-repair-home-r2`；home.log | 当前资源／中央预算／所有者、拖动、双窗口及沉浸协作 |
| 关联悬浮 | `python3 scripts/check_floating_install.py --sdk /tmp/nice-repair-sdk-final --work /tmp/nice-repair-floating`；floating.log | 生产标题栏／输入框安装、恢复、阴影、拒绝与清理 |
| 宿主状态 | `python3 scripts/check_host_runtime_status.py`；status.log | 真实HostRuntime／控制器／注册器及诊断，配置服务与安装器为替身 |
| 共享颜色／头衔 | `python3 scripts/check_member_title_page.py --sdk /tmp/nice-repair-sdk-final`；member-page.log；另 `--source-only` 为0 | 实际Foundation度量与当前保存／取消／重入／开关回调；非窗口触摸或像素 |

失败记录保留于 [failures.md](failures.md) 及固定备份的完整运行日志。未为通过测试放宽生产资源限制或移除断言。

## 7. 实机待验收与交付限制

助手未操作手机／微信，未运行Gradle、未构建APK、未追踪CI。Android/R8、微信ART、真实菜单／Span像素、真实数据库和至少60分钟同条件帧耗时／GC／内存仍待验收。

用户操作目的：确认新版真实运行链，不采集聊天内容。建议用非重要测试消息；编辑仅影响本机，关闭不撤销已保存的本地修改，不在重要交易记录上试验。

1. 开启修改聊天记录，长按文本、引用和非重要转账记录，确认“修改”位置，保存／恢复、重进与重启；与N转发等同开后分别关闭，互不影响。
2. 点击七个变量插入模板，核查光标／选区；分别编辑颜色后直接保存，重启后确认实际提示颜色；与悬浮输入框／沉浸同开并切换关闭顺序，验证原提示恢复。
3. 开启首页底栏自动隐藏，冷启动首页后向下滚动隐藏、向上滚动恢复，跨标签／双窗口／列表重排无串扰；同时复核冷启动即时挂载与高亮未回归。
4. 同条件关闭／单开／多开与反复启停，覆盖滚动、转场、前后台和至少60分钟内存／帧耗时趋势。旧历史异常若再现，仍需与该构建匹配的完整脱敏现场后另行定位。
