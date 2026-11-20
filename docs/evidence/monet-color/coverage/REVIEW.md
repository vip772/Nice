# Nice 1.0.87（96）莫奈覆盖及群聊截图收件人交付审查

## 输入与真实反馈

基准为 dev `18999f8df7405fa375af82131bba61dc879e21c3`。用户反馈1.0.86仅部分位置生效，截图中聊天底色／气泡与原生开关仍有原色，聊天输入区已经带主题色；登记为部分生效，不计整体实机成功。

用户提供的 Nice 日志出现多条 `feature.lifecycle.monet_color: RejectedExecutionException`，定位到生产 `MonetServices.reportLimit`；该出口原先合并条目／字节／队列等拒绝，日志本身不足以确定唯一容量种类。本轮通过实际旧源码对照确认无效高水位预留可以占满4MiB并导致尾部漏染。

只读输入目录为 `/storage/emulated/0/Download/wechat8078_decoded/`，apktool.yml明确 versionCode3180／versionName8.0.78。已核查原始 smali、布局、浅深色资源、九宫格图像，不修改该目录；不将微信源码、资源位图、用户截图、联系人或聊天内容复制进仓库。仓库仅保留[合同签名、资源ID与文件SHA256](host-3180.json)。

重核命令：

```sh
python3 -B scripts/check_monet_host_contracts.py \
  --host-root /storage/emulated/0/Download/wechat8078_decoded \
  --record docs/evidence/monet-color/coverage/host-3180.json
```

## 已定位的漏染原因

1. **无效恢复预留**：旧 `apply` 不论控件是否改色都预留背景和全部潜在颜色属性；大量原本要保护的业务色文字、空容器和未染图片也消耗高水位。真正需要绘制的尾部控件可能因此被拒绝。
2. **开关不是CompoundButton**：`MMSwitchBtn`继承View，onDraw直接读取B／C／D给Paint着色；标准Switch／buttonTint API不会覆盖它。
3. **正文不是TextView**：`MMNeat7extView`继承独立NeatTextView，颜色由字段i状态表、m()刷新、o与wrapped TextView共同参与绘制，原TextView Hook只能覆盖其中一部分。
4. **图片与背景不同层**：聊天背景组件v2.A0既可能设置View背景，也可能给ChattingImageBGView设置ColorDrawable内容；只改 `View.background` 会漏掉真正可见画布。
5. **气泡是selector及九宫格**：文字布局v9／w7的`bkl`使用mh／o_，分别指向bzp／bzu九宫格，旧纯色形状过滤将其全部排除。任意NinePatch都染色也会误伤内容，因此需要确切资源身份。
6. **图标不是imageTint**：WeImageView使用自己的f颜色字段，TabIconView用m／n Paint的ColorFilter绘制原生位图；原imageTint无法覆盖。
7. **合法新增子树的队列爆发**：多个新增容器占满32根队列时旧逻辑丢弃尾部，页面恢复前会漏处理。本版合并为同窗口一次有限遍历，不提高队列上限。

## 本版实现

- 保留弱窗口身份与祖先保护，实际改色才申请颜色／背景恢复空间，普通记录元数据另行保守计费。原生记录按实际控件惰性创建。恢复成功释放对应费用，失败保留。4MiB、2048条、32根及框架总上限不提高。
- 绑定后明确处理自绘开关B关闭轨道／C开启轨道／D滑块；不Hook a(boolean)、setCheck、点击或动画，不调用状态监听。晚到setOffColor与setEnabled更新只保持显示。
- 绑定和setTextColor覆盖Neat状态表及wrapped TextView；链接、正文、Span和布局不变。对应气泡角色与实际背景检查保持可读性。
- WeImageView只改图标色，TabIconView仅改两个精确Paint滤镜；不改变原生位图、alpha切换、尺寸或红点。
- 严格按已核对的气泡底层NinePatch身份及聊天祖先识别，克隆、mutate后tint，保留尖角／拉伸／padding／状态；未知九宫格和媒体不染。安全纯色StateList按原状态逐项映射，模板不原地修改。
- 纯色聊天图像内容单独保存／比较恢复，位图不替换。与四页沉浸增加图像内容交接：在NativeImageSnapshot捕获前和持有时撤销莫奈暂存值，恢复后再排队。背景与系统栏原交接继续保持。
- ColorDrawable恢复和重绘不再只比较引用；宿主在原对象中改色，也识别为后写，不用旧快照覆盖。

## 精确目标、管理和共存

新增修改目标均使用实际微信主进程 ClassLoader，安装worker完成方法／字段解析，后续走FeatureContext原生API102：

| 新目标 | 实际合同及语义 |
| --- | --- |
| MMSwitchBtn.setOffColor(int):void | 实例；颜色参数映射、原生执行一次，记录最新宿主原色用于恢复。 |
| MMSwitchBtn.setEnabled(boolean):void | 原参数执行一次，再更新已有本代颜色；checked、enabled和业务监听语义保持。 |
| WeImageView.setIconColor(int):void | 实例；仅已绑定、合法窗口的已知主题原色，保留自定义业务色。 |
| NeatTextView.setTextColor(int):void | 实例；有界状态色、实际底色对比和递归写保护，原生调用一次。 |
| TabIconView.a(int,int,int,boolean):void | 原资源加载与业务先执行一次，再同步替换本代Paint滤镜；不改参数或位图。 |

新增成功观察 `com.tencent.mm.ui.chatting.component.v2.A0(int):void` 和 `com.tencent.mm.ui.MMActivity.setActionbarColor(int):void`：原生成功后仅将已知合法弱窗口排队，不在成功观察中更改宿主对象、不持有回调参数、不修改原生返回值。原有主标签setTo观察继续。

声明为19修改／28通用／3转交／3after／单任务／20480账本项／4MiB，session32。通用句柄正常25，保留已声明的有限余量；全部资源按功能分区。该预算增加只对应列出的实际新目标，缓存、队列及框架总上限不扩大。

核对既有所有者：新增的五个微信原生修改目标没有其他生产所有者；未占用沉浸的View.setBackgroundDrawable／setBackgroundColor，也不HookImageView.setImageBitmap／Canvas.draw／Resources全局读取。A0与setActionbarColor为原生成功观察，共用现有成功观察管理器；不扩修改白名单。原setTo观察已验证与沉浸双向独立。沉浸图像交接变化补其生产首聊／后台恢复及既有全部直接消费者回归，另以生产莫奈和交接协议验证两序启停；平台替身不算ART像素共存成功。

## 群聊分析截图收件人

新收件人列表逐行独立1dp描边、8dp间距、左侧最多两行名称、物理最右48dp原生CheckBox；整行可点。搜索隐藏不清选，最多9，取消关闭清空，重复点击发送只回执一次，父窗口／功能／报告代际失效后不发送。

保留当前群优先与原最多200群聊，追加最多200普通好友，总去重上限400。好友查询复用已核实rcontact类型、好友位／排除删除黑名单、verifyFlag、本人和系统号过滤；worker／账号代际校验保持，无头像加载。好友查询失败不抹掉已有群目标。实际发送和截图内容生成未改变。独立的新旧布局、来源SQL与行为证据见[收件人验证目录](../../analysis-recipients/validation.json)。

## 检查登记与真实边界

本轮原生合同、旧源码容量对照、新版完整莫奈生命周期／覆盖、SQL／收件人UI、项目与SDK／Compose和关联检查按实际命令／退出码保留日志，并在最终验证结果记录冻结输入。旧源码归档来自Git实际18999f8，不用另写算法模拟失败；旧对照编译成功后因真实行为断言失败。

本地编译执行真实core／runtime／app代码；JVM中的Android绘制、libxposed原生链、宿主数据库或发送边界均使用明确替身。实际微信、Android/R8、ART、细节像素、大字体／横屏触摸、服务端送达以及至少60分钟性能仍待用户验收。不能把“本地覆盖断言通过”写成所有未知控件已实机成功。

## 最终本地结果

最终1128项生产／验证源码及原生合同输入哈希一致，见[验证结果](validation.json)和[输入清单](final-inputs.json)。八项新版／格式／合同检查通过，实际旧源码容量对照按预期失败；原初轮记录保留，不把失败改写为通过。

| 检查 | 实际结果 |
| --- | --- |
| 提供的3180原生合同 | 6个实际smali合同、13个精确资源ID、selector和23项文件哈希核对通过；[原生日志](host-contracts-release.log)。 |
| 18999f8实际旧生产莫奈源码 | 编译成功；1161子项占满4194304字节、尾部未染、行为断言退出1；[旧对照](old-coverage-delivery.log)。 |
| 新版完整莫奈 | 19修改／3观察、24轮启停、22处安装失败回滚、预算拒绝／恢复、6组窗口及全部新增原生覆盖通过；[最终日志](monet-all-delivery.log)。同一1161子项场景占1195008字节、0拒绝、尾部已染；这是合成JVM输入的账本结果，不是Android堆测量。 |
| 项目静态／完整core | 生命周期、配置备份、边界守卫通过；[项目日志](project-delivery.log)。 |
| 截图收件人布局与行为 | 当前分析包／HostDirectory真实SDK定向编译及生产布局、搜索、多选、取消、失效／重复回执通过；[布局日志](analysis-layout-delivery.log)。旧实际分析源码的布局断言失败保留在[旧布局](../../analysis-recipients/old-layout.log)。 |
| 生产好友查询SQL | SQLite替身数据下好友／本人、备注、排除条件及200上限通过；[SQL日志](analysis-sql-delivery.log)。 |
| 真实共享观察管理器 | 两种安装／关闭顺序、原生一次、宿主异常、卸载失败额度保留与重试通过；[共享日志](tab-sharing-delivery.log)。 |
| 全量运行时SDK及既有沉浸关联 | 真实生产Java／Kotlin联合编译、既有直接消费者80轮组合、40轮后台恢复和20个冷首聊通过；[关联日志](runtime-sdk-delivery.log)。完整两套渲染器的真实微信联合像素仍待实机。 |
| 设置与页面Compose | 全部实际页面／路由及SettingsModel编译通过；[Compose日志](compose.log)。 |
| 最终编译与差异格式 | 最终全部core／runtime源码的SDK/API102联合编译及差异格式通过；[编译](runtime-sdk-delivery.log)、[格式](diff-verified.log)。 |

首轮共享测试仍硬编码旧版after=1，已改成实际after=3并保留全部共享／失败断言；初轮结果保留为[初轮记录](validation-initial.json)。

提交前按Android真实实现加强选择器复制测试，发现之前的替身错误地在所有实例共用同一ConstantState；加入AOSP的每实例状态、子项mutate行为后，未修生产代码的气泡断言确实失败，见[复制行为失败](selector-copy-before-fix.log)。最终不再凭选择器ConstantState地址识别，而从实际NinePatchState.mNinePatch获取仅用于身份判断的不可变九宫格对象，逐叶核对有限状态列表；不读取像素、不改底层资源、不在Hook内解码，也不新增全局资源Hook。安装worker只解析一次字段，未知Android字段布局退回安全状态匹配；不使用API29才公开的状态枚举，改用Android旧版已有的DrawableContainerState.getChildCount/getChild。原生agr壁纸遮罩与位图型WeImageView均有行为保护断言。

Android实现依据：[StateListDrawable](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android-15.0.0_r1/graphics/java/android/graphics/drawable/StateListDrawable.java)构造自己的StateListState；[DrawableContainer](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android-15.0.0_r1/graphics/java/android/graphics/drawable/DrawableContainer.java)为future子项调用mutate；[NinePatchDrawable](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android-15.0.0_r1/graphics/java/android/graphics/drawable/NinePatchDrawable.java)复制NinePatchState但保留mNinePatch对象。核对旧Android8.1亦为同样字段／复制语义。最终回归模拟这些实际差异，未知按压子项使整个选择器不染，关闭恢复底层原图及未染状态。先前只比ConstantState地址的实现和测试结果已被最终结果取代，不能当作实机证据。

## 实机复测清单

安装包含本次提交的1.0.87（96）并重启微信，先选明显的自定义基色、浅色配色及全部应用范围：

1. 「通知／朋友权限／聊天」的开关开关两种状态、禁用项、条目底色与标题栏；改变开关后业务结果仍正确。
2. 文字聊天收／发气泡与正文、聊天灰底、切页后复用行；照片／视频／头像／表情不被统一染色。
3. 设置自定义聊天图片，确认图片保留；分别先开莫奈／先开沉浸，同开时图片优先，两种关闭顺序均正确。
4. 浅／深模式、系统跟色、快速切四页、关闭恢复、24轮启停；运行日志不再重复reportLimit。
5. 群聊分析生成报告→截图→好友与群聊列表：独立描边、右框、搜索保选、9上限、取消重开与明确发送一次。

按用户授权两项统一中文提交推送，提交后只核对Git，不追踪CI。不运行Gradle、不构建本地APK、不操作手机。
