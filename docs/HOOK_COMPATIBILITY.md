> **2026-11-29 可见性共享修复**：仅为 `monet_color` 的 `View.setVisibility(int):void` 成功观察接入 `home_surface_sharing`，不扩通用 modify／exclusiveModification 或会话绑定资格。保留侧屏→沉浸→莫奈成功观察包装顺序、宿主至多一次／异常及独立关闭计费，3 个物理目标分区和全部预算不变。真实管理器旧失败／新 240 轮顺序回归、原绑定消费者、完整当前 SDK 与关联检查通过；ART／真实渲染和性能仍待验收，详见[审查与验证](evidence/home-side/visibility-sharing-20261129/REVIEW.md)。用户已授权统一提交推送并自行实机验收，实际 Git 结果以交付核验为准。

> 圆形头像1.0.130整合：新增精确五目标 `avatar_shape_sharing`，只准入 round_avatar/custom_friend_avatar；头像入口先设弧度、通知先自定义副本后最终形状，保持宿主至多一次/异常与独立关闭。SharedChatBindings默认消费者排序不变；生产管理器和两头像安装器80轮、消息/游戏/SNS/首页/分组/浮窗/底栏关联检查及失败保留计费边界见[本轮审查](evidence/round-avatar/REVIEW.md)。只读来源配置优先关系改用受管理形状租约，未扩通用白名单。整合7b1a9a5后10组本地检查均0，见[整合审查](evidence/round-avatar/remote-integration-20261127/REVIEW.md)。未Gradle/APK，ART/真实通知/长期性能待验收；用户最新授权统一提交推送。

> 1.0.118 系统时间样式：仅新增 chat_time_style 对已审查 xl5.g.h 消息绑定目标的成功订阅资格，复用原物理 Hook；消息详情外层和防撤回成功回调、独立关闭及失败恢复保持。未扩其他目标白名单或全局额度。整合远端 aec157c 的悬浮输入框／分体标题栏修复，五个远端 floating/monet 生产文件保持一致。当前工作树 SDK、消息与悬浮关联验证及实机边界见[整合交付](evidence/system-time-style/DELIVERY.md)。

> 1.0.117 悬浮实机反馈修复：既有Hook签名、阶段与预算保持；标题栏分体缓存补左／中／右子视图归属失效检查。输入框定位完整3180 APK中的`C:int`，反射捕获前取得独立有界导航背景claim，仅暂停莫奈NAVIGATION_BACKGROUND，不接管顶部状态栏或Window颜色；恢复失败保留claim，失败交接本代不重新捕获，关闭清债后新代重试。真实莫奈消费者及输入框／账本／共享管理器、旧失败与验证范围见[本轮修复](evidence/floating-extension/device-repair-20261125/REVIEW.md)，ART／像素／触摸与长期性能待实机复测。

> 1.0.116 悬浮扩展：标题栏／输入框是独立默认关闭功能。专用共享仅准入 `ChatFooter.onAttachedToWindow():void`、`ChattingUILayout.fitSystemWindows(Rect):boolean` 与实际继承声明 `KeyboardLinearLayout.onLayout(boolean,int,int,int,int):void`；按标题栏→输入框包装并保留沉浸／快捷引用成功观察，宿主至多执行一次，失败及关闭后迟到回调语义不变。背景／系统栏／列表间距经专用所有权交接，补齐 setter 写前／写后失败、实际沉浸 underlay 状态保留和批量恢复隔离；保留远端最新莫奈首显修复与预算。精确目标、全部直接消费者、双顺序启停及失败对照见[本地审查](evidence/floating-extension/REVIEW.md)和[整合交付](evidence/floating-extension/DELIVERY.md)，ART／像素／触摸与长期性能仍待验收。

> 1.0.115聊天面板合并路径：仅改变MonetServices批遍历，不新增／替换Hook，不变更成功观察阶段、共享目标、预算或公共适配器。沿用已登记面板弱引用及同窗待处理根；背景／系统栏交接与原生后写比较恢复保持，关联SDK检查覆盖真实共享管理器和沉浸消费者。命令结果及实机边界见[审查记录](evidence/monet-color/panel-merged-path/REVIEW.md)。
# 1.0.112 莫奈首次显示：对精确识别的微信加号／表情／支付键盘子树，在入场裁剪期间仅为attached+shown节点预先应用颜色；另由FeatureContext管理View.setVisibility(I)V成功观察，仅在待处理支付键盘时捕获其后代VISIBLE写入并重入原窗口队列。普通离屏／隐藏节点仍遵循原筛选；弱引用有界并在关闭清理。31修改／26after／60句柄／62资源槽，4MiB及绘制额度不扩。用户对1.0.111的失败反馈、旧日志证据范围和本轮本地验证边界见[审查记录](evidence/monet-color/delayed-surface-trace/REVIEW.md)；新版实机仍待验收，不运行Gradle/APK。

> 1.0.109聊天面板首次显示：莫奈 `ChatFooter.setAppPanelVisible(I)V` 与 `ChatFooterPanel.setVisibility(I)V` 两条精确成功观察经FeatureContext管理；仅已登记聊天窗口中的已附着面板在原生成功后入队，宿主参数／结果／异常及至多一次执行保持。复用已有 `ViewGroup.attachViewToParent(View,int,LayoutParams):void` 修改包装补识别面板适配器子项，无新增平台Hook/共享白名单。预算31修改／21after／55句柄／57会话槽、恢复账本与单任务槽边界、旧版真实失败对照和实机性能待验见[本轮审查](evidence/monet-color/chat-panels-109/REVIEW.md)。

> 1.0.108 莫奈可靠着色：不新增 Hook／白名单／预算。既有挂载观察识别缓存重挂真实列表，现有失效链核对 Paint/tint/filter/selector每叶并比较恢复，旧缓存副本与用户后写隔离；移除成功与实际detach由受同一服务管理的弱监听衔接，旧系统栏按确切窗口身份恢复。31修改／19after、4MiB／2048／32及单任务槽保持；真实旧生产失败、管理器／沉浸直接消费者和SDK/JVM／实机边界见[本轮审查](evidence/monet-color/reliable-render-108/REVIEW.md)。新版搜索／浮窗与长期性能待验收。

> 1.0.107 莫奈转场审查：不新增Hook／白名单／预算。已有精确Activity成功配置观察恢复自身当前可见Decor，一般背景事件不得复活别的已停止页；附着退场保留已写颜色至原生移除。已验证背景／卡片身份共用原弱资源索引，`p4/v1`底栏只管理真实填充，保护stroke／shadow／alpha。31修改／19after、4MiB／2048／32及单任务槽保持；主进程3180、管理器／沉浸直接消费者、真实旧生产失败与SDK/JVM边界见[本轮审查](evidence/monet-color/transition-audit-107/REVIEW.md)。新版四类实机与长期性能待验收。

> 1.0.104 气泡来源：新增 `MMNeat7extView(Context,AttributeSet)` 单一成功观察；原 `View.setBackgroundResource(int)` 观察扩展精确文字气泡分支，X2C 观察改登记九宫格来源。通过 FeatureContext，参数／结果／宿主异常不变，共享背景交接沿用；31 修改／19 after／53 通用句柄／55 会话槽，4MiB 总缓存保持。真实构造、XML、程序化链及同目标／间接依赖边界见[本轮审查](evidence/monet-color/bubble-source/REVIEW.md)。新版实机 0/2。

> 1.0.97 的置顶分组和首页侧屏共享副标题可见性记录。首页侧屏沿用 `View.setVisibility(int):void`，仅处理主线程上已验证并取得隐藏记录的副标题。宿主调用执行一次，最后一个持有者负责比较恢复。Hook 目标、共享名单和资源额度保持现有声明。原生链路与验证边界见[修复记录](evidence/pinned-groups/scroll-title/REVIEW.md)。

> 本轮莫奈状态区／置顶分组：按微信8.0.78/3180 DexSQL 实际合同新增 `DrawStatusBarFrameLayout.T(IZZ):void` 的单一成功观察，字段 `i/n/h/v` 仅用于已登记主窗口的背景模式判断；边到边 `EdgeToEdgeWrapperLayout` 只在直接继承合同成立时接入。新增 native 状态背景资源后，莫奈预算为49修改／12成功观察；状态栏、沉浸交接、后写比较恢复保持宿主一次执行。置顶分组绑定 `TaskBarContainer.y` → `TaskBarBottomView`、ID `0x7f0a0478` 及 `setDrawColor(I):void`，由置顶分组独占该精确绘制 setter，两个列表 owner 共享底色状态，最后一个关闭后恢复。详细 DexSQL、回归与实机边界见[本轮审查](evidence/monet-color/status-groupbar/REVIEW.md)。

> 1.0.95莫奈离屏首录／资料页：不新增或替换Hook、不改共享入口和预算。现有整批遍历只对已验证attached/shown聊天子树提前准备；资料页精确dpx结构接入既有hg/hf背景，动作蓝与th5.d/th5.b Paint仅在实际可证语义下比较恢复。背景after／沉浸交接、实际原生SVG和双向生命周期、本地关联验证与实机性能边界见[本轮审查](evidence/monet-color/visible-profile/REVIEW.md)。31修改／11after、4MiB／2048／32保持。

> 1.0.94莫奈完整UI修复：新增13个精确修改与3个ImageView成功观察，31修改／11after／45句柄；WindowManager独立根与父窗token、attachViewToParent、dispatchOnDraw、颜色叶失效和tint交接均有受管理所有权。模块快照经各自生命周期刷新，RuntimeServices独占及共享白名单保持，4MiB／2048／32不扩大。目标、旧生产失败、本地关联验证和ART／像素／性能边界见[完整审查](evidence/monet-color/complete-ui/REVIEW.md)。

> 1.0.88莫奈稳定性：移除setBackground／setBackgroundResource两个修改包装，改与沉浸共享View.setBackgroundDrawable(Drawable)／setBackgroundColor(int)成功观察；新增onViewRemoved(View)受管理回收；MMActivity.setActionbarColor观察替换成实际ha.p0(int)。18修改／5after，不改共享白名单／RuntimeServices，host执行一次、原异常、两序80轮及失败卸载计费均有回归；标题层在沉浸捕获前交接。见[稳定性审查](evidence/monet-color/stability/REVIEW.md)。

> 1.0.87莫奈覆盖：新增MMSwitchBtn.setOffColor／setEnabled、WeImageView.setIconColor、NeatTextView.setTextColor、TabIconView.a(IIIZ)五个独占修改；新增v2.A0与MMActivity.setActionbarColor成功观察，原setTo保持。未HookCanvas／全局资源／点击或改变修改白名单；沉浸聊天图像内容单独交接。实际3180声明、预算19修改／3after、生命周期及共存证据见[覆盖审查](evidence/monet-color/coverage/REVIEW.md)。

> 1.0.86莫奈窗口绑定修复：沿生命周期持有弱Activity／decor归属，拒绝已移除、外窗、销毁及排除祖先。新增精确LauncherUIBottomTabView.setTo(int):void成功观察，与沉浸已有source06共享，14修改不变、after额度0→1，不扩修改共享白名单。原生声明来源、调用顺序、生产管理器与新版回归和实机边界见[修复审查](evidence/monet-color/repair/REVIEW.md)。

> 1.0.85莫奈取色：14个平台原生修改目标，限定本代已绑定控件；未扩大共享白名单。背景包装setter与沉浸存在嵌套调用，采用per-view显式交接：捕获原值前撤销临时配色、持有期间透传、恢复后重新排队。两个启停顺序、24轮启停、原值比较恢复及失败隔离在生产莫奈／交接协议和明确平台替身上检查；整套微信同开像素与ART待实机。完整目标、预算与关联沉浸回归见[审查](evidence/monet-color/REVIEW.md)。用户随后授权提交推送，见[提交记录](evidence/monet-color/DELIVERY.md)。

> 1.0.81聊天工具：快捷已读使用LauncherUI继承的MMFragmentActivity触摸目标，排除加号菜单；移除拦截三开关按选中路径安装，输入1／通话11／转发3目标。未扩展既有共享白名单，所有资源FeatureContext归属，配置／输入异常及回滚范围见[本轮审查](evidence/chat-utilities/REVIEW.md)。新版实机待验收；群聊分析上版用户确认成功单独登记。

> 1.0.76朋友圈正文同步提示：支持类型sourceType0的保留写入同步标记，独占removeSourceFlag Hook替换为精确实例f2.Y4(long,SnsInfo):boolean成功作用域，继承im.ua.convertTo返回独立副本。只在原生写入成功后发布已有正文，刷新合并／异常恢复／关闭隔离保持；三后端共享白名单、顺序及预算不变。真实新版WCDB仍进入compat.updateWithOnConflict，Y4-only仅为边界替身。三候选同时存在的夹具动态含旧主页22／仅评论4／同开26目标，实际设备按加载后端计数。完整签名、资源、关联回归及实机边界见[本轮审查](evidence/sns-anti-recall/write-repair/REVIEW.md)。

> 1.0.75朋友圈动态安装等待修复：只在动态开启安装时调用精确gp0.j1.a():boolean，并仅将b41.c转换为模块未就绪；评论算法、Hook、共享白名单及预算不变。复用既有回滚与五次有界恢复；仅评论不依赖新就绪入口，同开等待仍按现有共用注册整体回滚。六组最终检查退出0，冷启动／竞态旧失败与20轮新恢复、共享两序／清理边界及旧q2.I误读更正见[本轮审查](evidence/sns-anti-recall/startup-repair/REVIEW.md)。真实服务器／ART／UI／性能待验收。

> 1.0.73朋友圈提示修复：新增精确静态w5.o(SnsInfo,SnsObject,String,int):long修改作用域，仅同一行setAttrBuf借用、finally恢复嵌套／异常；无参数结果变更、宿主一次。q2.I仅调用不Hook；三后端共享合同不变，独占目标9→10／句柄28→29。旧基准两漏路径失败，最终原生访问矩阵／20启停／失败回滚／直接消费者证据和真实服务器、ART、长期性能待验收边界见[本轮审查](evidence/sns-anti-recall/hint-repair/REVIEW.md)。

> 1.0.72朋友圈刷新漏提示：新增w5.h同步作用域／removeSourceFlag候选、SnsInfo.getTimeLine与l3首页成功观察、模块自有q2响应核验共五物理目标，公共查询／写共享合同不变。请求2并发／32ID每分钟／15秒超时，按本场景取消，DeferredCleanup未完成仍计费；正文CAS和账户／旧代隔离保持。六组最终检查、1059输入一致，20轮在途启停、既有全部直接共享消费者和资料原生队列回归通过；旧74f40be同刷新断言行为失败。完整签名／预算／实机边界见[审查](evidence/sns-anti-recall/refresh-repair/REVIEW.md)，真实服务器回包／ART／性能待验收。

> 1.0.71朋友圈防撤回：官方3180动态动作11／评论动作9、成功操作4与墓碑作为标记依据，缓存可见性独立保护；新增十签名查询专用共享仅pinned/sns，三后端写仅准入sns的update，顺序聊天防撤回→sns→红包→分组成功观察。宿主一次／异常／独立关闭、20轮共享启停／额度／卸载失败重试及全部直接消费者通过；九组最终检查与1057输入一致，原APK同指纹重核。完整目标／预算／间接依赖见[审查](evidence/sns-anti-recall/REVIEW.md)；Android/R8、ART与实机性能待验收。

> 1.0.70公共任务关闭修复不变更Hook、白名单或预算；在TaskOwner执行准入处检查closed，锁外取消尚未准入Future，运行中任务保留至finally退出。旧版固定交接复现失败、新版1000轮和出队／自关闭／不合作任务／跨代／独立所有者通过；项目与实际分组／沉浸共享任务消费者、数据库启动及完整SDK/API102／Compose共七组检查通过。见[审查](evidence/task-close-build/REVIEW.md)；用户上传CI仅证明旧版构建前检查失败，新版CI、Android/R8、ART与长期性能待验收。

> 1.0.69数据库启动恢复不新增Hook／白名单／功能预算，调整安装未就绪分类、回滚与有限生命周期恢复：精确空依赖才WAITING，清理失败仍FAILED并保留额度；同开健康代与共享目录租约保持，真实错误附功能ID。20轮真实目录／框架启动、分组三类各20轮等待恢复、旧共享消费者和完整SDK/API102／Compose及共十组回归通过。见[审查](evidence/database-startup/REVIEW.md)；原日志功能归属未唯一确认，原DEX未重新核验，Android/R8、ART、实机时序与长期性能待验收。

> 1.0.68沉浸首次聊天时序修复不新增Hook／预算／白名单，复用既有a1／c1／v2.y0和ChatFooter／ChattingUILayout成功观察；预热两入口图、纯内存命中、先挂移动容器后透明原生图，未就绪走原有异步回退。20个冷所有者／worker占用首聊、冷读换图／关闭／退出迟到隔离、既有80轮关联启停及40轮四页后台恢复通过。最终五组检查与1042输入证据见[审查](evidence/ui-chat-repair/REVIEW.md)；原DEX未重核，真实ART／首帧像素／长期性能待验收。

> 1.0.67置顶分组新增首页作用域查询／增量筛选与原生双列表协调；数据库仅精确三后端三写签名允许横栏只读成功观察，防撤回→红包→横栏；触摸仅平台＋两会话列表声明，详情外／横栏中／沉浸内，其他所有者／入口继续拒绝。最终九组检查及1037输入稳定，九写目标720轮、平台80轮／双列表80轮、实际安装器25轮与旧直接消费者通过；原始DEX本轮未重新读取，ART／真实双列表与长期性能待验收。见[本轮审查](evidence/pinned-groups/REVIEW.md)。

> 1.0.66修复四页沉浸与消息详情的精确平台触摸冲突：仅两个审核所有者、仅ViewGroup.dispatchTouchEvent(MotionEvent):boolean，由单物理分区／各自订阅管理，固定详情外层、沉浸内层，原事件／结果和宿主异常保持；其他管理入口仍拒绝。关联六功能动态安装80轮、40轮四页恢复、全部SharedChatBindings直接适配消费者、额度拒绝／并发／安装与卸载失败重试通过。最终8组允许检查退出0、1004输入一致；真实ART／像素／后台时间与长期性能待验收。见[完整审查](evidence/home-side/background-resume/REVIEW.md)。

> 1.0.60首页扩展先核查3180实际ListView继承／会话adapter、统一配置与权限／资源／失败链，再接入独立ID和Nice页面。三个成功观察与最多两个动态独占修改、专用有界I/O／搜索／writer、媒体租约缓存及关联12消费者120目标／80轮重开见[审查](evidence/home-extension/REVIEW.md)；最终六组允许检查通过，新版实机0/1，Android/R8与长期性能待验收。

> 1.0.58“一键强停”先核查3180真实HomeUI→菜单显示→位置读取→dismiss／当前PID退出链，再接入独立开关、2修改／3通用／1转交及跨代1清理队列。共享动态数组先复制、只清理本代row，正常／失败／独立关闭和关联11消费者组合见[本轮审查](evidence/quick-terminate/REVIEW.md)。实机及Android/R8、长期性能待验收。

> 最新用户验收：在提出“一键强停”移植前，用户明确确认 Nice 1.0.57（66）、提交 e24bf571ddc77193c9f88695ffc7e6f4c19f08ca 的统一选择样式验收成功，本轮选择 UI 基本实机1/1。原证据中的0/1保留为当时快照；该确认未附量化性能或Android/R8结果，不补填这些项目。

> 1.0.57仅复用app内聊天胶囊渲染与既有设置下拉，不新增／替换／移除Hook，不变更共享适配器、回传协议、配置或资源预算；两个直接UI消费者为筛子猜拳及表情艾特。1.0.56已获用户验收，本轮新UI仍待实机；源代码范围、回归和边界见[选择调整审查](evidence/game-emoji/choice-ui/REVIEW.md)。

> 1.0.56新增精确sj游戏／表情艾特发送适配，仅两个审核所有者共享一个物理目标，固定游戏外层、艾特内层；跨异步弱身份重发避免二次选择，未知所有者与其他管理入口继续拒绝。SharedChatBindings全部直接消费者、双向启停、失败回滚／卸载失败保留计费重试及10消费者115目标／80轮整图重开已回归。最终五组检查5/5、905输入稳定；完整签名、字段、三条间接依赖和平台边界见[本轮审查](evidence/game-emoji/REVIEW.md)。新版实机0/1，Android/R8和长期性能待验收。

> 1.0.55未新增／替换宿主Hook或扩额度，改变message_forward私有UI桥的选择回调时序：先隐藏卡片再派发、子页同窗替换，旧页动作按revision隔离，同窗REPLACE在途关闭按连接取消。聊天／收藏／普通及折叠朋友圈、群发／标签／联系人／加载和语音确认已核查；最终五组检查5/5、886输入稳定，新增20轮多级菜单、29处安装失败及九功能115目标／80次整图重开通过。完整直接消费者、资源和实机边界见[本轮审查](evidence/message-forward/presentation-repair/REVIEW.md)；新版实机0/2，真实窗口与Android/R8、长期性能待验收。

> 1.0.54新增SNS独占修改两目标：SnsUploadUI$10.onMenuItemClick(MenuItem):boolean仅本事务未ready短路、SnsUploadUI.L7():void宿主一次成功后仅本事务禁用菜单；不Hook退出保存、不扩共享白名单／额度。生产安装29目标、相关九功能115目标、两种启停顺序、80次全图重开和29处安装失败回滚通过；独占23/24、转交17/24、通用46/64。语音FD、异步编辑器、HTTP取消和ForwardDisk实际字节计费的直接消费者已复核；最终五组检查及885输入稳定，完整签名／专用适配器资源／宿主替身与实机边界见[本轮审查](evidence/message-forward/voice-sns-repair/REVIEW.md)。新版两项实机0/2，Android/R8及长期性能待验收。

> 1.0.53收藏修复新增六个精确独占修改Hook（de2菜单两项及收藏语音选择四项），无新增配置、共享白名单或额度。原有转发共享三目标语义保持；生产安装图27目标、九功能113目标、双向启停、80次整图重开、27处安装失败与反向失败回滚通过。真实23方法／14收藏Hook／21字段、抽象存储合同和异步下载／取消／关闭资源依据见[本轮兼容审查](evidence/message-forward/favorite-repair/REVIEW.md)。四组最终允许检查4/4退出0、883输入稳定；新版收藏实机0/2，Android/R8、ART及长期性能待验收。

> 1.0.52右划复读媒体修复未新增Hook、共享白名单或额度。语音与N转发使用各自回调／文件所有者；共用夹具的直接消费者、消息行绑定及转发完成共享语义已按最终四组检查复核，107目标／80次重开通过。完整依赖、拒绝／关闭／回滚和实机边界见[本轮审查](evidence/swipe-quote/media-repair/REVIEW.md)。1.0.51 N转发已获用户基本实机确认；本轮视频／语音实机0/2。

> 1.0.51 N转发修复没有新增Hook或扩大共享白名单／业务额度，新增Dj原消息路径为直接调用。原21物理目标及九功能107目标关系保持；语音／窗口／头像专用回归、资源边界及最终允许检查见[本轮审查](evidence/message-forward/voice-picker/REVIEW.md)。新增实机四项、ART、Android/R8和长期性能待验收。以下为历史。

> 1.0.50的N转发修复只新增listener.c.e(View,String,TimeLineObject)成功后观察，限制于当前h1菜单调用作用域；未加入头像权限／评论独立创建器，未扩大白名单或预算。四入口21物理目标（18修改＋3after）、相关九功能107目标、双向启停与80次整图重开，以及21处安装故障回滚完成本地检查。六组最终检查6/6、873输入稳定及47项DEX合同证据见[本轮兼容审查](evidence/message-forward/popup-contacts/REVIEW.md)。新版五项实机0/5，Android/R8、ART、真实菜单／发送和长期性能待验收。

> 1.0.49独立N转发新增SharedForwardTargets精确三目标适配，仅允许聊天菜单message_forward／script_plugins和转发完成message_forward／swipe_quote；固定转发外层，继续遵守参数只读、短路、宿主至多一次和异常传播。单开四入口20物理目标，九功能相关图106，双向启停、实际PluginMenus／BeanShell、80次整图重开及反向失败回滚通过。四组最终本地检查4/4退出0，870个输入哈希稳定；完整签名、45项DEX调用／Hook合同、资源和平台边界见[本轮审查](evidence/message-forward/REVIEW.md)。新版四入口实机0/4，Android/R8、ART、真实权限／编辑器／发送与长期性能待验收。

> 1.0.47快捷引用复读仅扩展SharedChatBindings精确full-bind，新增swipe中层，详情外层／艾特内层，关闭与故障保持独立；左划7／右划8个单开目标，同开共享一个full-bind。最终六组本地检查6/6，受影响支付／余额／插件／消息图为87个物理目标（不含资料页和四媒体），全部三消费者安装顺序、双向启停、80次全图重开及失败回滚通过。源码目标、预算、替身及实机边界见[兼容审查](evidence/swipe-quote/REVIEW.md)。语音工作线程、转发异步文件读取、ART／Android/R8和长期性能仍待验收。

> 1.0.43消息详情新增三条精确聊天绑定的SharedChatBindings，只允许message_details、anti_recall与mention_extension在已审查声明上共存，固定详情外层／艾特内层／防撤回成功观察顺序，宿主至多执行一次；其他管理入口和所有者继续拒绝冲突。完整支付／余额／消息组合80物理目标，加入资料页为90；最终五组本地检查通过，覆盖双向启停、失败回滚与清理重试。目标、预算、共享状态和平台边界见[本轮兼容审查](evidence/message-details/REVIEW.md)。Android/R8、ART、实机与长期性能待验收。

> 1.0.42仅改变资料页既有头部Hook成功后的绑定与Provider身份传递，目标、阶段、参数／返回语义及预算不变。保留原77＋资料10目标组合，最终资料专项覆盖双向启停、80次重开、10处安装失败和六项反向失败；新增原生holder／空白过期Intent边界见[修复审查](evidence/profile-extension/repair/REVIEW.md)。这些JVM结果不代替ART、真实业务和性能验收。

> 1.0.41资料页扩展已按本文新增独立所有权、真实3180声明、数据库包装器after与自有协议回包适配、双向安装／关闭及故障回归记录；完整依据与实际预算见[资料页兼容审查](evidence/profile-extension/REVIEW.md)。本地通过范围与Android/R8、实机和长期性能分列，不扩大支付／数据库白名单。

# 新功能与新增 Hook 的兼容协作规范

适用于新增功能、新增/替换/移除 Hook、变更回调阶段、修改型 Hook 行为调整及共享适配器/预算变更。实施者必须主动完成本规范和[统一规范清单](UNIFIED_FEATURE_CHECKLIST.md)，用户无需再次提醒。修改已有功能时只新增或更新受影响的记录，复用仍适用的证据。

## 独立功能要求

后续新增功能必须独立运行，开关、配置、状态和资源各自归属。新增功能与已有功能之间应双向隔离：无论先后开启、同时开启、分别关闭、配置重装或安装失败，都不得改变对方行为。不得以功能名称不同或Hook目标不同代替核查；共享调用链、资源和业务状态必须按下列流程验证。

Hook冲突必须在交付前解决；不得覆盖已有Hook、清除他人所有权、依赖另一功能开启、吞掉冲突或仅扩额度。必要共享通过已审查的专用适配器保持宿主执行次数、异常传播和独立清理语义。实机或平台条件不足时如实标记待验收，不把源码隔离等同实机互不影响。

## 1. 先列实际目标和依赖

开始修改前核对分支、HEAD、工作区、当前安装器、资源适配器及已有兼容记录，保留历史修改。根据源码、宿主声明和有效日志列出真实目标，不能只依赖功能名称、关键字搜索或旧摘要。

每个新增/变更目标至少记录：

| 字段 | 必须说明的内容 |
| --- | --- |
| 功能与入口 | 功能 ID、开关、实际安装器和源码位置；新增目标或已有目标的变化 |
| 目标身份 | 宿主版本、进程、实际 ClassLoader 范围、声明类、方法/构造器、完整参数与返回类型、静态/实例要求 |
| 定位与校验 | 固定签名或 DEX 定位的依据、安装前校验、候选歧义/缺失/不支持版本时的处理 |
| Hook 语义 | 观察或修改、前置/后置/失败阶段、是否改变参数/结果/异常、是否跳过宿主执行 |
| 安装与所有权 | 使用的 FeatureContext 接口或已审查适配器、共享或独占策略、所有者、关闭与回滚责任 |
| 依赖与影响 | 已有同目标所有者，以及共用资源、配置、数据库、事务、事件、账户和页面状态的功能 |
| 容量 | 选定运行路径的物理目标数、订阅数、句柄和其他资源的单功能/全局/跨代预算 |

比较运行时目标身份和调用链：不同方法名可能属于同一操作的包装/委派链，同名方法也可能是不同重载或加载器对象。候选后端的并集不能当成同时安装数量；继承入口、桥接方法及重复拦截也须核对。

## 2. 同目标 Hook 的协作规则

- 只观察的回调优先复用现有共享订阅。核对实际执行阶段、宿主抛错时是否通知、订阅异常隔离及关闭后的行为，不能因标为“观察”就默认与修改型 Hook 兼容。
- 只要任一所有者可能修改参数、结果、异常或跳过宿主，就必须明确协作语义。逐项说明各所有者执行顺序、参数可见性、短路/拦截后的通知规则、返回值与宿主异常传播；一次业务调用中宿主至多执行一次，需要执行时不能漏执行。
- 同时检查同目标上的 observe、after、scoped、modify 和专用注册器，不能只检查某一种 API 内的占用。源码上的调用顺序或两个原生 Hook 恰好都安装成功，不构成兼容证明。
- 业务 Hook 通过 FeatureContext 及有所有权、预算和关闭语义的适配器接入。发现同目标修改需求时先核查现有专用适配器的允许目标与所有者，必要时扩展并验证；禁止绕过管理器直接重复安装、覆盖已有功能或仅取消独占检查。
- 无法安全组合时，保留清楚的冲突/不支持状态并回滚失败功能，不破坏已经工作的功能。不能吞掉冲突后把功能显示为已启用，也不能用扩大资源额度掩盖独占冲突。
- 原生安装/卸载和外部回调在共享管理锁外执行；核查重入、并发安装关闭、最后一个所有者清理、卸载失败额度保留及显式重试。关闭一个所有者不得清除另一个所有者的 Hook、任务或状态。

## 3. 不同目标的间接影响

Hook 目标不同仍须沿三条链路核查：

| 链路 | 核查内容 | 必须给出的结论 |
| --- | --- | --- |
| Hook 与业务调用链 | 包装/委派、嵌套/重入、同一事件多入口、事务前后/失败路径、重复派发和去重 | 是否改变另一功能的触发、次数、顺序或结果，以及对应依据 |
| 共享资源 | 全局/单功能/跨代 Hook、订阅、句柄、任务池、队列、缓存、平台域、清理线程及锁顺序 | 同开后的真实用量和余量、拒绝/背压策略、失败与关闭后的占用 |
| 共享业务状态 | 同一数据库/事务/字段、账户代际、配置重装、消息消费、页面状态、事件总线、去重键与重置时机 | 谁读写或消费、何时失效、是否拦截/覆盖对方结果及迟到事件如何隔离 |

不得仅以“方法不同”“各自测试通过”或“额度足够”认定互不影响。发现非 Hook 资源或状态冲突也须在同一变更中闭环；缺少必要外部条件时明确阻塞与影响范围。

## 4. 按依赖选择组合回归

先列关联功能及理由，至少包含同目标所有者、直接依赖者和共享资源/状态的受影响功能。根据已核实依赖选择组合，避免对全部功能做无依据的排列组合；修改公共适配器或预算时扩大到该适配器的全部直接消费者，并覆盖相关多功能组合。

对判定有关联的新功能 A 与已有功能 B，按适用性核查：

| 场景 | 验证内容 |
| --- | --- |
| 关闭与单开 | 全关基线、只开 A、只开 B；必要的宿主行为和资源用量 |
| 两种开启/关闭顺序 | 先 A 后 B、先 B 后 A；分别先关闭 A/B，剩余功能仍正常 |
| 同目标正常与拦截 | 参数/结果可见性、执行顺序、宿主执行次数、短路后通知、模块与宿主异常 |
| 生命周期 | 重复安装、至少 20 次启停、配置重装、账户/加载器变化、关闭中的任务与迟到回调 |
| 失败路径 | 各新增物理安装位置失败回滚、额度耗尽/队列拒绝、并发安装关闭、卸载失败保留预算及重试 |
| 资源与性能 | 同开时按真实路径计数、旧代占用未退出不提前归还；同条件滚动/页面进出、CPU、GC、长期内存和帧耗时 |

优先使用真实管理器、生产适配器和实际安装器验证协作；测试所用平台/宿主替身必须明确标注，并与真实签名证据配套。复用现有有效回归，仅针对新行为和未覆盖的失败条件补测，不写仅复述实现的测试。

本地按项目约定执行静态检查、必要纯 Java 行为回归及 SDK/API102 定向编译；不运行 Gradle、不构建本地 APK。Android/R8、原生 Hook 行为及至少 60 分钟同条件性能/内存留实机记录，未测不计通过。提交推送后不轮询 CI、不等待或下载产物。

## 5. 每次变更的交付记录

在对应功能文档或 docs/evidence 下保留以下记录，并从功能/交付文档链接。不得要求用户自行判断或补做源码依赖核查。

```text
基准：分支 / HEAD / 工作区情况
变更：功能 ID / 安装器 / 新增或变化的 Hook
目标：版本 / 进程 / 加载器 / 类 / 完整签名 / 阶段 / 观察或修改
同目标：已有所有者 / 管理入口 / 兼容或冲突结论 / 源码依据
间接影响：共享资源与预算 / 读写或消费的业务状态 / 关联功能及选择理由
协作语义：顺序 / 参数与结果 / 短路 / 宿主执行次数 / 异常传播
生命周期：安装失败回滚 / 独立关闭 / 迟到回调 / 清理失败保留与重试
验证：命令 / 返回码 / 日志 / 场景 / 替身及版本签名证据
平台边界：Android/R8 / 实机行为 / 性能内存，逐项标记通过、待验收或阻塞
交付：当前编号 / 状态 / 已完成与剩余 / 清单完成数 / 提交及远程证据
```

实现和允许的本地检查全部完成后可统一提交交付；缺少本地必需证据不能把兼容核查计为完成。实机未通过时如实保持待验收，不能把文档已写或专项通过等同所有功能兼容。

## 6. 当前实现边界与实例

RuntimeServices 的一般修改型 Hook 仍按独占策略管理；SharedDatabaseWrites 仅对已核实的三个数据库后端、精确 updateWithOnConflict 签名以及 auto_redpacket / anti_recall 两个所有者提供专用共存。该适配器先执行防撤回，被拦截的写入不交给红包观察器，正常写入宿主只执行一次；本地证据见[红包依赖链核查](evidence/auto-redpacket/dependency-audit/REVIEW.md)。

以后新增第三个所有者、其他签名、其他后端或改变上述语义时，必须重新核查适配器、预算和全部受影响消费者。现有白名单、回归或本规范本身均不代表框架已经具备任意修改型 Hook 的自动组合或全项目冲突检测能力。

自动收款新增两条3180精确消息目标的专用SharedPaymentMessages共存，仅允许auto_redpacket和auto_transfer；其余通用修改目标仍独占。账户查询／解析观察、共享通知／回复资源与真实安装预算证据见[自动收款复核](evidence/auto-transfer/REVIEW.md)。该记录不扩大数据库共享白名单，且不代表原生Hook、到账或实机性能验收。

自定义余额（1.0.31）通过FeatureContext独占修改接口接入11个3180目标。旧1.0.30的10目标和42/64组合统计有夹具遗漏，不能证明全功能同开容量；本轮完整安装器复现已有66＋余额11＝77，RuntimeServices改用九个固定所有者分区、总和111，仍按Executable保持独占，支付共享白名单不变。全部直接消费者、两种开启关闭顺序、80次全量启停、11处余额故障及四个旧功能反向必需目标故障、容量／并发／卸载失败重试均已做本地回归，完整平台替身与证据见[容量修复复核](evidence/custom-balance/capacity-repair/REVIEW.md)。该结论不代替原生Hook、全功能业务实机组合和长期性能验收。

插件API 2以script_plugins专用owner支持每插件独占动态Hook和有界共享消息菜单，通用入口继续跨observe/after/scoped/modify拒绝同目标，未扩大支付或DB共享白名单。完整目标、36修改额度、77既有物理目标及组合回归、账号/发送/混合模式间接依赖见[插件最终交付](PLUGIN_PLATFORM_DELIVERY.md)与[兼容记录](evidence/plugin-platform/step5/COMPATIBILITY.md)。任意可信脚本反射/SQL/JNI副作用不等于平台已验证独立，必须按本文逐插件审查。
