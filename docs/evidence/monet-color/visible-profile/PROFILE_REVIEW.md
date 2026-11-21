# 好友资料页顶部白底／底部灰底：独立 APK 核查

本子任务基准：`dev/c0dbde8ae686b94a9fc21b1c04f1d459f0d133ad`，Nice 1.0.94（103）。2026-11-21 仅只读生产源码和用户提供的微信 APK；本目录增加独立资源检查脚本及脱敏静态证据。未修改 `MonetServices` 或其他生产／测试源码，未提交推送。主代理的后续实现及 JVM 回归应独立登记。

## 结论

已确认一个直接吻合“头像昵称区白底、底部按钮下灰底”的生产覆盖缺口：**普通好友资料页的列表自身使用现有已核实双色九宫格 `ao1/ao2`，但配色准入仅认可「我」页的列表结构。** 同一张图同时承托上部白／夜灰与下部灰色，条目或头像周围的单层 shape 改色不能覆盖这个承托层。

这不是依据截图像素推断的唯一归因：子任务没有操作手机、采集实时层级或保留用户截图，静态 APK 与旧生产代码可证明该路径必被排除，实际可见区域及新版效果仍待实机验收。

## 原始身份与证据

- APK：用户给定微信 8.0.78 APK，SHA256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。
- `resources.arsc` SHA256 `77df5a62c87714aa3b24d41270208fa5cddee91215c018dce8bd538709901ad6`。
- `classes8.dex` SHA256 `3cac020aa6023c113acc6c0b8d6b916e1b2773534696228d7b9a9a9a657d74f4`，与既有资料页证据及 `/tmp/wechat8078_dex/classes8.dex` 一致。
- 本机已有 DexSQL 0.1.1，直接复用；资源表／二进制 XML 使用标准 Python 只读解析；PNG 使用 Java 17 标准图像库读取编码灰度样本，无新增依赖。
- [实际合同与方法摘要](native-contract.json)保存 APK／DEX／布局／旧生产文件身份、八个实际方法及独立图标滤镜方法的解码哈希与行数，不保存整类反编译代码。
- [资源别名、配置及主题属性](apk/resources.json)、[主布局 dpx](apk/r_p_dpx.xml.txt)、[头布局 a2l](apk/r_p_a2l.xml.txt)、[头部 shape b8k](apk/r_z_b8k.xml.txt)、[四张九宫格原始像素／透明度／npTc 摘要](apk/patch-pixels.json)。

### 实际页面与绑定链

1. `ContactInfoUI.getLayoutView():View` 加载 `0x7f0e054e`，实际条目 `r/p/dpx.xml`。
2. 资料页列表层级为：
   `ProfileDispatchTouchEventLayout/@0x7f0a49b4(jlw)` → `LinearLayout/@0x7f0a49b3(jlv)` → **无 ID RelativeLayout** → exact `com.tencent.mm.ui.widget.listview.PullDownListView/@android:id/list(0x0102000a)`。列表直接父层不是 FrameLayout。
3. `ContactInfoUI.x7():void` 在普通、非活动 Story 分支解析 `el.d(Context,0x7f0403fc)`，将结果设置给字段 `s:PullDownListView`。此属性为 `hg`。
4. 两组原生主题分别令 `hg` 指向 `0x7f08118c`（`ao1`）或 `0x7f08118d`（`ao2`）。`x7` 的其他分支及 `t7():void` 使用 `hf(0x7f0403fb)`，也会根据原生 Story 状态将列表背景清空。`hf` 对应 `anz/ao0`。
5. 头布局 `a2l` 根 `0x7f0a15f7` 的 `color/a9e(0x7f060b5d)` 实际为全透明，不是应一律覆盖的白色。下层 `ImageView/@0x7f0a14f4` 的 `drawable/b8k` 是带上圆角的普通 `shape`，填充 `color/c(0x7f06000c)`：默认白色、night `#191919`。该形状本身在既有 `MonetDrawableTheme` 的安全 GradientDrawable 范围内。真正头像为单独的 `AvatarPatTipImageView` 内容，不应改色。

### 四张实际图形的亮深色与透明边界

全部为 21×190 的编译九宫格，`npTc` 含 2 个 X 分割／2 个 Y 分割；以下行号是**源图编码行号，不是设备像素区域高度**，原生拉伸后需由九宫格分割决定显示。

| 资源 | 原生用途 | y=0..183（3864像素） | y=184..189（126像素） | 可否断言全图不透明 |
| --- | --- | --- | --- | --- |
| `0x7f08118a` / `anz` | `hf` 浅色系 | `#00000000` | `#ffededed` | 否 |
| `0x7f08118b` / `ao0` | `hf` 深色系 | `#00000000` | `#ff111111` | 否 |
| `0x7f08118c` / `ao1` | `hg` 浅色系 | `#ffffffff` | `#ffededed` | 是 |
| `0x7f08118d` / `ao2` | `hg` 深色系 | `#ff191919` | `#ff111111` | 是 |

Java `BufferedImage.getRGB()` 对灰度 PNG 会进行色彩空间转换（如编码 `0x19` 被表示为 sRGB `0x58`）；本次工具对 PNG color type 0/4 读取原始 Raster 灰度／alpha，避免误认原生颜色。最终摘要只保留修正后的编码值。现有 `storyFilter` 的 255→237、25→17 两组源端点与真实图一致，无须另改滤镜或解码运行时位图。

## 旧生产为何漏掉

对基准 Git 对象读取的实际源码做断言，而非凭当前可能被主代理修改的工作区推断：

- `loadStoryPatches()` 已登记 `118c/118d`，`loadTrustedBackgrounds()` 已登记 `118a/118b`。
- `backgroundChanges()` 对 `Role.BACKGROUND` 仅允许 `surfaces && isMeList(view)`；对 `storyPatches` 的 NinePatch 同样要求 `isMeList(view)`。
- `applyBackground()` 两条对应路径继续检查相同的 `isMeList`。
- `isMeList` 固定要求 `TouchableLayout` 父层及 `ProfileDispatchTouchEventLayout/@0x7f0a5403` 祖先；资料页真实根是 `0x7f0a49b4`，父层也不同，必然不匹配。
- 通用 `MonetDrawableTheme.kind` 有意将 NinePatch 留作不透明内容边界，不能替专用已核实图形规则补漏。扩大通用 Drawable 白名单将冒认头像／图片，不是必要修复。

## 最小修复建议

1. 只扩大**这四个已证明资源身份**的资料页适用范围：列表 ID 为 `android.R.id.list`、exact `PullDownListView`，复用既有弱窗口归属；结合 exact `ContactInfoUI` 归属或上述固定 `dpx` 祖先 ID／类型确认资料页。固定三层 `getParent` 足够，无须 `findViewById`、全树扫描、反射查找或新增 Hook。
2. 新资格同时用于 `backgroundChanges` 和 `applyBackground` 中 `118a/b` 的 BACKGROUND 路径及 `118c/d` 的双色路径，不能只补计划或只补应用。其他未核实 NinePatch 和外窗继续拒绝。
3. 复用现有 `storyFilter`、`Background` 比较恢复、整批准入与账本；不新建位图、不解码、不更改 `npTc`、边距、尺寸、alpha 或资源 ConstantState。无须扩 Hook／任务／队列／账本预算。
4. `ao1/ao2` 本身全不透明，可在其精确身份已证时提供前景所需的有效底色语义；但一个图形含 SURFACE／BACKGROUND 两种色，若以 SURFACE 作为可读性代表，必须同时证明前景对这两种实际底色的对比度。强制深色配色＋宿主浅色资源、强制浅色＋宿主夜间资源都要覆盖，否则背景变深后原黑字仍可能留下。
5. `anz/ao0` 的大段全透明不能被误当整片 `Role.BACKGROUND` 不透明底色。保持 `effectiveBackground` 的已知合成／unknown 保护，不能因增加资料页资格绕过 alpha；原生 Story 将背景设为 null 时不得注入承托底色而盖住内容。
6. `ContactInfoUI` 有 VAS 继承链，单靠 JVM 夹具中的 Activity exact class 并不能证明设备真实 Window owner 总为该类。应使用可证的固定页面结构补强／兼容已有合法归属，未知 owner 仍拒绝，不扩全局窗口推断。
7. `surfaces=false` 或 `text=false` 继续保留原背景规则；头像、照片、原生 Story 内容、自定义头衔颜色和透明度保持。背景前景交接不得清除资料页扩展或沉浸所有者的状态。

## 补充：发消息／音视频通话的标准链接蓝

主代理补强制浅深回归时提出动作前景可读性问题，本次继续只读核对同一 APK：

- `com.tencent.mm.plugin.profile.m0.Q(...)` 加载 `0x7f15005c`，即 [r/b/b8.xml](apk/actions/r_b_b8.xml.txt)。`contact_profile_send` 和 `contact_profile_voip` 均为 `ButtonPreference`，`icon_color`／`title_color` 同为 `color/fp(0x7f0603b4)` → `Link_100(0x7f060157)`：默认 `#ff576b95`、night `#ff7d90a9`。这些是原生操作色，不是用户昵称／头衔颜色。
- `ButtonPreference.C(ViewGroup):View` 实际加载 [r/p/c_e.xml](apk/actions/r_p_c_e.xml.txt)（`0x7f0e17c1`），而非其通用 F 字段 `15ac`。根为 `LinearLayout/@0x7f0a5ba2`，下一层无 ID `LinearLayout`，再下是 XML `ImageView/@0x7f0a38f8` 与 `TextView/@0x7f0a6943`。`m0.Q` 仅把 send 的根重标为 `0x7f0a15fa`。默认根 ID 是同类原生按钮共用，**不是 voip 独有**，也用于打招呼／加好友／接受等操作。
- `ButtonPreference.B(View)` 将字段 N 写入标题 `TextView.setTextColor(int)`；图形来自 raw `profile_chat_icon(0x7f110a55)`／`phone_video_regular(0x7f110a19)`，字段 M 经 `com.tencent.mm.ui.zk.f(Drawable,int)` 给图形改色。
- `zk.f` 实际声明在同 APK `classes6.dex`，将 RGB 补满 alpha 后构造 `PorterDuffColorFilter(color,SRC_ATOP)`，对 `drawable.mutate()` 调用 `setColorFilter`，再把原颜色 alpha 写入 `drawable.setAlpha`。没有已证的自定义 Paint 颜色字段；不能把 Preference.M 当 Drawable 的颜色字段。
- 本机 SDK36 的 `PorterDuffColorFilter` 无 public `getColor/getMode`，`Drawable` 有 public `getColorFilter/getAlpha/setColorFilter`。如需读取过滤器真实颜色，必须在 worker 预解析经验证的反射访问器，失败关闭该窄能力；不能为了图标颜色在高频回调反复反射，也不能把图标标题色当用户当前图标色猜测。
- 最小文字修复可只在已核实资料页列表内、上述原生动作两层结构及精确标题 ID、实际标准链接蓝时使用 `Use.LINK`，保留自定义色／其他页面。不改全局 `MonetColorPolicy` 的蓝色文字规则。
- 图标是带显式 ColorFilter 的宿主 SVG；仅设置 `ImageView.imageTintList` 尚未证明能覆盖已有显式滤镜。若补图标，应精确到同一动作结构及可读出的原生 SRC_ATOP 标准蓝过滤器，比较保存／恢复实际 ColorFilter 和 alpha；未知图形、非标准／用户颜色、后写过滤器和图片继续保持。不以 Android VectorDrawable 夹具冒充 SVG 真实验证。

资源与颜色配置见 [actions/resources.json](apk/actions/resources.json)；方法身份及摘要见 [native-contract.json](native-contract.json)。生产是否纳入上述文字／图标适配，由主代理实现与回归记录决定，本审查本身不声明已修复。

## 针对性回归方案

主代理可在现有莫奈生产安装器夹具中新增场景，不需另建全功能排列组合：

- 用同一新断言运行实际 `c0dbde8` 生产源码：资料页 `ao1/ao2` 颜色映射应失败，修复后通过；明确平台 Drawable／Window／绘制调度仍为替身。
- 四种宿主源图分别测试目标浅／深配色；`ao1/ao2` 上下两端精确映射、alpha不变、九宫格／ConstantState／padding不变。
- 资料页头形状圆角／描边不变，头像 BitmapDrawable 身份／像素／density 不变；未知 NinePatch、同 ID 的其他页面、外窗／失效 owner 为负对照。
- 原生 `hg→hf→null→hg`、原地／替换后写、关闭／重开至少20轮；不替透明层补不透明背景，比较恢复不覆盖宿主或其他所有者后写。
- 强制浅深、禁用背景／文字、调色更新后的文字前景；opaque 双色背景上的 `ON_SURFACE`／`ON_SURFACE_VARIANT` 分别对 SURFACE 和 BACKGROUND 校验实际所需对比度，unknown 底色保留保护。
- 与四页沉浸、资料页扩展两种开启／关闭顺序、额度拒绝／异常恢复／迟到回调；维持现有31修改／11after及4MiB／2048弱视图／32根限制。
- 不增加稳定帧扫描、调色解析、位图读取和每事件任务；前后夹具统计现有扫描／回调／账本上界。设备首帧、真实像素、ART／R8、滚动及至少60分钟帧时／CPU／分配／GC／内存仍为待验收。

## 本子任务验证

[静态合同验证器](verify_profile_contracts.py)直接核对同一 APK／DEX、两组主题别名、四张图像 alpha、三份布局和旧生产准入条件，已输出 `PASS`。它不宣称生产修复或实机已通过。

复现命令及返回码见 [profile-validation.json](profile-validation.json)。初次尝试把 DexSQL 的 `--method` 与 `--class` 同时使用，被工具按互斥参数拒绝（退出2）；随后拆成独立只读查询，未改变断言。所有整段临时方法体已压缩为哈希和摘要。未运行 Gradle、构建 APK、操作手机或追踪 CI。
