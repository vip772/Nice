# Nice 1.0.96（105）：群员头衔设置页打开异常

基准 `dev/02659cd778218994251cec963ccdaee1894464ed`，初始工作区干净。用户反馈点击「功能 → 群聊功能 → 群员头衔」后回到微信设置，系统提示 Nice 异常停止并建议清除缓存。截图没有异常堆栈；本轮没有清缓存、重置配置或操作手机。

## 已确认的源码问题

打开链为：`MainActivity → NiceApp → FeaturesPage → Page → FeatureScreens.Content(member_title) → MemberTitlePage`。

- `FeaturesPage` 的普通功能路由进入共享 `Page(modifier)`，然后直接调用 `FeatureScreens.Content`；群聊卡片正确导航到 `MemberTitleSettings.ROUTE`，不是微信设置 Intent。
- `Components.Page` 根 Column 已使用 `fillMaxSize().verticalScroll(rememberScrollState())`，承担整个功能内容的纵向滚动。
- 旧 `MemberTitlePage` 根 Column 又执行没有最大高度限制的 `verticalScroll(rememberScrollState())`。外层滚动在纵向以无限高度测量内容，内层滚动随即触发 Compose 对无限最大高度的检查。这条生产路径与功能是否启用无关，进入页面就会发生；SDK／Compose 编译只能检查类型，不能发现这次测量期异常。

这是可由实际旧源码和对应 Foundation 约束检查复现的独立缺陷，能够解释 Nice 页面退出后露出之前微信页面的现象。没有用户设备的异常堆栈，不能把系统泛化的“清缓存”提示当作缓存损坏证据，也不宣称排除了所有其他设备问题。

## 修复与开销

只移除 `MemberTitlePage` 根上的重复纵向滚动及其两项 import，由现有 `Page` 统一负责滚动。内容、间距、三个名称草稿、八类颜色草稿、两个即时开关和保存事务保持原逻辑。版本为1.0.96／105。

没有增加 Hook、窗口、状态、监听、定时器或任务，没有更改宿主昵称／角色查询、数据库共享、FeatureContext 资源预算、十四项统一备份字段或业务生效条件；原有群员头衔的实机待验项目不因修复页面而自动转记成功。删除一份重复 ScrollState 和滚动布局节点，未通过增加线程或捕获并吞掉测量异常规避崩溃。

检查其他 `verticalScroll` 使用：颜色编辑器／莫奈基色编辑的滚动位于独立 AlertDialog 的有界窗口中，消息详情的局部名单有明确高度上限，选择／转发编辑器属于各自界面。它们不应作为本次重复页面滚动一并删除。功能分类首页的 LazyVerticalGrid 也有显式高度。

## 验证与交付

针对性检查位于 `scripts/check_member_title_page.py`，普通／搜索／已开启／直接路由都核对实际页面链；长页由外层滚动，独立颜色弹窗仍有自己的边界。实际旧生产源码使用同一回归检查作失败对照，不用手写旧页面替代 Git 中的生产实现。基础 source-only 守卫不依赖外部 Kotlin／Compose jar，接入现有项目检查入口；SDK 与 Compose 编译另行执行。

命令、返回码、日志和生产输入哈希见 [最终验证](final/validation.json)。实际使用 AndroidX Foundation 1.8.0 的 ScrollNode 和 CheckScrollableContainerConstraintsKt，AAR SHA256为`65baff71c77bda622a21202c9bbc7427568fe6ffaec89430dbf74ef37716da54`。从当前／旧Git源码核对实际路由、modifier链，并提取保存／取消／开关回调；子项长页尺寸和SettingsModel写入记录为明确JVM替身，没有运行Android窗口或完整Compose composition。

- 当前页面测量与设置回调、项目检查（含source-only守卫）、全app SDK／Compose编译三组均退出0。
- 实际旧提交02659cd使用同一夹具，分类／搜索／已开启／直接路由四条路径均由真实Foundation测量守卫抛出`IllegalStateException`，命令退出1；[旧版日志](final/old-page.log)保留明确调用栈，不将编译失败冒充复现。
- 模拟长页1120高／视口480高，真实外层ScrollState给出640滚动范围；独立颜色弹窗500／300的滚动范围为200。这些是约束回归输入，不能代替手机实际布局尺寸或触摸结果。
- 十一个草稿字段批量保存、ARGB／双渐变、颜色取消／确认、返回不保存／重进和两个独立开关回调通过。生产810项输入在各组检查间与期间哈希一致，最终检查驱动和夹具也纳入[交付输入](final/delivery-inputs.json)。

此前验证夹具首次探测遇到旧Kotlin编译器classpath及缺Parcelable／Collection声明，已通过使用现成正确Kotlin依赖和标准SDK／Collection修正；这些探测错误不计旧生产行为失败，最终日志对应实际Foundation断言。检查脚本证明的本地约束与回调行为和真实Android渲染、触摸及物理设备帧耗时分开记录。

源码交付清单：①定位路由与布局链；②最小修复及针对性回归；③允许的本地检查；④中文统一提交推送、远端dev同哈希、干净工作区与提交输入核对。实际结果在最终记录和回复中填写。

本版打开页面、窄屏／大字体滚动、弹窗触摸、保存重进及Android／R8均待用户实机复测；未运行Gradle或构建APK，未操作手机、清除缓存、读取高权限系统日志或追踪CI。
