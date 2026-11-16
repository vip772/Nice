# Nice 1.0.66（75）后台恢复与消息详情触摸协作审查

基准：Nice `dev / d8002f9f91ec03d00f51138c33d83769bdc48b1a`（1.0.65／74）。中断恢复后重新核对分支、HEAD、工作区、差异、项目约定、生产安装器和证据，保留本轮全部修改。参考 pl 只读核查，保持 `678d1bf887926c077eceacdd17f0989f3bd402dc`，工作区干净。用户要求修复后台一两分钟返回后四页背景消失、Nice 状态异常，并核清关联功能独立性；沿用完成后统一提交推送授权。

固定清单①现场与复现、②生产修复与兼容审查、③最终允许检查已完成3/4；④以包含本记录的统一中文提交、实际远端dev同哈希、干净工作区和提交输入核对闭环后计源码交付4/4。新版两项基本实机验收0/2，Android/R8、真实ART、像素、后台停留时序与长期性能待验收。

## 现场与两条可复现路径

手机包信息确认本次安装为1.0.65（74），包更新时间为设备本地2026-11-16 12:08:46。[脱敏现场事实](device-facts.json)仅保留宿主／框架版本、必要功能状态及错误计数，没有纳入原配置、用户图片、UID、session或完整设备状态。现场为微信8.0.78（3180）、Android16／SDK36、LSPosed2.1.1-it／API102；消息详情FAILED，沉浸、复读、侧屏、首页扩展均ENABLED。64条保留事件中56条为ModificationTargetConflict，不能沿用上轮“复读安装失败”的归因。

1. 动态继承触摸与消息详情互斥。沉浸`installRecyclerBinding`递归定位实际列表dispatchTouchEvent；通讯录`WxRecyclerView → X2CRecyclerView → androidx RecyclerView → android.view.ViewGroup`没有声明该签名，最终返回平台ViewGroup方法。消息详情`installMessageDetails → installTailTouchHook`初装时修改同一方法，用于尾行布局修复的触摸交接。基准生产产物在动态发现后开启消息详情，产生相同冲突并退出1，见[修复前触摸复现](before-touch-conflict.log)。反向安装同样会占用该目标，需专用协作。
2. 恢复时沿用旧表面准备标记。包含实际子行的页面真正进入preparedRoots完成态后，后台原生逻辑重写内部列表背景；旧resumed只安排刷新，preparePage因owner／revision未变直接返回，内部不透明背景遮住图片。直接驱动实际Application resume的探针退出1，见[修复前内部表面复现](before-inner-surface.log)。最初空列表会自动重试，不能证明这个完成态问题；补一行后才复现。

第一条结合现场和相同错误生成条件解释消息详情失败；第二条是可复现的图片遮挡路径。现场没有原生逐帧记录证明所有图片消失都由二者在同一时刻触发，不将其表述为已确认的唯一实机根因。真实后台停留一两分钟后的结果仍需新版验收。

## 生产变更与精确合同

| 项目 | 实际目标、阶段与责任 |
| --- | --- |
| 专用触摸协作 | public实例`android.view.ViewGroup.dispatchTouchEvent(android.view.MotionEvent):boolean`，只允许message_details与four_page_immersive；实际Executable身份包含声明类与加载器 |
| 消息详情 | 仍由FeatureContext.modify接入原尾行触摸业务；仅当前代、ACTION_DOWN及滚动容器访问自己的弱映射，不改变事件、返回值或消费触摸 |
| 四页沉浸 | ImmersiveHooks经FeatureContext.exclusiveModification接入source-33；新增homeLists.containsKey快速门控，无关消息与对话框不计算本功能涟漪 |
| 恢复边界 | 已有Activity onCreate／onResume／onWindowFocusChanged(true)成功观察汇入resumed；Application resume与Launcher bootstrap沿用同入口，只失效当前Activity的preparedRoots后合并刷新 |
| 无效位图 | revision缓存命中增加!bitmap.isRecycled，无效时走既有后台读取／解码路径，避免永久命中后applyBitmap直接返回；模拟已回收位图恢复有专项断言 |

真实继承和声明来自[82类库存](../immersive-install/host-3180-declarations.json)及其DEX SHA256，最终检查新增精确继承断言。`conversation.recycler.ConversationRecyclerView`自己声明dispatch，与通讯录继承目标分开核对，不把覆盖方法当成平台方法。原渲染器仍保留参考项目旧conversation类名兼容；本轮未扩大宿主类名匹配，未改其他功能业务源码、页面、设置或备份格式。没有证据表明Android自动回收Java Bitmap是此次主因，无效位图修正不作该归因。

## 协作语义及关联功能

新增SharedViewGroupTouchTargets合同，复用未修改的SharedChatBindings链；独立view_group_touch_sharing物理分区容量1、物理句柄1，两个调用方各付1订阅句柄，业务额度未扩大。保留owner不能注册为普通功能。只有modify和exclusiveModification两个实际入口路由到该链；observe、after、scoped及未知所有者保留跨入口冲突拒绝。

固定消息详情外层、沉浸内层，安装顺序不影响顺序。两者前置仅处理各自视图，原事件继续、原boolean结果保留、宿主至多一次；原生异常原样传播，模块前置异常隔离后继续一次，后置异常不重复宿主。关闭只移除当前所有者，最后订阅才卸载物理Hook。原生安装／卸载和回调在目标映射锁外；安装在途、卸载失败目标拒绝新申请。失败卸载使回调失活，保留调用方与物理句柄和目标额度，原句柄重试成功后释放。

| 影响链／直接消费者 | 审查与本地覆盖 |
| --- | --- |
| 同目标：沉浸、消息详情 | 精确平台dispatch，两种开启和关闭顺序，80轮六功能实际安装器启停；关闭一方保留原生句柄身份，最后无管理残留；登记列表与无关对话框触摸均回归 |
| 页面／手势：侧屏、引用复读、艾特、防撤回 | 六功能组合包含动态发现，沉浸关闭后实际绑定行左划引用仍可工作；消息详情完整业务、复读文字／图片／视频／语音另跑完整套件 |
| SharedChatBindings直接消费者 | 聊天详情／复读／艾特／防撤回、首页扩展／侧屏／沉浸、N转发／脚本菜单／完成通知、筛子猜拳／表情艾特均覆盖；含绑定六种顺序、首页共享、游戏共享、转发三目标及真实PluginMenus／PluginOwner／BeanShell |
| 共享资源与注册器 | 核心分区边界和ModificationBudgetChecks覆盖新增分区；首页＋11关联消费者保留121物理目标和80轮启停、反向安装失败、句柄身份。动态六功能组合另计，不把121图当成全部动态同图 |
| 共享业务状态 | 详情仅读写自己的尾行／触摸弱映射，沉浸仅读写自己的页面／图片状态；无新增数据库、账户、支付去重、配置消费或发送修改。preparedRoots只按Activity失效，不销毁owner，不清理另一功能资源 |

动态脚本占用此目标仍明确冲突，不能据此承诺任意可信脚本独立。账户／加载器变化未新增持久缓存，沿用代际管理；本轮没有真实换号／加载器验收，不补填通过。

## 生命周期和开销

恢复／获焦只清理当前Activity准备标记，沿用每Activity至多一个待刷新合并任务及最多2次120ms初始重试；正常帧继续prepared快速路径。页面遍历沿用每根最多1200节点，不在滚动事件中清空，不增加定时重装或持续轮询。邻页在同次刷新处理，不依赖适配器再次bind，不改图片revision或重装owner。

图片沿用独立1工作线程／8任务，缓存8条／40MiB、每图采样约200万像素、Launcher最多4槽；主线程没有新增读图／解码。触摸共享为1物理Hook，无关视图轻量返回；框架必要调用对象和参数快照仍有分配，不宣称零开销。长期内存、GC、CPU、帧耗时及真实焦点频率缺少同条件数据，保持待验收。

## 最终检查与证据边界

[最终命令与返回码](validation.json)8组全部0；[1004项输入SHA256](input-sha256.json)验证前后保持一致。core／runtime／script生产源码按SDK36、Java17／Kotlin和原生API102定向编译，没有替换生产输入。PNG为真实生成字节进入生产加载／Drawable路径，Android控件、调度、解码器和微信方法体为显式JVM替身。

| 检查 | 返回码及覆盖 |
| --- | --- |
| check_immersive_install.py | 0，[immersive.log](immersive.log)：82类声明、68/96初装观察、首页关联图、旧运行时、触摸协作、四页恢复 |
| check_swipe_quote.py | 0，[swipe-message.log](swipe-message.log)：物理分区、绑定、消息详情业务、复读完整媒体与失败回滚 |
| check_project.py | 0，[project.log](project.log)：核心声明、资源、配置备份、注册器、静态边界 |
| check_home_side.py | 0，[home-side.log](home-side.log)：侧屏／沉浸入口和资源源码规范 |
| check_host_runtime_status.py | 0，[host-status.log](host-status.log)：状态恢复、控制和诊断 |
| GameEmojiSharingChecks | 0，[日志](GameEmojiSharingChecks.log)：游戏／艾特协作、拒绝、额度、卸载失败重试 |
| ForwardSharedChecks | 0，[日志](ForwardSharedChecks.log)：三目标、240次重开、原生至多一次、真实插件菜单共存 |
| git diff --check | 0，[diff.log](diff.log) |

后台回归覆盖四种实际命名Fragment与列表、真实通讯录继承链，每列表带子行形成prepared状态，40轮pause／stop后内部背景重写，再交替通过Application resume或既有焦点Hook恢复，检查四槽图、详情／沉浸健康和owner不变；另检查回收位图reload、实际登记列表及无关对话框触摸。这是生命周期循环，不是40轮真实两分钟计时、Android解码或像素测试。

[中间检查记录](intermediate-checks.txt)保留了开发期失败：断言误将关闭功能要求为ENABLED、测试字段名应为bitmapRef、零观察额度owner不适合构造跨入口观察、Android替身AdapterView继承和getAdapter擦除返回合同不完整；补齐后没有删去关联功能或弱化行为。最初外部runner在6个主命令成功后因Python导入路径中断，[原日志](runner-first.log)保留；从同一冻结输入、当次新编译产物继续两项共享检查成功，没有将runner异常记为业务修复。最终8组结果和输入稳定性单独记录。

未运行Gradle、未构建本地APK，未操作手机UI／安装／重启，推送后不跟踪CI。新版基本实机验收0/2：①后台1～2分钟及更长停留、锁屏返回和四页图／换图稳定；②详情、左划引用、右划复读、侧屏等同开和分别关闭后的状态与业务。真实ART、Binder、像素、Android/R8及至少60分钟同条件内存／流畅度仍待验收，不以专项通过宣布全项目完成或零回退。
