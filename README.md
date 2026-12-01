> **同版本编辑菜单与公告续修（1.0.136／145）**：上一版公告灰底已由用户实机反馈为失败。本轮用 DexSQL、JADX、Smali 核实原生菜单与公告分层，精确补齐选中文字菜单的波纹静态底色判断，以及 `hyi`／`xq` 内层中性填充和原生展开收起后写恢复；保留原生点击和业务。Hook、配置、线程与资源预算不扩。旧版对照、中间失败、最终本地检查及Git交付见[续修审查](docs/evidence/edit-menu-notice-20261201/REVIEW.md)；新版ART／R8、真实显示触摸与长期性能待验收。不Gradle／APK、不操作手机、不追踪CI。以下保留历史快照。

> **同版本公告与好友列表修复（1.0.136／145）**：按微信3180公告结构限定背景语义与外部阴影，保留裁剪／Z／点击，并处理深色透明及隐藏退役；好友直达改为独立圆角描边、条目间距、圆形头像与头像昵称整体居中，长名保留单行省略。三代理分工实施与独立审查，不新增Hook／配置／线程或扩大资源预算。实现、最终验证、失败记录及Git交付以[本轮审查](docs/evidence/notice-friend-style-20261201/REVIEW.md)为准；真实显示触摸、ART／R8和长期性能待验收，不Gradle／APK、不操作手机、不追踪CI。以下保留历史快照。

> **Nice 1.0.136（145）好友直达与聊天体验修复**：在“悬浮群聊统计”启用项正下方新增独立默认关闭的“好友直达”，点击统计居中展示当前群内好友头像／昵称，五行可见并滚动、选择进入私聊；关闭只移除点击入口。历史发言记录删除设置说明，左划引用预解析旧式兼容 setter，避免抬起时展开无关消息元数据。一体式标题将中性底色统一到 Nice／莫奈表面，透明标题改用外部阴影；保留分体、挂件及关闭恢复。46 项目录，新增 17 MiB 独立资源声明，总声明 571506688 B／上限 571539456 B，非 RAM 实测。本轮实现、验证与交付见[审查](docs/evidence/friend-direct/REVIEW.md)，功能见[好友直达](docs/FRIEND_DIRECT.md)。按授权统一中文提交推送；不运行 Gradle／构建 APK、不操作微信、不追踪 CI，真实显示／触摸、ART／R8与长期性能待验收。以下保留历史快照。

> **历史发言记录远端整合（仍为 1.0.135／144）**：已安全整合远端 `f447b4f` 的消息菜单扩展及底栏窗口扩大恢复，完整保留本地「群聊功能 → 历史发言记录」。45 项目录及双方真实安装器并存；六组当前工作树检查退出 0，872 项 SDK/API102/Compose 输入通过。经实际超限对照和所有权审查，缓存准入上限 528 MiB → 528 MiB + 64 KiB，总声明 553680896 B，保留 32 KiB 余量，非 RAM 实测。用户最新已授权适配后全部提交推送，覆盖前阶段仅本地保留约束；Git 完成以实际提交、远端同 SHA 和干净工作区为凭。据[整合审查](docs/evidence/group-member-history/remote-integration-20261201/REVIEW.md)交付，功能见[说明](docs/GROUP_MEMBER_HISTORY.md)。不改版本、不运行 Gradle／构建 APK、不操作微信、不追踪 CI；ART／R8、真实显示与长期性能待验收。以下为整合前历史快照。

> **消息菜单扩展（仍为1.0.135／144）**：从 pl/dev 移植独立默认关闭的「聊天功能 → 消息菜单扩展」，支持5～8列、最多显示3～5排及超出后原生纵向滚动，保留原菜单条目与点击逻辑。接入Nice主题、既有条目尺寸、三项统一备份、API102精确共享与独立清理；声明4帧共256KiB，总缓存553615360B，528MiB上限不扩，非RAM实测。来源、验证及失败记录见[本轮审查](docs/evidence/message-menu-grid/REVIEW.md)。按授权统一中文提交推送，Git以实际核验为准；真实菜单显示／触摸、ART／R8与长期性能待验收，未Gradle/APK、手机操作或CI追踪，pl只读。以下保留历史快照。


> **隐藏条目与底栏关闭修复（仍为1.0.135／144）**：从 pl/dev 移植七个独立默认关闭开关至“美化功能 → 隐藏条目”，使用 Nice 主题、统一备份及受管理生命周期，保留左侧语音切换和平板／手表登录提示。新增128KiB状态声明，总申报553353216B、528MiB上限不扩。修复底栏主线程正常待清理被能力租约误报为异常，实际清理前继续计费。最终860项SDK/API102/Compose编译、项目482条移植断言、完整底栏及关联检查通过，旧失败及验收边界见[本轮审查](docs/evidence/entry-visibility/REVIEW.md)。按用户最新要求统一中文提交推送，实际Git结果另核；ART／R8、真实UI与长期性能待验收，未Gradle/APK、手机操作或CI追踪。以下保留历史快照。

> **状态过滤与底栏图标子页（仍为1.0.135／144）**：日志功能状态仅显示配置关闭、微信停用及异常；底栏新增“自定义图标”独立开关和紧凑子页，关闭恢复默认外观并保留四图四标签。18项及图片统一备份，旧自定义配置兼容保留。854项当前SDK/API102/Compose编译、项目、恢复和完整底栏回归通过，预算保持。上一轮已获用户实机验收成功，本轮新版布局、ART／R8及长期性能待验收；失败记录与交付见[本轮审查](docs/evidence/icons-status-20261201/REVIEW.md)。按授权统一中文提交推送，未Gradle/APK、手机操作或CI追踪。以下为历史快照。

> **悬浮外观与错误日志（仍为1.0.135／144）**：群统计跟随一体／分体标题卡面下方2dp且不扩大标题背景；首页底栏四页支持各自PNG和标签，17项及图片统一备份；历史仅记录错误，加载／状态继续更新当前快照。853项真实SDK/API102/Compose编译及相关本地回归通过，图形34条／136MiB与全局528MiB上限保持，仅增加1个受管理解码槽。审查、失败记录与Git交付见[本轮证据](docs/evidence/floating-customization-20261130/REVIEW.md)。按授权统一中文提交推送，Android/R8、ART、真实显示与长期性能待验收；未Gradle/APK、手机操作或CI追踪。以下为历史快照。

> **2026-11-29 四页沉浸第二轮（仍为1.0.135／144）**：用户已验收首页侧栏；沉浸旧包仍失败。已将首页悬浮底栏两个纯后置回调改为受管理成功观察，预算18修改／0after转换为16修改／2after，句柄、缓存及全局上限不扩。旧生产同夹具冲突复现，当前完整SDK/API102及五组本地检查全0，两个真实安装器80轮双向启停／关闭通过。源码和本地交付完成，新包实机仍待验收；用户现已明确授权统一中文提交推送且不更新版本，Git结果以实际提交和远端核验为准。见[本轮审查](docs/evidence/home-side/immersive-observation-20261129/REVIEW.md)；未Gradle/APK、手机操作或CI追踪。以下为历史快照。

> **1.0.135（144）通知名单续修**：针对用户仍报“返回数据校验”，对齐搜索别名的 Java／Kotlin Unicode 空白规则，并补齐临时列表头像的 SQLite 代码点／UTF-16 安全边界。两个旧生产失败对照、28 种空白、5 种头像边界、标签裁页和通知／成员／支付关联回归已完成，四组本地检查均退出0；两份 Java 生产改动真实 SDK37/API102 定向编译通过，其余841项依赖源码核对不变，未重跑 Compose。版本、预算、Hook、配置和缓存格式均不变；来源数据根因未唯一归因，真实名单及保存仍待验收。详见[续修审查](docs/evidence/notification-response-validation-135/REVIEW.md)。按本会话已有授权统一中文提交推送；未 Gradle/APK、手机操作或 CI 追踪。以下为历史快照。

> **1.0.135（144）同版本修复**：修正通知会话搜索别名截取后空白导致的整页失败；刷新失败后保留已读取会话选择，保存前重新校验宿主账户并隔离超时、换号和退出回调。输入提示先核验统计数据库依赖，再注册界面资源，避免可等待初始化被异步回滚记为失败。六组本地检查通过，843 项生产源码 SDK/API102/Compose 编译；按用户最新要求恢复原版本号，业务源码指纹一致，差异及交付核对见[提交阶段记录](docs/evidence/notification-picker-repair-136/PUSH_DELIVERY.md)。预算／Hook 不扩，原日志 `yu0` 和整体耗时归因边界见[本轮审查](docs/evidence/notification-picker-repair-136/REVIEW.md)。本轮已获授权统一中文提交推送；未 Gradle/APK、手机操作或 CI 追踪，实机与长期性能待验收。以下为历史快照。

> **1.0.135（144）**：移植独立「功能 → 聊天功能 → 自定义通知」，默认关闭，保留 pl/dev 会话与默认规则、免打扰、声音振动、合并、已读及快捷／引用回复，接入 Nice 二三级主题、统一配置／铃声附件备份和受管理生命周期。843 项生产源码 SDK/API102/Compose 编译、通知 3111 条及编辑页 216 条断言等本地检查通过，1506 项项目输入和归档证据复核一致；缓存准入上限 479→511 MiB（新增32 MiB），非 RAM 实测。用户现已授权统一中文提交推送，范围与 Git 闭环见[提交阶段交付](docs/evidence/custom-notification-port-20261129/PUSH_DELIVERY.md)，功能及冷通知／冷头像边界见[功能说明](docs/CUSTOM_NOTIFICATION.md)和[完整审查](docs/evidence/custom-notification-port-20261129/REVIEW.md)。Android/R8、ART、真实通知／动作及长期性能待用户实机验收；未 Gradle/APK、手机操作或 CI 追踪。以下为历史快照。

> **1.0.134（143）**：本地编辑改为规范分表正文CAS、fresh原生解码及当前会话通知；补齐过期草稿、引用XML／同会话级联、首次原文清理与跨实例保存恢复保护。首页底栏仅修自动隐藏live state门禁，惯性／分页／双窗夹具补强。最终六组本地检查全0，1442项输入无漂移，824项SDK/API102/Compose编译、19组编辑边界及7个SQLite条件用例通过；479MiB准入上限不变，非RAM实测。详见[修复审查](docs/evidence/edit-message-immediate-134/REVIEW.md)、[接续审查](docs/evidence/edit-message-immediate-134/CONTINUATION_REVIEW.md)及[最终结果](docs/evidence/edit-message-immediate-134/results.json)。本地验证完成后用户已明确选择统一中文提交并推送dev，Git闭环以实际执行结果为准。ART／R8、真实显示数据库与长期性能待验收；未Gradle/APK、手机操作或CI追踪。以下为历史快照。

> **1.0.133（142）**：修正修改聊天记录的3180行tag方法访问，移除设置说明；输入提示七变量可点击插入、52dp入口及颜色草稿保存／原位更新；首页底栏按真实列表身份和消费方向恢复自动隐藏。SDK/Compose与聊天23148断言、底栏／关联悬浮／宿主状态等本地检查通过，预算479MiB不变（非RAM）。历史e06df1b异常仍未定位，新版ART／菜单配色／滚动与长期性能待实机；不Gradle/APK、不操作微信、不追踪CI。按授权统一中文提交推送，见[本轮修复审查](docs/evidence/chat-homebar-repair-133/REVIEW.md)及其结果记录。以下为历史快照。

> **1.0.132（141）**：新增独立默认关闭的「聊天功能 → 输入框提示／修改聊天记录」，保留pl/dev来源业务并接入Nice主题、统一配置备份、API102共享Hook和受管理生命周期；缓存声明451→479 MiB，非RAM实测。九组本地检查及822项SDK输入核对通过，编辑统计联动／容量回滚边界已覆盖。见[功能说明](docs/CHAT_RECORDS.md)、[审查](docs/evidence/chat-record-port/REVIEW.md)及[交付](docs/evidence/chat-record-port/DELIVERY.md)。按用户授权统一中文提交推送，实际Git结果另核；Android/R8、ART、真实UI／数据库及长期性能待验收，不Gradle／APK、不操作微信、不跟踪CI。下文为历史快照。

> **1.0.131（140）**：修正首页悬浮底栏在首次布局时按较小应用区域预约、铺满窗口后被误拒绝的问题。旧代码失败对照与当前冷启动回归见[窗口尺寸审查](docs/evidence/floating-extension/homebar-window-admission-131/REVIEW.md)。新版微信实机首显待验收。

> 当前圆形头像整合（1.0.130／139）：用户最新授权检查远端、拉取适配后全部提交推送，覆盖下方仅本地保留限制。已备份原工作区并安全快进至7b1a9a5，保留远端自定义头像菜单容错／大账号精确查询／MenuItem身份及52dp入口修复，圆形头像同级条目一并对齐；原来源算法、配置和451MiB缓存准入上限保持。整合后10组本地检查全部退出0、1387项输入无漂移；按最新授权统一提交推送，Git闭环以实际提交/远端同SHA/干净工作区核验，结果以[整合交付](docs/evidence/round-avatar/remote-integration-20261127/DELIVERY.md)为准。未Gradle／APK、不操作微信、不追踪CI；ART/R8／真实头像通知及长期性能仍待实机。下文为历史快照。

> 历史本地移植快照（提交授权前）：当前圆形头像移植：基于 Nice dev@9430470，从 pl/dev@678d1bf 接入独立「美化功能 → 头像扩展 → 圆形头像」，默认关闭、10%～50%弧度及两字段备份、Nice 二三级主题、API102共享头像入口与受管理图片生命周期已落盘。本地项目、圆形/自定义头像、共享消息、首页/分组/SNS及SDK/Compose检查退出0；1386项最终输入无漂移。缓存声明上限418→451 MiB（新增33 MiB），不是进程RAM。源码、本地验证和最终核对见[功能说明](docs/ROUND_AVATAR.md)、[审查](docs/evidence/round-avatar/REVIEW.md)及[交付](docs/evidence/round-avatar/DELIVERY.md)。当前仅本地保留，不暂存、不提交、不推送；未Gradle/APK、手机操作或CI追踪，ART/R8/真实头像通知/长期性能待验收。下列提交授权均为历史，不适用于本轮。

> Nice 1.0.129（138）：修复默认长按菜单读取联系人失败时回滚全部头像处理；快照保留4096项／512Ki UTF-16单元上限，大账号按当前会话精确查询，不扩预算。同资格刷新保留MenuItem点击身份，“自定义头像”入口与同类功能统一52dp最小行高。最终项目、恢复、801生产SDK/API102/Compose/javac及头像80启停与新增菜单回归均0，1388项输入无漂移；52MiB头像／418MiB全局上限不变，非RAM。用户授权统一中文提交推送，见[本轮修复与验收边界](docs/evidence/custom-avatar/menu-repair-20261127/REVIEW.md)。附件不能唯一证明具体联系人数据条件；未Gradle/APK、手机操作或CI追踪，ART/R8／真实显示及长期性能待验收。以下保留历史快照。

> Nice 1.0.128（137）：整合远端2e3eff4的底栏冷启动/绘制隔离/拖动配色修复，保留「美化功能→头像扩展→自定义头像」独立默认关闭、12项与PNG备份、原生通知身份适配及受管理关闭恢复。全量801生产SDK/API102/Compose/javac、项目/恢复、头像/菜单80启停、注册20轮、底栏运行时/挂载/绘制拖动均退出0；预算418MiB上限不再扩大，非RAM实测。按最新授权统一中文提交推送；最新验证与交付见[整合记录](docs/evidence/custom-avatar/remote-integration-20261127/DELIVERY.md)，功能限制见[头像说明](docs/CUSTOM_AVATAR.md)。未Gradle/APK、手机或CI追踪，ART/R8/真实UI通知/长期性能待验收。以下为历史快照。

> Nice 1.0.127（136）：针对重启首页底栏晚切换，底栏运行时优先安装，STARTED 恢复已有原生层级并去掉额外 attached 等待；目录和其他相对顺序、原生四页、Hook／配置／预算不变。8组本地检查全部0，1,366项输入无漂移，790项SDK/API102/Compose生产编译通过且夹具修正后生产哈希复核一致；三个旧路径对照均按预期失败。用户已确认1.0.126闪烁修复，但本版首显时延仍待实机，两个拒绝异常仍未定位，不承诺零帧原生回退。见[审查](docs/evidence/floating-extension/homebar-cold-start-20261127/REVIEW.md)及[交付](docs/evidence/floating-extension/homebar-cold-start-20261127/DELIVERY.md)。按授权统一中文提交推送；不Gradle／本地APK、不操作微信、不追踪CI。
> Nice 1.0.126（135）：针对首页悬浮底栏开启后微信启动闪退，区分旧版 Content 自递归与 1.0.125 的 LayoutNode owner 绘制异常；将原生采样移至 pre-draw，Compose draw 只读快照，增加原生外层绘制守卫、失效闭包校验与故障窗口延后恢复。最终 8 组本地检查全 0，1,366 项输入无漂移，SDK/API102/Compose 790 项编译及外层 host／双窗口回归通过，预算不扩。源码修正不等于实机已修好；新版启动／像素、Android/R8 与长期性能待验收。原通讯录／发现闪烁仍未定位。见[审查](docs/evidence/floating-extension/homebar-startup-crash-20261127/REVIEW.md)及[交付](docs/evidence/floating-extension/homebar-startup-crash-20261127/DELIVERY.md)。按授权统一中文提交推送，不 Gradle／本地 APK、不操作微信、不追踪 CI。
> Nice 1.0.125（134）：移除首页底栏动态重力高光和页面切换动画，修正拖动目标合并及生命周期、两种底栏样式Monet类别取色／原生图标tint、整组图标失败回滚。最终SDK/API102/Compose编译、运行时／预算、真实Recomposer关闭、项目、拖动／颜色、Monet及原始宿主合同检查通过，1359项输入一致，预算未扩大。**通讯录／发现滚动闪烁根因仍未确认，第6项未闭环，不代表六项全部修好**；无依据24px阈值已撤回。见[审查](docs/evidence/floating-extension/homebar-six-20261127/REVIEW.md)及[交付边界](docs/evidence/floating-extension/homebar-six-20261127/DELIVERY.md)。新版ART、实际像素／触摸和长期性能待验收；不Gradle／本地APK、不操作微信、不追踪CI。

> 历史本地头像快照（提交授权前）：基于远端 c373e22 完成「美化功能 → 头像扩展 → 自定义头像」独立接入、12项配置/图片备份、Nice主题及关闭恢复；项目、恢复、797生产源码SDK/API102/Compose/javac和头像/菜单专项均退出0。头像申报52MiB，全局声明上限366→418MiB，非RAM实测；冷通知保持原生同步透传/命中换副本，不重发。完整范围与依赖边界见[功能说明](docs/CUSTOM_AVATAR.md)、[审查](docs/evidence/custom-avatar/REVIEW.md)和[本地交付](docs/evidence/custom-avatar/DELIVERY.md)。不暂存、不提交、不推送；未Gradle/APK、手机操作或CI追踪，ART/R8/真实显示通知及长期性能待验收。

> Nice 1.0.124（133）：删除消息文本颜色重复开关，悬浮扩展三条目收紧为52dp最小高度；用与故障APK完全匹配的R8 mapping、DexSQL和Smali确认首次组合误调ComposeView.Content的递归，改为显式HomeBarContent入口。真实SDK/API102/Compose全量786项编译及字节码调用目标检查通过，预算不变；全部本地回归与Git交付见[本轮审查](docs/evidence/floating-extension/homebar-stack-settings-20261126/REVIEW.md)及[交付记录](docs/evidence/floating-extension/homebar-stack-settings-20261126/DELIVERY.md)。新版显示、ART、Android/R8及长期性能待验收；不Gradle／本地APK、不操作微信、不追踪CI。以下为历史快照。

> Nice 1.0.122（131）远端整合：拉取并快进合入远端首页悬浮底栏及修复，适配保留本地首页文字颜色、消息气泡与消息文本颜色；缓存声明总上限按独立申报合计至366MiB。整合后项目、消息/API102、首页文字颜色、消息文本颜色、气泡、底栏资源／中央共存、恢复及归档专项通过；设置页全量SDK/Compose检查因Maven TLS超时阻塞，细节见[整合交付](docs/evidence/remote-integration-20261126/DELIVERY.md)。未运行Gradle／APK，Android/R8、ART、真实显示／触摸和长期性能待验收。

> Nice 1.0.121（130）：新增独立「美化功能 → 悬浮扩展 → 首页悬浮底栏」，保留附件的页面管理、角标、手势、自动隐藏及液态玻璃；13 项统一备份，设置使用 Nice 主题，渲染按实际生命周期及图形预算管理。与四页沉浸共享磨砂交还，失败清理保留计费并可重试；来源、预算和本地验证见[功能说明](docs/FLOATING_HOME_BAR.md)与[移植审查](docs/evidence/floating-extension/home-bar-20261126/REVIEW.md)。保留远端 0d20f6b 的消息文本颜色，按用户最新授权整合后统一提交推送，见[交付记录](docs/evidence/floating-extension/home-bar-20261126/DELIVERY.md)；Android/R8、ART、真实显示／触摸和长期性能待验收，未运行 Gradle／本地 APK、不操作手机、不追踪 CI。

> Nice 1.0.121（130）本地交付：独立「聊天功能 → 文本颜色与气泡 → 消息气泡」接入14图片槽、默认关闭开关、普通／九宫格图片、精确item绑定、消息文字／莫奈所有权交接及完整附件备份。保留首页文字颜色已有修改。源码／允许本地检查及文档清单3/3，12组最终检查退出0、1351项非文档输入哈希一致；缓存上限102→230MiB、附件64→78／256→704MiB均有容量依据，不是RAM实测。不暂存、不提交、不推送，不Gradle／本地APK、不操作手机或追踪CI；Android/R8、ART／真实显示／触摸与长期性能待统一实机验收。见[功能说明](docs/MESSAGE_BUBBLE.md)、[审查](docs/evidence/message-bubble/REVIEW.md)和[本地交付](docs/evidence/message-bubble/DELIVERY.md)。

> 历史前阶段快照（首页文字颜色）：独立“首页文字颜色”源码、12组允许检查与交付记录已闭环，1344项验证输入一致；入口分组显示名统一为“文本颜色与气泡”，气泡尚未在此快照实施。缓存申报上限98→102MiB，非RAM实测；Android/R8、ART／实际显示及长期性能待验收。不暂存、不提交、不推送，不Gradle／本地APK、不操作手机或追踪CI。见[功能说明](docs/HOME_TEXT_COLOR.md)、[审查](docs/evidence/home-text-color/REVIEW.md)与[交付](docs/evidence/home-text-color/DELIVERY.md)。


> Nice 1.0.120（129）：移植独立「聊天功能 → 文本颜色 → 消息文本颜色」，默认关闭，四色与最多双色渐变统一备份，页面采用 Nice 主题。保留 full-bind 触发，通过共享成功观察、弱恢复账本及莫奈前景交接接入；关闭比较恢复，失败保留计费。声明缓存上限96→98MiB，新功能权重2MiB，非进程RAM实测。已整合远端45aa820的输入框修复；最终检查、来源差异、预算与待验收边界见[功能说明](docs/MESSAGE_TEXT_COLOR.md)、[审查](docs/evidence/message-text-color/REVIEW.md)和[交付](docs/evidence/message-text-color/DELIVERY.md)。不Gradle／本地APK、不操作手机、不追踪CI。

> 同版本输入框修复：保持 Nice 1.0.119（128），补齐参数返回时已有聊天树接管和分批清理完成后的自动恢复，上置面板空壳不单独绘制卡片阴影，替换先归还旧卡；模块卡片同步当前莫奈色板，原生输入填充首录及合并祖先路径补齐。新增一个有所有权的恢复adapter句柄，未新增Hook／任务槽或扩大全局容量。本轮九组本地检查全部退出0，接续1257项输入无漂移（前五组核对哈希后保留、后四组续跑）；失败记录和实机待验边界见[修复审查](docs/evidence/floating-extension/footer-repair-20261125/REVIEW.md)，提交交付见[本轮记录](docs/evidence/floating-extension/footer-repair-20261125/DELIVERY.md)。

> Nice 1.0.119（128）：在远端 1.0.118 系统时间样式基础修复分体悬浮标题栏返场掉色和左侧未读角标。原生背景交接后保存恢复基线，自绘卡片按当前莫奈只读色板取色；精确角标仅抑制绘制，保留原生返回和未读更新，切换／关闭比较恢复。新增 Hook／任务／预算均为 0；七组整合检查全部退出0、1250项输入无漂移，原版失败对照及实机待验边界见[整合交付](docs/evidence/floating-extension/header-reentry-20261125/DELIVERY.md)。本轮按用户最新授权拉取适配后统一提交推送，不 Gradle／本地 APK、不操作手机、不跟踪 CI。

> Nice 1.0.118（127）：新增独立「功能 → 聊天功能 → 系统时间样式」，从 pl/dev 移植微信原样／自定义／隐藏三模式和原生时间格式逻辑，保留微信时间条间隔；二三级页面使用 Nice 主题和统一下拉。三字段统一备份，精确消息绑定共享接入 FeatureContext，128弱时间控件／1 MiB登记与合并主线程刷新、比较恢复和失败重试有明确边界。源码清单3/3，最终项目、SDK/API102消息专项及SDK/Compose三组检查通过，1243项验证输入无漂移；Android/R8、ART、真实显示与长期性能待验收。见[功能说明](docs/SYSTEM_TIME_STYLE.md)和[本轮审查](docs/evidence/system-time-style/REVIEW.md)。原移植阶段按要求保留工作区，本次获授权整合远端aec157c后统一提交推送；本次整合七组检查全部通过，1250项输入无漂移，见[整合交付](docs/evidence/system-time-style/DELIVERY.md)。未Gradle／本地APK、未操作手机或跟踪CI。

> Nice 1.0.117（126）：按实机反馈修复悬浮输入框安装时错查属性字段，完整微信3180 APK确认导航颜色底层字段为`C`；补导航背景原值交接与失败恢复，保留顶部莫奈配色。悬浮标题栏分体状态在原生替换左／中／右子视图后重新识别，避免装饰与菜单继续跟随旧引用；三段式使用设置中的“分体式”，默认一体式保持。参考依据、旧版失败对照、回归与实机边界见[本轮修复](docs/evidence/floating-extension/device-repair-20261125/REVIEW.md)。不运行Gradle／本地APK、不操作手机、不跟踪CI。

> Nice 1.0.116（125）：新增「功能 → 美化功能 → 悬浮扩展」，父页分别控制“悬浮标题栏／悬浮输入框”，三级配置使用 Nice 主题和统一下拉、开关；保留原卡片布局、面板位置、默认值与数值范围，组件间距仅在分体式显示。14 项设置统一备份，两个开关和搜索／已开启目录保持独立。补齐浮窗／沉浸的背景和系统栏共享、面板恢复及失败重试；保留远端 1.0.115 莫奈首显修复和最新资源预算。完整范围、旧失败与比较恢复边界见[功能说明](docs/FLOATING_EXTENSION.md)及[本轮审查](docs/evidence/floating-extension/REVIEW.md)；本次整合验证与提交交付见[交付记录](docs/evidence/floating-extension/DELIVERY.md)。Android/R8、ART、真实页面及长期性能待验收；不运行 Gradle／本地 APK，不操作手机或追踪 CI。

> Nice 1.0.115（124）：补齐表情／加号面板请求合并到祖先后的首显遍历路径，避免在裁剪祖先处丢失已显示面板；隐藏及无关离屏节点仍排除，不新增Hook、轮询或扩大绘制预算。设备证据、旧代码失败对照及本地验证见[审查记录](docs/evidence/monet-color/panel-merged-path/REVIEW.md)。新版首帧像素、ART／R8及长期性能待实机验收；未运行Gradle／本地APK。
> Nice 1.0.110（119）：补齐已登记支付／普通页面中 RecyclerView／AdapterView 缓存行直接重挂的着色队列信号，并观察微信 8.0.78 `WcPayKeyboard.u()V`／`v()V` 成功显示后的键盘子树；保留原窗口归属与有界恢复账本。31修改／23after／57句柄／59会话槽。全量 `check_monet.py` 与 SDK/API102 结果及未覆盖的确认发送 UI、真实窗口/像素和实机边界见[支付表面审查](docs/evidence/monet-color/payment-surface-audit/REVIEW.md)。不运行Gradle／本地APK、不操作手机或跟踪CI；首聊、红包／转账、确认面板与长期性能仍待用户实机验收。

> Nice 1.0.109（118）：修复新聊天首次显示加号／表情面板仍为原色，按真实3180 `ChatFooter.setAppPanelVisible(I)V`／`ChatFooterPanel.setVisibility(I)V` 成功事件提前入队，并处理适配器直接挂接。31修改／21after／55句柄／57槽及既有4MiB恢复账本保持；旧生产首显失败对照与最终项目／SDK检查见[审查](docs/evidence/monet-color/chat-panels-109/REVIEW.md)。新版面板实机、ART/R8及长期性能待验收；未运行Gradle/APK、不操作手机或跟踪CI，按统一中文提交推送。

> Nice 1.0.108（117）：按持续搜索返回／浮窗掉色反馈，补齐缓存聊天跨窗口及 wrapped 重挂的首录资格，按实际 Paint／selector 每叶颜色核对持有与失效，原位比较归还临时色并保护原生后写／旧缓存副本。窗口移除与实际 detach 分离，旧窗口栏按确切身份恢复。没有新增 Hook／轮询或扩大预算。真实旧生产反例、本地检查及边界见[本轮审查](docs/evidence/monet-color/reliable-render-108/REVIEW.md)；新版搜索／浮窗像素、ART／R8及长期性能待实机验收。

> Nice 1.0.107（116）：按四类返场／搜索／浮窗／底栏反馈审查莫奈窗口生命周期、真实资源与配色。修复停止页误激活、可见配置恢复、退场过早还原、聊天返场首录资格及旧资源复用；按微信3180实际自绘填充区分按住说话与输入框，保留描边、阴影和透明度。范围、旧生产失败对照和本地验证见[本轮审查](docs/evidence/monet-color/transition-audit-107/REVIEW.md)。31修改／19成功观察、4MiB／2048／32及单任务槽保持；新版四项实机、ART／R8与长期性能待验收，未Gradle／本地APK、不操作手机、不跟踪CI。

> Nice 1.0.105（114）：修复可变 Android Theme 参与模板键比较导致的后台解码结果丢失，以及主线程发布时按失效键二次查找的问题；缺失模板安全回退，保持既有 Hook、预算和关闭恢复。31 修改／19 成功观察，仍为 4MiB／2048 弱视图／32 根及单任务槽。1.0.104 的实际掉色与 Theme 键失效已由设备 ART 对照复现；当前版本搜索／浮窗实机仍待验收。未运行 Gradle／本地 APK，不跟踪 CI。

> Nice 1.0.103（112）：莫奈窗口资源模板、无主题加载与 X2C 缓存对象识别补齐；修正录音弹层 SVG 尖角漏配，保留原生取消红、透明度和独立关闭恢复。31 修改／18 成功观察，沿用单任务槽与既有绘制额度。源码与允许本地检查结果见[转场及录音审查](docs/evidence/monet-color/window-transition/REVIEW.md)；旧现场未记录资源来源及录音事件，新版搜索／浮窗实机 0/2、反复按压待验收，未运行 Gradle／本地 APK、不跟踪 CI。

> Nice 1.0.97（106）修复置顶分组下方的滚动副标题。根据微信 8.0.78（3180）的 APK 定位副标题，保留固定标题、分组栏与原生列表定位。置顶分组和首页侧屏分别持有隐藏状态，最后一个持有者关闭后恢复宿主可见性。详见[修复记录](docs/evidence/pinned-groups/scroll-title/REVIEW.md)。

> Nice 1.0.96（105）：修复点击群员头衔设置页时内外两层无界纵向滚动导致的Compose测量异常，统一由现有Page负责滚动；名称／颜色草稿、保存、即时开关及宿主业务保持。新增真实Foundation测量回归与旧生产对照，轻量源码守卫进入项目检查；无新增Hook、任务或轮询。结果及实机边界见[页面修复](docs/evidence/member-title/page-open/REVIEW.md)。未Gradle/APK、不操作手机或清缓存、不追踪CI，统一中文提交推送。

> Nice 1.0.95（104）：按当前微信APK修复离屏入聊首份显示列表漏染，已附着且显示的聊天行在入场动画显现前整批准备，稳定帧零重扫；好友资料页双色／透明九宫格接入既有滤镜与前景语义，原生动作蓝及SVG按实际Paint比较恢复，保留头像、透明度和用户色。无新增Hook／轮询，31修改／11after及4MiB／2048／32保持。实际旧生产失败对照、本地验证与实机边界见[本轮审查](docs/evidence/monet-color/visible-profile/REVIEW.md)。未Gradle/APK、不操作手机、不追踪CI，统一中文提交推送。

> Nice 1.0.94（103）：修复莫奈缓存聊天同帧挂回与原生OnDraw晚写，补齐独立弹窗首次挂载和token子窗、资料页多层背景、控件tint交接、聊天画布直接写入及模块自绘配色；首页／侧屏天气、日历、音乐、置顶分组、分析与Nice各级页面接入共享语义色板。保留图片、用户自定义色及透明度，未知自绘和窗口归属不冒认覆盖。31修改／11after，4MiB／2048弱视图／32根保持；旧生产四场景失败对照、最终本地验证与待实机边界见[功能说明](docs/MONET_COLOR.md)及[完整审查](docs/evidence/monet-color/complete-ui/REVIEW.md)。未Gradle/APK、不操作手机、不追踪CI，统一中文提交推送。

> Nice 1.0.93（102）：从 pl/dev 移植独立「功能 → 群聊功能 → 群员头衔」，保留群主／管理员／群员、自定义头衔、前景／背景及渐变规则，二三级使用 Nice 主题，十四项统一备份。修复 ARGB 编辑、弱引用、原生昵称开关联动及部分写入清理，角色查询移至共享后台，启停与热配置各自归属。已先同步远端 1.0.92 两项莫奈修复；完整范围、最终本地验证及实机边界见[功能说明](docs/MEMBER_TITLE.md)与[移植审查](docs/evidence/member-title/REVIEW.md)。未 Gradle/APK、不操作手机、不追踪 CI，统一中文提交推送。

> Nice 1.0.92（101）：按每次入聊气泡先原色后着色反馈，精确补齐整轮原生预绘制完成后的同帧收尾，覆盖晚写背景与隐藏缓存聊天同帧显现；保留原生取消、弱窗口隔离及整批预算拒绝，稳定帧不扫描消息树、不轮询重试。新增一条FeatureContext成功观察，18修改／8after／29句柄，4MiB／2048／32与既有滚动优化保持。1.0.91流畅度获用户确认，首帧仍失败；旧生产对照、本地验证及边界见[首帧修复审查](docs/evidence/monet-color/first-visible/REVIEW.md)。新版首帧像素／ART／R8及长期性能待用户复测；未Gradle/APK、不操作手机、不追踪CI，统一中文提交推送。

> Nice 1.0.91（100）：按莫奈滚动掉帧与入聊延迟着色反馈，完整审查取色实现，修复冷窗口补绑和缓存行直接挂载漏染；回收改为目标子树、绘制复用固定工作区、稳定 setter 复用映射，隐藏控件滚动不再扩大扫描。补齐纯色画布后写、透明系统栏及部分写入恢复；4MiB／2048／32与18修改／7after保持。旧生产11组新回归失败对照、最终本地检查及源码／实机边界见[本轮审查](docs/evidence/monet-color/scroll-first-frame-repair/REVIEW.md)。新版实际帧耗时与首帧待用户复测；未Gradle/APK、不操作手机、不追踪CI。

> Nice 1.0.90（99）：完成全仓28功能入口与693个生产源码的分层审查，修复控制队列异常停滞、首页拒绝恢复、设置被诊断失败牵连及莫奈部分着色；减少无输出诊断、重复图片加载与群聊无用聚合，补齐消息回退和备份元数据校验。16组最终本地回归、SDK/Compose与旧版失败对照见[整体审查记录](docs/evidence/source-review-1090/REVIEW.md)。保留问题、缺失DEX/KXML检查及实机性能边界如实列出；未Gradle/APK、不操作手机、不追踪CI。

> Nice 1.0.89（98）：莫奈补齐「我」页状态底纹和透明父层，将聊天着色提前到原生列表布局完成时，扩展已核实的转账、AA、红包及通用消息卡片。实机首帧、像素和性能待复测，见[本轮逆向与验证记录](docs/evidence/monet-color/chat-presentation/REVIEW.md)。

> Nice 1.0.88（97）：修复莫奈同屏混色、逐行慢慢取色及列表复用后丢色，改为绘制前统一处理可见批次；回收行释放恢复账本，背景晚写和真实标题层补齐。旧版实机登记为不稳定，实际旧源码失败／新版通过与实机边界见[稳定性审查](docs/evidence/monet-color/stability/REVIEW.md)。

> Nice 1.0.87（96）：补齐莫奈原生开关、聊天正文／已核实气泡、纯色聊天背景和自绘图标，修复恢复账本无效占额与批量新增子树漏染；群聊分析截图收件人每行独立描边、右侧复选框，并支持普通好友。实际微信3180反编译合同、旧失败新回归及边界见[覆盖审查](docs/evidence/monet-color/coverage/REVIEW.md)。新版实际显示／ART／Android/R8及长期性能待复测。

> Nice 1.0.86（95）：修复莫奈取色开启后无变化的窗口绑定缺陷，支持应用Context根／后代的明确窗口归属，四主标签切换通过受管理成功观察刷新。1.0.85用户实机反馈为失败；新版本地验证、旧基准对照与实际覆盖边界见[修复审查](docs/evidence/monet-color/repair/REVIEW.md)，新版实机及长期性能待复测。

> Nice 1.0.85（94）：新增独立「功能 → 美化功能 → 莫奈取色」，系统／自定义基色、浅深预览、九项完整备份及受管理的原生控件配色；与四页沉浸明确交接背景及系统栏。覆盖、生命周期和验证边界见[功能说明](docs/MONET_COLOR.md)及[本轮审查](docs/evidence/monet-color/REVIEW.md)。按用户随后“提交推送”的明确授权统一交付至dev，见[提交记录](docs/evidence/monet-color/DELIVERY.md)；Android/R8、ART与真实显示／长期性能待验收。以下保留历史快照。

> Nice 1.0.84（93）：群聊分析排行取消折叠，成员条目收紧为30dp头像／13sp昵称／4dp细进度条和较小描边间距；移除整个活跃检测区域及其额外查询。分析、AI设置及截图选择窗改为显示前固定正中与尺寸，禁用宿主侧滑动画，不再onShow改尺寸；报告预览与截图右下签名统一为「博君一笑🖍」。保留周期／基本统计／AI生成和截图发送，实机开窗流畅度及显示待复测。见[本次审查](docs/evidence/analysis-compact/REVIEW.md)。以下保留历史快照。

> Nice 1.0.83（92）：群聊分析智能总结移到时间段正下方；活跃发言排行默认折叠，展开显示头像／昵称／条数、独立描边条目和相对榜首进度。当前窗口点击AI设置直接显示子弹窗，沿用双方案／连接测试／获取模型／容量采样，保存走统一配置与字段比较合并，密钥仍不备份。统计／周期／生成和截图发送逻辑保持，新布局实机及Android/R8待验收。未Gradle/APK、不操作手机、不追踪CI。见[布局核对](docs/evidence/analysis-layout/REVIEW.md)。以下保留历史快照。

> Nice 1.0.82（91）：修复 N转发冷启动账号等待，以及移除通话媒体限制与「保留自己撤回」同开时的原生事件 Hook 冲突。两条异常均在旧版对照中复现，修复版定向回归通过；实机复测待验收。见[修复记录](docs/evidence/chat-log-repair/REVIEW.md)。

> Nice 1.0.81（90）：按pl/dev原逻辑移植「聊天功能 → 快捷已读／移除拦截」。快捷已读仅底部角标拖动、不注入加号；移除拦截汇总正在输入／通话媒体／转发限制三个独立开关，四字段默认关闭、统一备份，二三级使用Nice主题。FeatureContext管理Hook／任务／回执和主线程清理，版本3180原生签名、16配置状态、8拦截状态、20转发来源与上限组合、80启停、15处失败回滚及与N转发共存定向检查通过。新两功能实机、Android/R8和长期性能待验收；群聊分析1.0.80/410a328已由用户确认实机成功。未Gradle/APK、不操作手机、不跟踪CI，pl只读。见[功能说明](docs/CHAT_UTILITIES.md)及[本轮核对](docs/evidence/chat-utilities/REVIEW.md)。以下保留历史快照。

> Nice 1.0.80（89）：新增独立「功能 → 群聊功能 → 群聊分析」，从pl/dev移植核心统计、周期、排行、近期活跃检测、AI总结与截图群聊发送。删除指定七图表，报告改浅粉／深色浅蓝弹窗，设置使用Nice主题；14项统一配置，两项API密钥明确排除备份。真实安装器与N转发菜单双向关闭和80轮启停、本地核心／完整SDK/Compose／统计SQL／流式与接口取消检查通过。实机、Android/R8及长期性能待验收；未运行Gradle/APK、不操作手机、不追踪CI，pl只读。见[功能说明](docs/CONVERSATION_ANALYSIS.md)及[交付核对](docs/evidence/conversation-analysis/REVIEW.md)。以下保留历史快照。

> Nice 1.0.76（85）：修复朋友圈整条动态保留后自定义正文缺失，按pl的sourceType0缓存显示规则同写入标记，原生Y4成功后发布已有正文至独立Improve页面，不等待动作11或详情回包，不再增加第二次CAS。评论生产算法不变；sourceType0不是服务器删除证明。完整SDK/API102＋七SNS suite及其余五组最终检查6/6退出0，1076项输入SHA256一致，三项真实旧生产类失败对照成立。首次helper规范失败及旧SDK误用记录保留，已补真实FeatureContext代际检查；新版WCDB绕过和dirty根因推断已撤回。前三项3/4，统一中文提交、联网origin/dev同哈希、干净工作区及提交树输入核对后源码4/4；本版动态实机0/1，Android/R8、ART／UI、真实好友删除和长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。详见[本轮审查](docs/evidence/sns-anti-recall/write-repair/REVIEW.md)。以下保留历史快照。

> Nice 1.0.75（84）：集中修复朋友圈动态安装时账号未就绪被归为FAILED的路径，精确原生就绪检查及b41.c转换复用WAITING／五次有界恢复；评论生产算法不变，用户已确认评论正常。旧真实安装器冷启动及存储竞态均失败，新版完整SDK/API102＋六SNS suite及其余五组检查全部退出0，1074项输入检查期间一致。另更正旧q2.I真值表误读，服务端错误且reason=0不能据此标不可访问；生产判别仍调用原生。证据、注释字节码一致性和共用注册安装器边界见[本轮审查](docs/evidence/sns-anti-recall/startup-repair/REVIEW.md)。前三项3/4，统一中文提交／远端同哈希／干净工作区和交付输入核对后源码4/4；新版动态实机0/1，真实回包／ART／UI及长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。以下保留历史快照。

> Nice 1.0.74（83）：根据用户实机失败反馈补齐朋友圈新版jk4.p读取观察和原生MVVM UPDATE，正文CAS后核对账户及数据库身份；评论移除额外缓存前缀，后续写入兼容清理旧标记。旧版两个新回归失败复现，最终五组允许检查5/5及1036项输入哈希一致，详情及边界见[本轮审查](docs/evidence/sns-anti-recall/improve-repair/REVIEW.md)。1.0.73动态实机仍按失败登记，新版实机0/2；SDK/JVM结果不代替真实服务器、ART/UI及性能。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。
> Nice 1.0.73（82）：修复朋友圈与评论缓存提示漏路径。动态按微信原生访问判断显示缓存状态和自定义文案，评论在原生替换后对当前未返回的缓存显示提示；恢复可见自动撤销中性状态，明确删除独立标记。源码、旧基准失败对照与最终允许检查见[本轮审查](docs/evidence/sns-anti-recall/hint-repair/REVIEW.md)。新版实机、Android/R8及性能待验收；未运行Gradle/APK、不追踪CI。

> Nice 1.0.72（81）：修复朋友圈普通／空首页刷新没有动态提示的触发缺口，增加有界原生单条状态核验；明确删除使用自定义文案，服务器仅确认不可访问时显示中性提示，恢复可访问可撤销中性状态，网络失败不标。动态和评论两段文案直接当前页修改、合并自动保存。旧版实际刷新回归失败，新版六组本地检查通过、1059输入一致；真实服务器回包／Android/R8／ART及实机表现待验收。见[本轮修复](docs/evidence/sns-anti-recall/refresh-repair/REVIEW.md)。未运行Gradle/APK、不追踪CI。

> Nice 1.0.71（80）：新增「功能 → 朋友圈 → 朋友圈防撤回」，动态与评论独立开启，自定义提示和旧版主页保留，二三级页面使用Nice主题，七项设置完整备份。修复sourceType0／评论快照缺项造成的误标，按微信3180明确删除动作及评论墓碑标记，后台只比较更新已缓存动态正文。九组本地检查最终通过、1057项冻结输入一致；Android/R8、真实ART与实机表现待验收，未运行Gradle/APK、不追踪CI。见[功能说明](docs/SNS_ANTI_RECALL.md)与[交付审查](docs/evidence/sns-anti-recall/REVIEW.md)。

> Nice 1.0.70（79）：修复构建前生命周期检查暴露的任务关闭竞态，阻止关闭后尚未准入的排队任务抢跑；已运行任务仍到真实退出才释放资源，同开任务与代际门禁保持。旧版同测试稳定失败，修复1000轮及项目／数据库／分组／沉浸／SDK/API102／Compose七组检查通过，新增确定性测试进入CI必跑入口。新版CI与Android/R8／实机仍待验收，未运行Gradle/APK、不追踪CI。见[修复记录](docs/evidence/task-close-build/REVIEW.md)。

> Nice 1.0.69（78）：修复数据库暂未就绪的启动处理，等待账户／数据库时先回滚并显示真实WAITING，再通过最多五次后台有限恢复安装；成功或关闭即取消，健康功能不重装。实际错误仍上报并附功能ID，首次尚有等待时不再泛报加载成功。最终十组检查10/10，真实启动链、分组冷等待恢复、完整SDK/API102与Compose通过；新版实机和长期性能待验收。见[修复记录](docs/evidence/database-startup/REVIEW.md)。未运行Gradle/APK、不操作手机、不追踪CI。

> Nice 1.0.68（77）：各分类功能条目仅显示名称；运行日志清空保持整页控件状态稳定，后台清空后更新真实快照；四页沉浸提前准备首页／聊天图片，首聊图片就绪时在原生初始化／布局成功回调内同步挂载，补齐仅聊天图配置的退出恢复。最终五组检查5/5，生产SDK/API102／完整Compose、日志20轮／冷首聊20轮与旧后台恢复／关联回归通过；真实ART／闪烁像素／首帧和长期性能待验收。见[本轮修复](docs/evidence/ui-chat-repair/REVIEW.md)。未运行Gradle/APK、不操作手机、不追踪CI。

> Nice 1.0.67（76）：聊天功能新增独立「置顶分组」，移植pl/dev分组横栏的固定／自定义分组、筛选、标准／悬浮／透明度、长按横拖、原生双列表偏移及小程序手势；二／三级页面使用Nice主题，五项配置完整备份。最终九组允许检查9/9退出0，1037项输入SHA256一致；真实安装器25轮及数据库／触摸共存回归通过。新版实机、ART、Android/R8与长期性能待验收；未运行Gradle/APK、不追踪CI。见[功能说明](docs/PINNED_GROUPS.md)和[本轮交付](docs/evidence/pinned-groups/DELIVERY.md)。

> Nice 1.0.66（75）：修复四页沉浸后台返回时沿用旧透明化标记，以及通讯录继承触摸与消息详情独占冲突；恢复／获焦重新处理本页内部背景，两个审核功能通过精确目标协作并独立关闭。最终8组SDK/API102、静态及JVM检查全部退出0，1004项输入SHA256一致。1.0.65已由用户反馈后台恢复失败，本版实机0/2；ART／像素／后台时序及长期性能待验收，未运行Gradle/APK、不追踪CI。见[本轮交付](docs/evidence/home-side/background-resume/DELIVERY.md)。

> Nice 1.0.65（74）修复四页沉浸运行时刷新、冷启动补挂、图片旧任务回写和快捷引用复读 Hook 冲突：配置换图原地刷新，四页加载和关闭清理保持独立；复读聊天进入/退出与 ChatFooter 生命周期改为成功观察，完整文字、图片、视频、语音和共享启停回归通过。最终 6 组 SDK/API102、静态及 JVM/宿主替身检查退出0，1001项冻结输入SHA256一致；未运行Gradle/APK，ART、真实微信像素及长期性能待新版实机验收。见 [本轮运行时证据](docs/evidence/home-side/immersive-runtime/DELIVERY.md)。
> Nice 1.0.64（73）交付：四页沉浸成功观察额度64→96，保留原始安装异常并隔离动态UI回调失败。最终四组本地检查通过，998个生产/验证输入SHA256一致；用户最新授权先统一提交推送后实机验证，见[本轮交付](docs/evidence/home-side/immersive-install/DELIVERY.md)。新版实机待验收，未运行Gradle/APK、不追踪CI。以下保留历史。

> Nice 1.0.63（72）修复侧屏/沉浸旧回调引起的主线程闪退与同目标Hook冲突，设置快捷适配新版微信，头像改闭合光圈。原生证据与本地验证见[修复审查](docs/evidence/home-side/repair/REVIEW.md)，新版实机待验收。

> Nice 1.0.62（71）：美化功能新增「首页侧屏」与「四页沉浸」，独立配置／资源和附件备份，Nice二／三级页面及重绘特效。原首页扩展已获用户验收；新增两项仍待实机。功能、验证及边界见[说明](docs/HOME_SIDE.md)与[审查](docs/evidence/home-side/REVIEW.md)。

> 当前 Nice 1.0.60（69）：独立「功能 → 美化功能 → 首页扩展」接入会话列表原生顶部Header，保留日历／快捷联系人／照片视频／天气／音乐与纵向排序，重绘三种日历效果并使用Nice主题；47项设置与五槽附件完整备份，独立有界任务／缓存及失败清理重试已接入。最终六组允许检查6/6退出0，961个非文档输入SHA256一致，首页与11个关联消费者120目标／80轮重开通过。①核查②移植③验证完成3/4；④以统一中文提交、实际origin/dev同哈希、干净工作区及提交输入核对闭环后计源码交付4/4。新版实机0/1，Android/R8、ART／真实媒体网络及长期性能待验收；未运行Gradle/APK、不操作手机、不追踪CI，pl只读。见[功能说明](docs/HOME_EXTENSION.md)、[审查](docs/evidence/home-extension/REVIEW.md)及[交付核对](docs/evidence/home-extension/DELIVERY.md)。以下保留历史时点。

> 当前 Nice 1.0.59（68）：微信「＋」菜单的“一键强停”电源图标改为白色，其他菜单图标不着色。用户已确认1.0.58一键强停验收成功，本版白色图标待实机确认；详见[功能说明](docs/QUICK_TERMINATE.md)和[本轮审查](docs/evidence/quick-terminate/white-icon/REVIEW.md)。以下保留历史时点。

> 当前 Nice 1.0.58（67）：独立“一键强停”已移植至功能→黑科技，保留微信首页「＋」菜单关闭后结束当前主进程的原行为；配置备份、原生菜单副本与身份隔离、受管理双Hook和主线程有界清理接入。源码与本地验证交付以[功能说明](docs/QUICK_TERMINATE.md)和[本轮审查](docs/evidence/quick-terminate/REVIEW.md)为准；真实菜单／进程与Android/R8、长期性能待验收。以下保留历史时点。

> 最新用户验收：在提出“一键强停”移植前，用户明确确认 Nice 1.0.57（66）、提交 e24bf571ddc77193c9f88695ffc7e6f4c19f08ca 的统一选择样式验收成功，本轮选择 UI 基本实机1/1。原证据中的0/1保留为当时快照；该确认未附量化性能或Android/R8结果，不补填这些项目。

> 当前 Nice 1.0.57（66）：筛子猜拳固定结果改用项目现有下拉；聊天选择与表情艾特共用透明胶囊组件，骰子1～6六色、猜拳三色、横纵16dp间距与自适应换行，只绘制按钮。已将后续选择复用要求写入项目规范。最终四组允许检查4/4退出0，908个生产／验证及说明输入在最终测试期间SHA256一致；交付前仅README版本摘要更新，生产／验证源码再次核对。固定源码①核查②改造③验证完成3/4，④以统一中文提交、实际origin/dev同哈希、干净工作区及提交输入核对闭环后计4/4。上一版1.0.56已获用户验收，本轮新UI实机0/1；真实绘制／横竖屏／大字体／触摸、Android/R8与长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。见[选择规范](docs/CHOICE_UI.md)及[本轮证据](docs/evidence/game-emoji/choice-ui/REVIEW.md)。以下保留历史时点。

> 当前 Nice 1.0.56（65）：独立移植「筛子猜拳」至功能→黑科技，保留固定／发送时选择、九种结果及12字段原规则，二／三级页面与发送窗口采用Nice主题；精确游戏／艾特发送共享与弱身份异步重发、单请求／弱页面及独立清理已接入。最终五组允许检查5/5退出0，905个生产／验证输入前后SHA256一致，相关10消费者115目标及80轮整图重开通过。固定源码①调查②移植③验证完成3/4，④以统一中文提交、实际origin/dev同哈希、干净工作区和交付前输入核对闭环后计4/4；新版实机0/1，Android/R8、ART／Binder／真实送达及长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。见[功能说明](docs/GAME_EMOJI.md)、[兼容审查](docs/evidence/game-emoji/REVIEW.md)及[统一交付](docs/evidence/game-emoji/DELIVERY.md)。以下保留历史时点。

> 当前 Nice 1.0.55（64）：收藏语音播放框缩小，移除顶部播放键与取消按钮，使用横向无竖滑块进度、后退／播放暂停／快进矢量图标，底部预览与发送居中留间距；N转发各级菜单先移除当前卡片再提交选择，复用同一窗口与连接，补齐旧页和切换在途关闭隔离。最终五组允许检查5/5退出0，886个生产／验证输入前后SHA256一致；20轮多级菜单、29处安装失败、九功能115目标及80次全图重开通过。两项实现与本地检查2/2，以统一中文提交、实际origin/dev同哈希、干净工作区和交付前输入核对计源码交付2/2；新版实机0/2，真实绘制帧／窗口合成、拖动手感、Android/R8及长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。见[本轮审查](docs/evidence/message-forward/presentation-repair/REVIEW.md)及[统一交付](docs/evidence/message-forward/presentation-repair/DELIVERY.md)。以下保留历史时点。

> 当前 Nice 1.0.54（63）：收藏语音接入试听、播放暂停／拖动／±5秒／重载与发送取消；朋友圈多图／视频先开原生发布页、双路后台准备并同页刷新，修正URL字段／本地ID、独立缓存候选、下载取消与九图文件计费。最终五组允许检查5/5退出0，885个生产／验证输入前后SHA256一致，12方法＋6字段真实合同通过；29个转发目标、九功能115目标及80次全图重开／失败回滚通过。两项实现与本地检查2/2，统一中文提交、origin/dev同哈希、干净工作区及交付前输入核对后计源码交付2/2；新版实机0/2。页面不等待媒体准备有本地证据，首屏／媒体全部显示时延尚无实测，无缓存仍需下载；Android/R8、ART/Binder／解码／真实发表和长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。见[本轮审查](docs/evidence/message-forward/voice-sns-repair/REVIEW.md)及[统一交付](docs/evidence/message-forward/voice-sns-repair/DELIVERY.md)。以下保留历史时点。

> 当前 Nice 1.0.53（62）：修复设置路径收藏新版长按菜单与精确绑定，聊天「＋ → 收藏」语音接入确认、当前收件人、原生下载等待、毫秒时长及真实抽象存储合同，补齐取消／关闭与批次生命周期。最终四组允许检查4/4退出0，883个生产／验证输入前后SHA256一致，23个原生方法／14个收藏Hook／21字段及12段方法体依据已核对；转发27目标、九功能113目标和80次整图重开／失败回滚通过。固定源码①定位②修复③验证完成3/4，④以包含本记录的统一中文提交、实际origin/dev同哈希、干净工作区和交付前输入核对闭环后计4/4。新版收藏实机0/2；历史1.0.51 N转发4/4及右划文字／图片确认不变，1.0.52视频／语音仍0/2，Android/R8、ART和长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。见[收藏修复审查](docs/evidence/message-forward/favorite-repair/REVIEW.md)及[交付核对](docs/evidence/message-forward/favorite-repair/DELIVERY.md)。以下保留历史时点。

> 当前 Nice 1.0.52（61）：右划复读视频保留原始视频记录参数，语音接入原消息新版路径与Looper请求构造；后台文件／网络、失败回滚和独立资源边界保持。最终四组允许检查4/4退出0，881个源码及验证输入前后SHA256一致，媒体精确宿主声明8/8；右划／共享绑定及N转发九功能107目标与80次重开通过。固定源码①定位②修复③验证完成3/4，④以统一中文提交、实际origin/dev同哈希、干净工作区及交付前输入核对闭环后计4/4。用户已确认1.0.51 N转发四项基本实机4/4及右划文字／图片可用；本轮视频／语音实机0/2，Android/R8、ART及长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI，pl只读。见[媒体修复审查](docs/evidence/swipe-quote/media-repair/REVIEW.md)及[交付核对](docs/evidence/swipe-quote/media-repair/DELIVERY.md)。以下保留历史时点。

> 当前 Nice 1.0.50（59）：N转发五项修复已实现并完成允许的本地验证：弹窗式圆角卡片、好友目录与标签依赖隔离、移除朋友圈媒体准备文案、发现内容长按原生交接、朋友圈分享图标。最终六组检查6/6退出0，873个非文档输入SHA256稳定，DEX合同47/47及9类原生交接核对通过；21个转发物理目标、九功能107目标与80次重开通过。五项源码交付以包含本记录的统一中文提交、origin/dev同哈希、干净工作区和提交前输入核对为闭环条件，满足后5/5；新版实机0/5，Android/R8、ART、真实数据库／窗口／图标／发送与长期性能待验收。未运行Gradle/APK、不操作手机、不追踪CI。见[本轮审查](docs/evidence/message-forward/popup-contacts/REVIEW.md)和[交付核对](docs/evidence/message-forward/popup-contacts/DELIVERY.md)。以下保留历史时点。

> 当前 Nice 1.0.49（58）：完成 pl/dev 转发功能的独立移植，四个默认关闭开关覆盖聊天消息、多选朋友圈、收藏和朋友圈，接入好友／系统分享／群发／标签及实况媒体、Nice 页面和备份迁移；精确多选字段、编辑器原子文件交接与折叠监听失败重试已落地。最终四组 SDK/API102／Compose／JVM／静态检查4/4退出0，870个非文档输入前后SHA256一致，DEX精确合同45/45，相关九功能106物理目标与80次整图重开通过。固定源码清单①调查②移植③验证完成3/4，④以包含本记录的统一中文提交、实际远端dev同哈希、干净工作区及交付前输入核对闭环后计4/4。新版四入口实机0/4，Android/R8、ART、真实Chooser／Binder／权限、编辑器／发送与至少60分钟性能待验收；未运行Gradle/APK、不操作手机、不跟踪CI，pl只读。见[功能说明](docs/MESSAGE_FORWARD.md)、[兼容审查](docs/evidence/message-forward/REVIEW.md)及[交付核对](docs/evidence/message-forward/DELIVERY.md)。以下保留历史时点。

> 当前 Nice 1.0.48（57）：功能区显示总功能／已开启数，快捷引用复读移除确认说明卡片及说明子页、保留实际右划指纹图标确认；完成基准 465 个生产源码静态筛查与候选调用链审查，落地固定正则复用、重复金额解析合并、关闭调试的构造／遍历门控和无调用私有逻辑清理。最终 15 组唯一命令均有成功结果，808 个非文档输入前后哈希一致；并行批次 14/15，原始插件服务命令保留限时串行复核成功，超时原因未确定且失败记录保留。固定三项源码清单①②完成2/3，③以包含本记录的统一中文提交、实际远端dev同哈希、干净工作区及交付前输入核对闭环后计3/3。本轮新版实机0/3，Android/R8、ART/JNI、真实支付／发送及长期性能待验收；未运行Gradle/APK、不操作手机、不跟踪CI。见[审查记录](docs/evidence/source-review-1048/REVIEW.md)及[交付核对](docs/evidence/source-review-1048/DELIVERY.md)。以下保留历史时点。

> 当前自动类扩展同页设置：Nice 1.0.46（55）进入分组即显示自动缓存、自动查看原图、自动勾选原图、自动勾选合并四个独立开关，下方直接显示缓存类型下拉和适用聊天；移除四个中间页面，搜索/已开启旧入口统一显示同页，名单保存/取消/返回直达分组。三组本地检查 3/3，781 个非文档输入前后一致。源码①核查、②修改、③验证完成 3/4，④以包含本记录的统一中文提交、实际远端 dev 同哈希及干净工作区闭环后计 4/4；本版同页体验实机 0/1。用户已确认 1.0.45 实机可用（上一轮 3/3），同时纠正页面层级；该确认不转记为本版验收。未运行 Gradle/APK、不操作手机、不跟踪 CI，量化性能与 Android/R8 待验收。见[本轮交付](docs/evidence/media-features/inline-controls/REVIEW.md)及[验收范围](docs/evidence/media-features/USER_ACCEPTANCE.md)。以下为历史时点。

> 当前自动类扩展：Nice 1.0.45（54）将四项聊天媒体功能归入「聊天功能 → 自动类扩展」，缓存类型复用现有下拉选择，适用聊天名单改为独立全高页面，修正滚动容器导致的列表高度问题；同步分组搜索、返回层级及旧配置兼容。六组本地检查 6/6，781 个非文档输入前后一致。源码①调查、②实现、③验证完成 3/4；④以包含本记录的统一中文提交、远端 dev 同哈希及干净工作区闭环后计源码 4/4。本轮三项界面/修复实机 0/3；上一版 1.0.44 四项基本业务已由用户确认 4/4，名单显示问题和新版界面单独复测，量化性能与 Android/R8 仍待验收。未运行 Gradle/APK、不操作手机、不跟踪 CI，pl 只读。见[本轮交付](docs/evidence/media-features/ui-reorganization/REVIEW.md)及[上一版验收](docs/evidence/media-features/USER_ACCEPTANCE.md)。以下保留历史时点。

> 当前聊天媒体：Nice 1.0.44（53）接入独立的自动缓存、自动勾选原图、自动勾选合并、自动查看原图，四开关默认关闭，六项设置统一备份并适配 Nice 主题。release-final 六组 SDK/静态及 JVM 检查 6/6，运行期间 777 个非文档输入前后 SHA256 一致；提交前仅修整夹具末尾空行，生产源码保持一致，当前输入媒体复核和差异登记另存交付证据。固定清单①调查、②实现与资源、③本地验证已完成 3/4；④以包含本记录的统一中文提交、origin/dev 同哈希和干净工作区闭环后计源码交付 4/4。四项实机验收 0/4，Android/R8、ART/真实下载及至少 60 分钟同条件性能待验收。未运行 Gradle/APK，不操作手机，推送后不跟踪 CI，pl 只读。见[功能说明](docs/MEDIA_FEATURES.md)、[兼容审查](docs/evidence/media-features/REVIEW.md)和[交付核对](docs/evidence/media-features/DELIVERY.md)。以下保留历史时点。

> 当前开发版本 **1.0.43（52）**：新增独立「功能 → 聊天功能 → 消息详情」，保留 pl/dev 的时间／类型模板、头像与消息布局、详情编辑复制搜索替换、原会话发送及合并转发类型；14项设置统一备份，适配Nice主题，删除插件页指定两段说明。最终五组本地检查5/5，734个非文档输入前后哈希一致。源码交付以统一中文提交、远端dev同哈希、干净工作区及交付前核对为凭据；新版实机0/1，Android/R8、ART/Binder与长期性能待验收。未运行Gradle/APK，推送后不跟踪CI，pl只读。见[功能说明](docs/MESSAGE_DETAILS.md)及[交付核对](docs/evidence/message-details/DELIVERY.md)。以下为历史。

> 当前开发版本 **1.0.42（51）**：修复资料页原生头部挂载、联系人／群身份、添加时间回退与默认文字颜色。三组本地检查通过，源码交付以本轮统一提交、远端dev同哈希及干净工作区为凭据。用户上一版仅微信ID实机成功，其余四项失败；本版四项复测0/4，Android/R8与长期性能待验收。见[资料页说明](docs/PROFILE_EXTENSION.md)及[修复交付](docs/evidence/profile-extension/repair/DELIVERY.md)。以下旧版本与提交限制均为历史时点。

> 提交阶段补记：用户最新要求将全部本地修改提交推送；以下“仅本地保存”、旧HEAD及Git状态保留为提交前历史快照，当前交付范围见[提交交付记录](docs/evidence/plugin-management/DELIVERY.md)。JNI优化尚未实施，新版实机、Android/R8和长期性能仍待验收。

# Nice

面向微信功能模块的独立 Android 项目。应用名 **Nice**，包名 **com.nice.mm**。
Material 3 设置界面支持系统浅色、深色和 Android 12+ 动态取色。
应用图标采用固定橙色背景与黑色 Nice 字样，提供自适应、传统及单色图标。

当前开发版本 **1.0.40（49）**：插件开关自动运行与重启恢复，页面事件驱动更新，新增持久显示排序、确认停用清理后删除真实目录、完整插件ZIP微信好友分享；首末排序按钮按位置隐藏。源码及本地验证见[管理说明](docs/PLUGIN_MANAGEMENT.md)和[交付证据](docs/evidence/plugin-management/REVIEW.md)。本轮不暂存、不提交、不推送，新版实机与Android/R8、长期性能待验收。

历史插件平台版本 **1.0.39（48）**：保留isolated基础插件，新增可信host/API 2的同步Hook、反射、数据、文件、网络、界面/菜单、发送和动态加载接口，以及群聊统计与AI分析案例。源码由 `c33e288` 交付5/5，源码阶段本地七组检查7/7。2026-11-12用户依次确认群聊分析、宿主Hook与Dex成功，JNI测试后反馈“出现42了，算全部成功。完成后不提交推送。”群聊业务、宿主Hook、Dex、JNI四组基本手动验收已通过，当前4/4。本轮仅本地登记，不暂存、不提交、不推送，修改保留在工作区；完整冲突/混合故障/并发/异常矩阵、Android/R8及长期性能仍待独立验收。见[交付索引](docs/PLUGIN_PLATFORM_DELIVERY.md)与[用户确认范围](docs/evidence/plugin-platform/device/USER_ACCEPTANCE.md)。

历史脚本接入版本 **1.0.34（43）**：Nice 1.0.34（43）接入基础脚本插件：默认关闭的统一配置与备份、Nice Material 3 插件页、受管理的消息/页面恢复订阅、BeanShell、独立 Broker 和4个 isolated service 槽位。旧 pl 任意 Hook、宿主对象、文件/网络与动态代码加载 API 不开放；旧插件需按新API改写。本轮五项源码清单前四项4/5；第⑤项以包含本记录的统一中文提交、远端dev同哈希、工作区干净及diff检查通过为完成凭据，满足后源码交付5/5。最终七组本地检查及574个输入稳定性以本轮证据为准；本轮新版实机0/1，Android/R8、真实Binder/UID/隔离进程退出、微信消息及长期性能仍待验收。未运行Gradle、不构建APK，推送后不跟踪CI。见[插件说明](docs/SCRIPT_PLUGINS.md)及[最终证据](docs/evidence/script-plugins/REVIEW.md)。

历史接入基础 **1.0.33（42）**：原生 libxposed API 102 功能接入基础：统一资源声明与所有者分区、observe/after 物理 Hook 共享及跨入口冲突检查、失败清理计费/重试、配置容量扩展和五功能运行状态反馈。最终五组本地检查退出0，385个非文档输入检查前后哈希一致；覆盖128功能框架登记、1024项配置往返、现有五功能77个物理目标及80次组合重开。源码前三项3/4，第④项以本记录所在中文提交、远端dev同哈希、工作区干净及差异检查通过为凭据，具备后源码交付4/4。本轮实机0/1，Android/R8、原生Hook及长期性能待验收。插件系统暂停；未运行Gradle、不构建APK，推送后不跟踪CI。见[功能接入文档](docs/FEATURE_ONBOARDING.md)及[交付证据](docs/evidence/feature-foundation/REVIEW.md)。

历史接入版本 **1.0.30（39）**：在「功能 → 红包转账」新增独立「自定义余额」，保留三类账户、固定／增加／减少模式及嵌套防重复计算，适配 Nice 主题、统一配置备份、搜索／已开启功能与 API102 资源归属。最终五组本地检查退出0，379个非文档／非证据输入稳定且交付前哈希复核一致。源码前三项3/4，第④项以包含本文的统一中文提交、远端 `dev` 同哈希及工作区干净为完成凭据，满足后计4/4；新版实机0/1，Android/R8、真实Hook及长期性能待验收。未运行Gradle或本地APK构建，推送后不跟踪CI。见[功能说明](docs/CUSTOM_BALANCE.md)及[交付复核](docs/evidence/custom-balance/REVIEW.md)。下列旧版本状态保留为历史记录。

## 当前范围

历史第1至5项均已由用户确认实机验收通过，清单进度 **5/5（按项100%）**。第4、5项依据2026-11-11本次用户明确确认登记；确认来源与证据边界见[历史验收确认](docs/HISTORICAL_ACCEPTANCE.md)。
历史第四项为 UI 与入口整备：隐藏桌面入口，移除 LSP 模块设置入口，微信设置中加入 `nice vip`。
设置界面由 Nice 独立进程承载，底部为首页、功能、插件、设置。首页展示最近真实注入回报的框架及宿主信息，功能页已接入“黑科技 → 艾特扩展”，插件页已接入默认关闭的isolated及host/API 2插件；管理页以[1.0.40说明](docs/PLUGIN_MANAGEMENT.md)为准；平台接口及旧版验收见[平台交付索引](docs/PLUGIN_PLATFORM_DELIVERY.md)。
已移除亮屏示范功能、模块总开关及安全模式；旧配置经校验后迁移并丢弃退役字段。日志仅保存加载状态和错误原因，有容量上限，不进入备份。
微信入口当前仅适配 8.0.78（3180）；第四项源码、构建和实机历史见[第四项记录](docs/STAGE4.md)。第五项已按用户确认通过；本次未附原始性能数据，不据此给出量化内存或流畅度收益。
以下接入及版本段落保留各次交付时点的状态，其中3/5与待验收表述属于历史记录。历史五项最新结论以[历史验收确认](docs/HISTORICAL_ACCEPTANCE.md)为准；各新增功能的独立专项与构建结果仍按各自证据记录。

后续问题核查（2026-11-11）：微信 `(1,104)` 的最终归因仍待同请求复现与对照，检查清单3/4。Nice最近的“加载或功能异常”记录已映射至宿主数据库不可用分支，并确认恢复后旧状态可能滞留的上报盲区；生产逻辑尚未修改。本次交付历史验收文档及[网络／状态核查报告](docs/evidence/network-diagnosis/REVIEW.md)，不构成故障修复版本。

艾特扩展接入版本 **1.0.1（10）**：艾特全体、隐藏艾特、表情艾特、艾特高亮、艾特提醒和头像提醒均已接入统一配置与备份，默认关闭，仅适配微信 8.0.78（3180）主进程。本地项目检查及 Android SDK/API 102 定向检查通过；Compose/CI 和微信实机行为待验证，详见 [移植记录与验收边界](docs/MENTION_EXTENSION.md)。

参见 [第二项历史记录](docs/STAGE2.md)、[第三项历史验收](docs/STAGE3.md)。
## 验证

本地执行 `python3 scripts/check_project.py`，检查基础架构边界并编译执行纯 Java 行为测试。
GitHub Actions 执行相同检查、Android Lint、Debug 及 R8 Release 构建。
Debug APK 使用 CI 调试签名，仅供测试；Release 未签名，正式发布需单独配置签名。

参见 [开发规范](AGENTS.md)、[架构](docs/ARCHITECTURE.md)、[进度](docs/ROADMAP.md)。
尚未指定公开许可证。

当前开发版本 **1.0.5（14）**：黑科技新增独立“无视撤回”，保留他人撤回消息，提供本地提示和自定义提示文字，使用Nice主题，支持统一备份。适配微信8.0.78（3180）主进程，默认关闭；本地检查通过，云端构建和新增功能实机待验收，见 [接入与边界](docs/ANTI_RECALL.md)。1.0.4页面问题用户已确认通过；艾特提醒仍无效并暂停修复。

公共基础版本 **1.0.9（18）**：新增代际反射、按需能力租约、有界DexKit定位及共享只读目录域，现有功能已接入复用。本地检查通过；补丁DEX及其他宿主域仍待继续，构建/微信性能实机未验收，见 [公共基础及剩余清单](docs/HOST_FOUNDATION.md)。

当前修订 **1.0.15（24）**：1.0.14 的重复提示和撤回标记已被用户实机否决。本轮对照 pl 完整行为链核查并补齐宿主 reserved/dirty bit 写入、自己撤回固定文案、内容视图选择及首次布局重选。本地静态、SDK/API102 与视图替身行为回归通过；用户已确认新版两项实机验收通过2/2，历史3/5不变，详见 [本轮适配与证据边界](docs/RECALL_PL_ADAPTATION.md)。提交推送后不追踪CI。

当前资源审查版本 **1.0.16（25）**：完成两个注册功能及子功能资源所有权链核查，精简头像跨配置恢复元数据、减少重复来源解析、隐藏艾特补写改用消息头。规定本地检查通过；新版行为与长期性能待实机验收，详见 [生命周期审查及边界](docs/LIFECYCLE_REVIEW.md)。

当前修订 **1.0.17（26）**：核实pl设置页嵌入微信进程；Nice独立设置页新增宿主Binder死亡关联、失效恢复拒绝及独立任务清理，表情选择页同步覆盖。本地专项/SDK检查通过，Android任务栈与返回崩溃实机待验收，见 [修订记录](docs/HOST_SESSION_REPAIR.md)。

1.0.18（27）：修复1.0.17新增按键分发覆写触发的AndroidX RestrictedApi Lint阻断。仅对MainActivity、EmojiChoiceActivity的dispatchKeyEvent添加局部SuppressLint及委托说明，保留宿主存活检查与父类分发，不禁用全局Lint或添加baseline。附件日志报告6 errors/29 warnings，仅展开首条RestrictedApi，不能断言其余错误均同源。实际Core 1.16.0字节码确认底层ComponentActivity的LIBRARY_GROUP_PREFIX限制。本地项目、SDK/API102、HostSession编译均退出0；完整Lint/Android构建和实机待验收，未运行Gradle。证据：docs/evidence/key-dispatch-lint。

1.0.19（28）：修复历史撤回标记冷启动恢复缺口。原实现只在功能安装时加载一次账号记录，失败后只有新撤回路径再次加载。新增归属FeatureContext的共享页面恢复观察，恢复时提交后台账号加载并刷新已绑定行；AtomicBoolean合并在途请求，数据库与存储操作在工作线程执行并与撤回写入串行，主线程不获取该I/O锁，不增加轮询。相同账号由RecallRecords直接复用内存，账号切换清理后加载对应文件。生产RecallNotices/RecallRecords回归覆盖启动账号为空、恢复账号后不新增撤回和提示即恢复历史记录、账号切换和切回。项目检查及SDK36/API102检查退出0。未运行Gradle、未构建APK，实际微信首次进入聊天的淡化与标记仍待验收；历史总进度3/5不变。证据见docs/evidence/recall-recovery。

1.0.20（29）：接入自动抢红包、规则与群绑定、多步骤媒体回复、配置附件备份及正式安装器。默认关闭，限定微信3180主进程；完整生产源码SDK/API102与本地分层回归通过。Android/R8及实机行为、60分钟性能/内存待验收，详见docs/evidence/auto-redpacket/STEP3_DELIVERY.md。

1.0.27（36）：新增独立自动收款页面、规则／账户选择、收款与条件退回、回复通知、统一配置及附件备份；接入有界代际资源与专用消息Hook共享。本轮14组最终本地检查全部通过，结果绑定355个非文档输入及前后稳定性核对；源码复核及统一提交推送已于 `f73683e` 完成，本轮源码交付4/4。本次新增功能的Android/R8、实机行为和长期性能／内存专项按当次证据单独记录；历史五项实机清单最新已由用户确认5/5。最终证据见[源码交付](docs/evidence/auto-transfer/DELIVERY.md)。详见[自动收款记录](docs/AUTO_TRANSFER.md)。本地未运行Gradle或构建APK；提交推送后不跟踪CI。
