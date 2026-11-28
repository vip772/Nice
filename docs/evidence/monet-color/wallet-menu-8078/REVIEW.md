# 微信 8.0.78 莫奈漏色：钱包、账单与首页长按菜单

基准：Nice `dev@0fd313a54a90220451734783188acb431873ce93`。分析输入为用户指定的 `微信8078.apk`（3180，SHA-256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`）。本记录是阶段证据，不是全界面验收或发布记录。

## 原生证据与当前处置

| 路径 | APK 和代码证据 | 状态 |
| --- | --- | --- |
| 首页会话普通长按菜单 | `s3.onItemLongClick` → `eu5.s0.g/n/p` → `kj5.f5` / `MMListPopupWindow`。`p(II)Z` 以 `Resources.getDrawable(I)` 读取 `0x7f0816c5`，并设置 PopupWindow 背景。解码资源 `cfs.9.png` 的浅色填充为 255、夜间为 44，黑色阴影以 alpha 区分。 | 现有九宫格规则遗漏该背景。仅在 `PopupWindow$PopupBackgroundView` 且原生模板身份相符时映射填充；保留阴影、alpha、padding 和原生后写。源码和 JVM 已验证，实际显示待验。 |
| 菜单其他分支 | `eu5.s0.p` 的 `D` 分支选择 `0x7f081794`（`cgi`，固定深灰填充）；`0x7f08136c`（`auo`）用于 `AbsListView.setSelector`，横向分支也用作条目背景。 | `cgi` 是否由此入口到达、前景和固定深色策略尚未核实；不套用 `cfs`。`auo` 不按九宫格处理。 |
| Kinda 原生支付宿主 | APK Manifest 及 DexSQL 确认主进程的 `KindaUseCaseHostActivity` 继承 `WalletBaseUI`，原准入只接受 `com.tencent.mm.`。 | 精确加入该类名，不放开整个 Kinda。原生后代走现有颜色机制，WebView 等独立内容仍隔离。 |
| Kinda 银行卡、职业选择 | DexSQL 定位 `KindaWrapBankEditActivity` / `KindaWrapProfessionActivity`。JADX 和 Smali 确认前者 `fetchData` 的 `access$001` 调用原生 `WalletBankCardSelectUI.fetchData()`，后者 `onPreferenceTreeClick` 读取原生 `Preference` 条目并发送结果。两者均在默认进程。 | 补两个精确 Activity 名；不改支付数据、事件、导航或点击。其他支付中转、加载窗口仍未按名称放行。 |
| 钱包首页 | `MallWalletUI.getLayoutId()` 为 `0x7f0e14e3`，根布局 `bww` 用 `#ededed/#111111`，均已在现有中性色策略内。`h7(Z)` 动态装配原生分区，`aj7` 是 pressed/default selector；`p2` 的点击依赖支付路由对象，不等同全部入口都走同一页面。 | 截图对应的宿主和最终背景写入仍未唯一定位；不把 Kinda 改动宣称为该截图已修复。 |
| 账单 | `FrLifeController.startWebViewUIPage` 中 `userroll/readtemplate` 被识别为账单，随后启动 `WebViewUI`；直接从 APK 用 `aapt2 dump xmltree` 确认该 Activity 声明 `android:process=":tools"`，`NiceEntry` 则仅安装 `com.tencent.mm` 主进程。APK 还声明原生 `WalletLedgerMainUI`，它继承 `WalletBaseUI`。 | 两种候选不能等同。没有截图对应的宿主身份，也没有远端正文的渲染证据。没有开启 `:tools` 注入、全局 WebView 脚本或修改支付页面内容。 |

本轮将解码目录的原始二进制 Manifest 与用户 APK 中的 Manifest 用 `cmp` 核对一致。解码清单统计 2097 个 Activity 声明，其中 2012 个属于主进程，38 个属于 `:tools`。这些是候选范围，并非实机可达性。历史 `systematic-review` 的 269 个 Canvas 候选也仍有语义、调用方或运行时可达性未闭环。仅靠 APK 无法证明覆盖由服务器下发的网页、小程序、自绘或按账号开关变化的界面。

## 生命周期与回归

未新增 Hook、任务、轮询或全局额度。保留 31 个修改目标、26 个成功观察及既有单任务槽，窗口与待处理根上限仍为 16 / 32，恢复账本仍为 4 MiB / 2048 弱视图。一个 `Templates` 最多多持有一份 `cfs` 模板状态，同源复用；已发布的应用和窗口模板最多 17 份引用，配置更新在既有单批刷新期间可与上一批短暂重叠。模板载入不在绘制扫描内，受原模板所有者生命周期约束；恢复账本额度不代表模板原生像素内存或整进程 RAM 的实测。

菜单仍使用既有 Drawable 颜色账本：改色副本撤去滤镜后保留原生补丁，不要求把旧 Drawable 实例装回去；宿主换上新背景时，不把旧副本写回来。三类 Kinda 窗口仅走已存在的生命周期和视图扫描机制，主进程、配置和 WebView 边界未变。

| 验证 | 结果 |
| --- | --- |
| `python3 scripts/check_monet.py --window-only` | 工作树返回 0；浅深菜单、三个原生宿主及 20 轮启停、撤色和后写恢复均通过。 |
| `python3 scripts/check_monet.py --window-only --production-revision 0fd313a` | 同一套夹具使用旧生产源码：三项 Kinda 与三项菜单场景出现 `AssertionError`，其他窗口场景通过。以 Java 日志为准。 |
| `python3 scripts/check_project.py` | 最终返回 0，含完整莫奈 JVM 回归、容量拒绝、失败回滚、迟到回调及现有前景交接回归。早期一次被工具限时中断；中间一次因测试误要求恢复同一对象身份而失败，已按现有颜色恢复契约重新验证。 |
| SDK36/API102 `javac --release 17` | 工作树莫奈生产 Java 和安装入口定向编译返回 0；其他源码使用已有 SDK 类输出，不等同于重建全项目。 |

原生代码和 JVM/SDK 结果不替代 Android/R8、ART、首屏像素或同条件长时间性能测量。本轮没有运行 Gradle、构建 APK 或操作微信。原始反编译与日志位于 `/tmp/nice-monet-wallet-menu-8078/`。

## 续查：用户实机确认的两个入口

- **钱包 `MallIndexUIv2`**：不是上一轮调查的 `MallWalletUI`。DexSQL、JADX 和 Smali 确认 `v7()` 将 `bw5`（`0x7f0e14c7`）挂为原生列表头；其中 `gyc`（`0x7f0a37a8`）使用圆角 `anm`（`0x7f08114d`），`j7()` 在关怀模式写入 `ann`（`0x7f08114e`）。两者不透明填充均为 `#2aae67`，原通用颜色策略不接管。现仅对该窗口、该 ID 和该填充的纯色圆角背景采用浅色 `PRIMARY`／深色 `PRIMARY_CONTAINER`，要求与白色的对比度至少为 4.5:1，复用现有视图背景账本。关怀模式逻辑、图片和按压资源不改，未增加 Hook、模板或预算。该修复只覆盖列表头卡片，整页像素仍需实机检查。
- **账单 `MMWebViewUI`**：用户已提供此 Activity；APK 中它虽继承 `WebViewUI`，Manifest 未给它指定 `:tools`，因此是默认主进程。Smali 核实 `onCreate(Bundle)` 调父类，父类 `o8()` 对原生外框设置资源背景，另对 XWeb 控件设置透明或底色。后者不等于网页正文 CSS。主进程可达不是网页适配成功；没有证据支持修改账单正文，未新增全局脚本、Hook 或进程注入。

本轮新证据仍在 `/tmp/nice-monet-wallet-menu-8078/`。钱包的浅深定向回归见 `mall-window.log`（原生形状不被修改、圆角和 padding 保留、对比度、同色异页不接管、关闭恢复），SDK 定向编译见 `sdk-mall-final.log`。`project-mall-final.log` 的完整莫奈回归通过，项目入口在 `check_home_scroll_title.py` 处被等待工具中断；从该项至最后一项按原顺序补跑并退出 0，见 `project-mall-tail.log`。这不是单次完整项目入口退出 0。

### 账单：日期选择与统计

用户进一步把漏色范围缩小到日期选择和「统计」的位置。`WebViewUI.getLayoutId()` Smali 返回 `0x7f0e1efe`（`d9p`）；原生布局及其包含的提示、进度和服务组件中未找到这两个入口。`initView()` 直接配置的原生文字菜单使用 `0x7f105088`（「意见反馈」），不是「统计」。现有证据将账单页上的两个入口指向 XWeb 内容层，但没有拿到对应网页控件的稳定标识和实际颜色来源。

DexSQL 另外定位到通用 `showDatePickerView`，JADX 与 `newjsapi.me.a(...)` 的 Smali 显示它可创建原生 picker 并调用 `Dialog.show()`。这个接口的存在不能证明该账单会调用它；账单上的日期入口和点击后出现的日期弹层要分开判断。证据位于 `webview-init.smali`、`JsDatePicker.java` 和 `js-date-picker.smali`。没有为此新增 Hook、全局脚本、强制深色或改写账单内容。

### 本轮补查：公开页面与原生容器

- 无登录请求 `https://wx.tenpay.com/userroll/readtemplate` 最终返回账单错误页（HTTP 200），其引用的公开 `user_transaction_list/style/weui.min.css` 只有通用 WeUI 规则，无法用它确定账单日期和统计的实际选择器。只读前台窗口类名时账单未在前台。未打开微信、登录、读取私有缓存或读取账单内容。
- `d9p` 把原生容器 `WebViewKeyboardLinearLayout` 放在 XWeb 外。DexSQL、JADX 和 Smali 确认它继承微信的 `KeyboardLinearLayout`，处理键盘尺寸，不负责网页渲染；实际 `MMWebView` 继承 `com.tencent.xweb.WebView`。原按名称包含 `WebView` 的规则会剪掉整个原生容器。现在只豁免精确原生容器类，保留其内部的 `MMWebView`、`LogoWebViewWrapper` 和其他独立内容边界。复用既有窗口准入、容量拒绝和关闭恢复；无新增 Hook、任务、缓存或配置。窗口专项和 SDK36/API102 定向编译通过，见 `window-web-chrome.log`、`sdk-web-chrome.log`。
- 以上原生外壳修复不等于网页日期选择、统计或日期弹层修复。页面仍缺实际结构、颜色来源和弹层归属证据；未注入全局网页样式，也未改账单业务。
- 最终工作树 `check_project.py` 单次完成并返回 0，见 `project-web-chrome.log`。旧 `0fd313a` 用同一套窗口夹具复现原生容器着色断言失败，见 `window-web-chrome-baseline.log`。直接从原 APK 资源表核对了 `anm`、`ann`、`cfs`（浅／深两个配置）和 `cgi` 的资源 ID。没有运行 Gradle、构建 APK 或进行实机显示验证。

下一步只复核日期、统计控件的绘制归属及稳定识别条件；若连日期弹层也漏色，单独确认弹层是否为原生 Dialog。只保留结构身份及颜色信息，不保留账单内容、截图或完整 URL。其他候选继续按真实可达性分类。用户后来明确授权先提交推送已有修复；本次是阶段交付，不代表账单网页或全界面排查完成，也不代表已通过实机验收。
