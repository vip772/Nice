# Nice 1.0.94（103）：莫奈首帧与完整 UI 范围修复

基准：`dev/6b3f458fc5c2ae8618c35db80f6871e708342ed9`（1.0.93／102）。继续会话时保留全部未提交的莫奈改动；2026-11-21 重新获取 `origin/dev`，基准无新增远端提交。用户反馈聊天首帧仍闪原色、资料页和置顶分组等弹窗漏染，本轮按实际窗口、绘制时序、Drawable、普通控件和模块自绘分别核查。

## 已确认的缺口与修复

| 路径 | 原因及本次行为 |
| --- | --- |
| 缓存聊天同帧换行 | 列表原先可见，同一预绘制中隐藏、直接挂回重新绑定的缓存行并恢复可见，旧 `chatShown=true` 无法识别进入。成功观察精确 `ViewGroup.attachViewToParent`，只为实际聊天列表保留结构变化，绘制成功后才更新弱直接子项快照；旧子树定向退休。 |
| 原生 OnDraw 晚写 | 预绘制收尾之后，原生 OnDraw 监听仍可能写背景。精确包装 `ViewTreeObserver.dispatchOnDraw():void`，宿主成功完成后、记录显示列表前复用同一整批准入。原始调用一次、原始异常向外传播，失败不伪造成功收尾。 |
| 独立窗口首绘 | WindowManager.addView 成功早于首次 dispatchAttachedToWindow，原来的 attached 判定会漏掉首帧。成功时登记弱根并绑定该根的 observer；remove 成功独立退休，不因同一 Activity 的其他窗口关闭而撤销主窗。 |
| 已打开及应用上下文弹窗 | 启用时一次性枚举已有根；普通 Activity 窗口沿明确上下文归属。应用上下文 PopupWindow 只在子窗口类型、同应用、同显示和唯一匹配的父窗口 binder token 下登记；未知 token、其他上下文及外窗不推断归属。 |
| 资料页及多层背景 | 新增纯色／渐变填充、描边、Layer／Inset／Scale／Clip／Rotate、selector、静态 ripple 颜色适配。保留形状、层顺序、透明度、状态、边距、level、布局方向和原生资源 ConstantState。只改有证据的 UI 颜色叶。 |
| tint 与背景交接 | 背景／前景从 shape 改用 tint 时先比较恢复底层叶；清除 tint 后同帧重新计划；替换成图片等不再处理的对象时，旧叶也及时恢复，防止宿主重用已解绑的 Drawable 带入旧色。包含部分写入后的排队与恢复。 |
| 聊天画布直接写入 | 现有 ImageView 内容及 Drawable 失效观察补齐精确 ChattingImageBGView／bka，直接换纯色内容或原地 setColor 不再依赖额外 v2.A0／layout。先发布恢复记录再调用可能部分写入后抛错的 setter。 |
| 已打开窗口换色 | 新系统色板发布后直接为每个合法弱窗口自己的根入队，修正循环弹窗但实际只刷新 Activity 主窗的问题。 |
| 图标改为图片 | stock vector 和 WeImage 图标可改色；源切换为 Bitmap／九宫格等媒体后及时撤回本功能 tint，保留最新媒体身份和原色。混合图层 COW 保留 BitmapDrawable 实例 target density，无法核实字段时拒绝该图形计划。 |
| 强制浅深模式的控件 | 按实际可见底色成对映射背景和文字；foreground/tint、link、compound tint、loading spinner 补齐。Compose accent 关闭时保留 primary／secondary／tertiary 填充，选中联系人副标题使用 onSecondaryContainer，避免不同角色混用。 |
| 模块 UI | 只读固定大小配色快照由既有配置 worker 发布；置顶分组、群员编辑、分析及子弹窗、首页／侧屏、日历／天气／音乐、悬浮歌词和复读提示各自接入语义颜色；现有授权启动的 Nice Activity 携带颜色快照，Compose 各层容器使用同一色板。 |
| 可选配色失败 | 模块主题资源异常回退原主题并记录错误，不再把可选主题解析异常误当配置失联、关闭其他业务功能。 |

本轮得到可重复的源码时序缺口，不声称它们是所有实机闪现的唯一原因。用户先前对流畅度的确认不转记为本版首帧通过。

## 覆盖与保护

- 宿主原生普通容器、资料页、按钮、文字、提示、链接、图标 tint、compound tint、复选／开关、进度／加载、SeekBar、背景／前景、标题层、已核实气泡／卡片和主窗系统栏按各独立开关处理。支付／通话／媒体 Activity 的普通 chrome 不再因页面名整体排除，嵌入媒体自身仍保留。
- Nice 模块根由各自 UI 所有者消费配色快照，通用宿主遍历保留这些根边界；没有把模块 View 再交给第二套颜色恢复账本。首页、侧屏与分组仅在快照确实变化时，经各自受管主线程合并刷新；主题刷新不重新读图或等待网络。天气透明度保持、日历当天使用配对 PRIMARY／ON_PRIMARY。
- 头像、照片、视频、表情、壁纸、用户指定头衔颜色／渐变和装饰效果保留；未知自绘、第三方 Drawable、实时 ripple／selector 过渡、WebView／小程序／Surface／Texture 不强制套色。未知顶层应用上下文 Dialog／系统窗口仍不推断归属。自绘和半透明 UI 的实际对比度依赖宿主或用户底图，不能用本地颜色比值证明真实像素。
- 任意微信版本、任意第三方或未知自绘组件的“全部覆盖”没有充分证据。本版的完整范围是上述已核查路径及有界安全图形；明确边界不计作已验收。

## Hook 目标与协作

版本3180、微信主进程；Android 平台声明使用 boot loader，微信声明使用实际宿主 loader。所有目标仍由 FeatureContext 管理；RuntimeServices、通用独占规则及修改共享白名单不变。

| 相对1.0.93新增的目标 | 类型／完整签名／阶段 |
| --- | --- |
| WindowManagerImpl | modify：`addView(View,ViewGroup.LayoutParams):void`、`removeView(View):void`、`removeViewImmediate(View):void`，宿主成功之后登记／撤销。 |
| ViewGroup | modify：`attachViewToParent(View,int,ViewGroup.LayoutParams):void`，宿主成功后只标记真实聊天结构。 |
| ViewTreeObserver | modify：`dispatchOnDraw():void`，原生成功完成后进行同帧收尾；已有 dispatchOnPreDraw 成功观察保留原生取消结果。 |
| Drawable | modify：`invalidateSelf():void`，主线程嵌套门控，只排队本功能已持有且确有颜色变化的安全图形；位图及动画失效快速透传。 |
| View | modify：`setForeground(Drawable):void`、`setBackgroundTintList(ColorStateList):void`、`setForegroundTintList(ColorStateList):void`。 |
| TextView | modify：`setLinkTextColor(int):void`、`setLinkTextColor(ColorStateList):void`、`setCompoundDrawableTintList(ColorStateList):void`。 |
| ProgressBar | modify：`setIndeterminateTintList(ColorStateList):void`。 |
| ImageView | after：`setImageDrawable(Drawable):void`、`setImageBitmap(Bitmap):void`、`setImageResource(int):void`，只读成功结果。 |

新增13个修改、3个成功观察：最大31修改／11after／45通用句柄，默认42个物理目标。修改预算随真实入口增加，不扩大未知目标准入。服务和两生命周期监听共3个转交句柄，单个调色任务，session32；4MiB账本、2048弱视图、16弱窗口、32共用根、384候选、48层和4096次遍历保持。

Drawable 计划单图最多8层／64节点／16子项／16状态、192KiB计划上限；实际保留容量计入原4MiB账本。整批准入失败时零前缀、原生继续绘制，根保留到真实新事件再试；不自动逐帧扫描，不增加空闲定时轮询。

关联理由：沉浸共享原生背景 setter、图像／标题／系统栏交接；分组、首页／侧屏拥有独立根及同轮绘制；群员头衔和资料页拥有自定义文字；Nice 各 Activity 的转发／详情／游戏／选择共用授权启动链。失败和关闭仍比较恢复自己的值，宿主及其他所有者后写保持；退出任务的计费与 DeferredCleanup 代际门禁保持。新增默认42个物理安装位置的失败回滚、24轮启停、20轮独立弹窗与token子窗及现有80轮共享启停由针对性回归覆盖，真实ART组合另验。

## 验证记录

旧实际生产源码归档来自 `6b3f458`，使用同一当前JVM夹具，stale／draw／windows／controls 四条命令结果保存在 [旧版对照](old-production-results.json)及对应日志。对照断言在显示列表记录时采样，平台调度及微信方法体为明确替身，不能当成HWUI截图。

本轮 tint 切换的新增断言在补修前退出1，失败为“nonopaque tint takes ownership of native fill and stroke”；混合 bitmap 层密度回归也在适配器补修前复现密度320退回160。失败记录保留，不把早先通过的专项当成最终整批结果。

最终批次命令、返回码、日志及输入SHA256记录在 [final/validation.json](final/validation.json)。检查期间生产／验证输入不得漂移；Markdown交付文档独立于该输入清单。最终提交树再次按 inputs-after 清单核对。

最终检查前，多个历史专项引用的`/tmp/wechat8078_dex`输入已被清理，导致首页／侧屏／资料页检查在实际断言前失败。已从本机用户提供的微信8078 APK逐个按留存SHA256恢复缺失DEX，未改签名记录；资料页布局APK路径也仅为同一已有APK建立兼容链接。首页专项还移除一个不属于该安装路径、且需要独立`im.t6`图替身的SNS回归夹具；选择页测试替身补齐实际Monet主题快照签名。以上首次失败日志和最终修正后复跑日志均保留。

首次整合命令因临时 `/tmp/nice-check-deps/android-36.jar` 不存在退出1；最终使用现有标准SDK/API102依赖与原始驱动。未改变生产断言来绕过依赖。Kotlin的弃用／非空提示为编译警告，返回码独立记录。

## 验收与交付

未运行 Gradle、构建 APK、操作手机／微信或追踪 CI。SDK及Compose编译不是R8、ART Hook可用性或像素结果；新版实际首帧、弹窗覆盖、强制浅深、反复进聊、切后台及至少60分钟CPU／分配／GC／帧时／内存趋势待实机验收。

源码阶段：①核查②实现③最终本地验证④统一中文提交、origin/dev同哈希、干净工作区及提交树输入核对。只有实际满足Git和最终本地验证条件后，才计源码交付完成；当前提交哈希及远端结果以最终回复为准，不在提交内容内自证自身哈希。
