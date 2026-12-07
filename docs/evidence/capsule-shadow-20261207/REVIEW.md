# 胶囊阴影透明合成续修

## 现场、范围与状态
- 仓库 `/root/Nice`，`dev`，基准 `2018ab9ddb61bf77a3a3b2983e2a6326bab589c6`，接续时工作区／暂存区干净；fetch退出0，远端同SHA，左右差异0/0。版本保持1.0.139（148）。原文件先备份到固定目录，未覆盖前轮备份。
- 用户反馈“验收成功，但是开启阴影会显示异常”。按反馈保留已验收其余效果，阴影登记为失败而非通过。本轮只改 `HomeCapsuleRuntime.java` 一个生产文件；不改图片编辑选色、Monet、沉浸、玻璃配置或页面。
- 清单：①现场／合同定位 → ②阴影源码修正 → ③当前输入验证／备份／统一提交推送。源码和允许的本地检查已完成；最终Git闭环以固定备份回执为凭，实机复验尚未完成。

## 已证实原因及证据边界
前版为生成阴影，既在原生会话行上 `setElevation(original + level * 2dp)`，又在裁剪Outline上强制 `setAlpha(1f)`。但本功能刻意不接管原生背景，沉浸／原生路径允许透明行，不能保证填满Outline。

Android的Outline.setAlpha不是单纯的“阴影浓度”：1代表内容保证完全不透明，渲染系统可以省略其下层内容；0表示透明或不能保证覆盖整个形状。View.getZ则明确等于elevation＋translationZ，elevation直接写RenderNode。前版同时改变了透明合成合同与原生Z，这不是颜色参数或玻璃渐变的问题。用户截图中可见胶囊内部异常底色／横向底条；该现象与“开启阴影”关联由用户实测提供，源码合同错误已确认，但没有设备HWUI抓帧／进程内唯一归因，不能把所有截图像素说成已实机复现。

本轮核读的官方源码（android14-release参考，不伪称设备OEM源码）：
- [Outline.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android14-release/graphics/java/android/graphics/Outline.java)，setAlpha文档约130～143行：opaque coverage和下层优化合同。
- [View.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android14-release/core/java/android/view/View.java)，getZ／setElevation约18935～18985行，draw约23860～23900行。
- [ViewOverlay.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android14-release/core/java/android/view/ViewOverlay.java)，overlay相对宿主坐标、原生绘制后／foreground前、Drawable绘制不启用Z。
- [AbsListView.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android14-release/core/java/android/widget/AbsListView.java)，trackMotionScroll中约5540～5550行：正常滚动失效并移动子行，外缘阴影随正常list重绘读取当前位置，不额外调度帧。

官方源文件只保留本机临时目录及固定备份，不复制到仓库。未对用户截图做OCR提取、额外内容采集或提交，诊断归档只含源码和合成测试输出。原微信目标合同沿前轮已核实3180结果复用，本轮不新增微信逆向目标，不重复整包定位。

## 修正与生命周期
- Outline只负责8dp／4dp内缩和最大24dp圆角裁剪，alpha改为0；完全删除本功能对elevation／translationZ的读写和恢复字段。不通过实色背景遮盖问题，不关闭莫奈或沉浸。
- 开启阴影时创建本行 `Shadow`，挂在**既有精确目标ListView**的非触摸overlay。缓存6组RectF／半径及一份Paint／Path，用clipOutPath明确排除完整胶囊内部，再限制在原行边界／列表视口，不向透明内容或邻行画黑底。
- 0档不安装阴影；1～4档保留轻微→较强的柔和外缘，宽度／偏移／浓度按档位变化，不再将档位转换成原生Z。玻璃仍为原行overlay的边缘光，不修改其逻辑。
- 正常绘制只读本行当前left/top/translation／alpha及直接父列表，最多6个roundRect，无新树扫描、帧监听、滚动Hook、轮询、强制重绘、位图、layer或线程。列表正常滚动走原生invalidate。临时旋转／缩放和旧式Animation期间不绘制可选阴影，原生变换不改；完整变换像素仍待验收。
- 行、host和owner均弱引用；runtime对Shadow也只弱标量索引，避免Drawable callback反向强持有列表／Activity。单独统计最多128份阴影，包括失去行引用但仍挂在overlay的对象；行GC不能提前退还阴影容量。额度到限时只在新准入路径回收过期对象，不在draw中修改overlay集合；剩余有恢复责任对象仍明确拒绝超限。
- 同一列表重绑时同步宿主bounds，行尺寸未变而列表视口改变也不保留旧边界，稳定重绑不重复add。首次close先标记closed并invalidateSelf，再尝试remove，使已录制命令失效；这是状态变化时的失效，不是强制帧循环，实际HWUI清屏仍待实机核对。
- 部分overlay.add可能写入后抛错，先登记精确移除责任；迁移列表先移除旧overlay再接新host，失败不增加第二份。关闭先失效／隐藏，再清理所有仍可见或行引用已失效的overlay。失败保留索引／缓存权重并阻挡新代；下一控制事件重试，不将取消／派发当清理完成。

## 完整链路、共享和配置
- 原配置／ConfigStore → 宿主通知／HostRuntime.refresh → FeatureRegistry.apply → FeatureDefinitions／RuntimeFeatures → HomeCapsuleFeature／HomeCapsuleRuntime保持。微信3180主进程、应用ClassLoader、实例 `jo5.y0.getView(int,View,ViewGroup):View` 和 `com.tencent.mm.ui.conversation.o2.getView(int,View,ViewGroup):View`；只接受LauncherUI的精确ConversationListView和原两会话行ID。不新增权限、账号依赖、备用定位或Hook。
- 仍复用home_surface_sharing的首页扩展→首页文字颜色→四页沉浸→胶囊顺序，物理分区和所有者白名单不变；原生调用一次、参数／结果／异常身份及其他owner独立释放不变。间接影响只在原生行Outline与绘制，因此关联核查覆盖直接共享消费者、首页／沉浸冷接管及当前项目莫奈回归，不做全功能无依据排列。
- 配置／UI／备份／数据库／IPC均无变化；shadow仍Integer 0～4默认2、glass默认false、INCLUDE。没有新字段、格式或持久语义，不重复新旧存储套件冒充新证明；当前项目执行原Schema／配置／备份校验。前轮实际前版format3往返报告仍有效，最低已发布兼容基线仍未建立，历史format2直接读取format3仍不支持，见[前轮记录](../capsule-glass-editor-20261207/REVIEW.md)。

## 预算审查
- `FeatureBudget(0,4,1,0,0,1,532480,0,1,0)`、资源槽5及全局计划不变。最多128行／2列表／128阴影，更新和清理callback lane各1槽；原owner统一持有并在DeferredCleanup确认后退还缓存权重。
- 520KiB＝128×4096B＋8192B权重保持：每行两份有界装饰共约9个RectF、两份Paint、一个Path、渐变shader、原恢复状态及弱索引；阴影无位图或硬件阴影layer。相较前轮去掉Z恢复字段、增加固定软边几何；在现有每行4KiB保守状态封套内审查，不挪用媒体额度、不扩大上限，也不把Java对象估算当native RAM实测。
- 当前项目实际计划：64定义，独占修改523、通用1326、owned499、任务147、缓存22464条、能力66、after247；缓存778280960／上限778313728B，余32768B。无新增Hook／业务任务／能力租约／线程。阴影GPU路径和native对象真实大小、长期趋势仍待实测，不承诺零掉帧。

## 当前工作树验证
具体命令／返回码及日志见[results.json](results.json)。SDK之后生产输入未再变化；最终快照为[production-inputs.json](production-inputs.json)。

| 检查 | 结果 | 实际覆盖与边界 |
| --- | --- | --- |
| SDK/API102/Compose | exit0，1010输入 | 55个AAR要求、无重复类；不是Gradle/APK/R8 |
| 胶囊专项 | exit0，33775断言 | 不透明合同／不改Z、外缘排除路径、原有48轮／3888绑定、五档×玻璃两态240轮、稳定复用、行隐藏／回收／列表迁移、部分add后错、清理失败计费、128/129和2/3拒绝、弱引用失效容量及关闭清理、同host视口resize及失败remove时invalidate回调 |
| JDK17项目完整检查 | exit0 | 含预算、配置、原有莫奈完整回归及编辑色块2930断言，保护已验收范围；非设备着色测量 |
| 首页扩展关联图 | exit0 | 11个相关消费者、121物理目标、双向启停／失败及80次全图重开；不是全部生产渲染器实机同开 |
| 首页／沉浸冷启动 | exit0 | 首页500、沉浸140断言，明确宿主／平台替身 |

负例与失败历史：修正前实际2018生产代码在“不得改变透明行Z”检查退出1，基准输入由旧SDK身份确认；修正后同owner回归通过。第一轮新码回归因Canvas夹具漏int版clipRect抛NoSuchMethodError，补齐真实Android已有重载后通过，未为此改生产实现或削弱检查。收尾新增的同host视口resize检查在补丁前退出1（capsule-close-before），随后补齐attach的bounds刷新及首次close的invalidate；两项验证随最终SDK重新执行。33768断言及原sdk-final为收尾前的历史，不冒充当前生产输入。旧负例／失败日志保留。Canvas只是记录调用，不会光栅化GPU或模拟一套假掉色过程；弱引用过期场景显式清除弱引用／索引，验证容量清理合同，不是实际GC或内存测量。定位依据是用户实测反馈、真实前版生产写入和官方渲染合同，不是用JVM像素模拟替代根因。

## 交付及待验收
- 本轮只修胶囊阴影，不改其他功能／版本；本地源码及允许检查完成，不代表用户截图所有像素异常已被实机证明消除。
- 用户复验阴影关闭／1～4档、透明沉浸／普通背景、明暗主题、快速滚动／顶部遮挡／原生点击长按及未读头像；与玻璃、首页扩展／文字／四页沉浸及悬浮功能同开、分别关闭、重启及前后台。
- Android/R8、ART实际Hook和HWUI／设备像素、同条件60分钟内存／GC／CPU／帧耗时仍待验收；不操作微信、不运行Gradle／构建APK、不追踪CI。
- 固定备份 `/storage/emulated/0/1-Nice备份/capsule-shadow-20261207/` 保存before、最终文件／diff、有效与失败日志及本机官方源文件。Git提交／远端同SHA／干净工作区以该目录 `git-close.json` 为凭，本记录不伪造未来提交SHA。
