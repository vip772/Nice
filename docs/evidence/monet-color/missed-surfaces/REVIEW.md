# 微信 3180：「我」页底纹与普通聊天气泡漏染修复

基准：Nice `dev` 的 `60f38be`。本次只读核对微信 8.0.78（3180）apktool 反编译树；不将宿主源码、图片或用户截图放入仓库。

## 逆向定位

- 「我」页：`MoreTabUI.getLayoutView()` 加载 `0x7f0e1646`（`dvi`）。布局是 `ProfileDispatchTouchEventLayout/l2w` → `TouchableLayout` → `PullDownListView/@android:id/list`。`MoreTabUI.onActivityCreated(Bundle)` 用 `el.d(Context, 0x7f0403fb)` 将 `hf` 解析为 Drawable，设到列表自身。两个宿主主题分别指向 `anz`/`ao0`（`0x7f08118a`/`0x7f08118b`），是上部透明、下部原生灰色的九宫格，不是之前已适配的条目背景。根或条目改色不会改到这一层。
- 普通气泡：`ja.H` 和 `go.H` 对应 `v9/w7`，正文 `bkl` 是 `MMNeat7extView`。原本的 `mh/o_` 选择器仍可使用；`kb.b`/`to.b` 的重绑还会写 `bzq/bzw`（`0x7f080461`/`0x7f080497`）。此外 `kt` 注册的类型 1 路径 `hn5.r0.g0`/`hn5.s0.k0` 将正文背景换成 `czs/d0a`（`0x7f0804c8`/`0x7f080546`），两者都是 4dp 圆角矩形；入站浅/深为 `ffffffff/ff2c2c2c`，出站为 `ff95ec69/ff3eb575`。旧规则不能将这条路径一致识别为独立的收、发气泡。Android 在 XML 中用 `getDimensionPixelSize` 加载圆角，匹配时必须按整数像素计算。

## 修复边界

- 「我」页仅对精确列表层级与已验证的两张 NinePatch 应用背景角色，保留透明区域、伸缩和内边距。四页沉浸借用列表时不改图；即使沉浸先装载图片也保留交接绑定，恢复后再着色。
- 普通文字只在聊天子树的 `MMNeat7extView/bkl` 上识别对应的圆角纯色形状和浅深颜色；克隆原形状并按收发配对正文颜色。九宫格路径继续要求已验证的底图身份，并补录两个实际重绑资源。除补齐对应资源外不扩展媒体或转账卡片范围。关闭比较恢复宿主最近一次背景。
- 原有预绘制队列和背景 setter 成功观察保持不变，不新增 Hook、帧轮询、共享白名单、配置字段或恢复预算。额外四个已核对的 NinePatch 仅在现有加载阶段预取，按固定规模保存资源状态，避免 Android 弱缓存被回收后破坏身份匹配；渲染时不重新加载资源。

## 验证与复测

- 使用同一新增夹具，`check_monet.py --production-revision 60f38be --missed-surface me/chat` 各自编译后按预期失败，分别卡在列表九宫格着色和入站普通气泡角色。新版完整 `check_monet.py` 通过：20 轮「我」页浅深与双向交接、聊天浅深和非整数密度、重绑/恢复、媒体排除，以及已有生命周期、账本和首绘回归。
- `check_monet_tab_sharing.py` 通过共享 setter 与标签的双向启停、失败隔离；Android SDK 36 定向 Java 17 编译、项目静态及生命周期检查 `check_project.py`、既有 `check_monet_host_contracts.py` 均通过。另对本轮新增的 10 个宿主资源 ID、列表层级、主题映射、浅深色值、4dp 圆角、两个普通文本绑定方法做了只读断言，全部通过。这些不是 ART、像素或设备帧率测试。
- 实机验收：使用含本提交的新 APK 重启微信，确认「我」页底部留白、普通收发文字气泡；再切到深色，并分别关闭气泡或与四页沉浸同开。转账卡片、图片和壁纸不是此次补染目标。未本地运行 Gradle、构建 APK 或操控手机。
