# 微信 8.0.78／3180 输入框选区菜单原生链核查

## 结论

已确认 APK 中可达的输入框编辑菜单实现为横向 `RecyclerView` + `PopupWindow`。`MMFlexEditText` 是 `FrameLayout` 适配器，默认持有 `MMCustomEditText` 与 `MMEditText` 两种后端，并把选择菜单配置委托到两者。接收 `android.widget.TextView` 的 `SelectableEditTextHelper`（`au5.s0`）创建 `au5.s` 操作菜单；接收 `CustomTextView` 的 `ut5.g` 创建另一组操作菜单。两条路线使用相同根／条目 layout，故修复共享的原生条目资源/已确认的颜色持有路径可覆盖对应菜单，不必改选择、复制或粘贴业务。此处确认的是 APK 的声明与可达链路，尚未取得截图现场实际后端对象身份。

APK 资源映射由并行核查补充：根菜单 `@layout/bon`（ID `0x7f0e136b`）的 LinearLayout 无背景，其中 `m8z` RecyclerView 使用圆角 `@drawable/fh`（fill `@android:color/black`，8dp）；条目 `@layout/boo`（ID `0x7f0e136c`）内 `TextView`（ID `0x7f0a48cc`）使用 `?android:selectableItemBackground`、白色文字、14sp。截图展示的浅色底与近白文字，与源码明确的黑底来源和白字声明构成低对比度路径；这证据说明应修复真实菜单的 surface/foreground 配对，但不单独证明某台设备现场仅由一个颜色写入造成。

## 已核实链路

1. `MMFlexEditText`：`classes3.dex`，descriptor `Lcom/tencent/mm/ui/widget/cedit/api/MMFlexEditText;`，父类 `FrameLayout`。JADX 还原的默认类名为 `edtCustomClass=com.tencent.mm.ui.widget.cedit.api.MMCustomEditText`、`edtSysClass=com.tencent.mm.ui.widget.MMEditText`。原生方法 `h(String,String,au5.a0,au5.w):void` 向 custom 与 system 两个 `st5.i` 后端转发；`getSelectHelper():au5.s0` 取活动后端 helper。
2. `au5.s0`：`classes14.dex`。构造路径给文本控件注册长按监听、`setCustomSelectionActionModeCallback` 和 insertion callback；`g():au5.s` 构造操作菜单，`p(au5.s):void` 调用菜单刷新／显示 `s.b()`。
3. `au5.s`：菜单所有者。构造时 inflate 根 layout `0x7f0e136b`，创建并持有 `PopupWindow(content,-2,-2,false)`，内含横向 `RecyclerView` `0x7f0a5bec`；行布局由 adapter inflate `0x7f0e136c`，行文本 View 为 `0x7f0a48cc`。在菜单显示前筛选动作、更新 adapter、重测量和定位；同一 PopupWindow 已显示则 `update(x,y,w,h)`，否则 `showAtLocation(textView,...)`。
4. `au5.o`／`au5.n`：条目 adapter／ViewHolder。adapter 绑定 `z.a` 文本和操作 tag；ViewHolder 对行 TextView 设置 14sp，没有代码内的 `setTextColor`，前景声明在行 layout/theme style。
5. `au5.m` → `au5.q`：条目点击读取 tag/action id。全选更新选区；剪切／复制通过 `ClipboardManager` 写原选择内容；粘贴调用原生 `TextView.onTextContextMenuItem(android.R.id.paste)`。通用系统菜单项仍按原生 `onTextContextMenuItem(id)` 执行，最后透传已注册回调。配色修改不需改这些行为。
6. `ut5.g(CustomTextView)`／`ut5.f`：`classes14.dex` 的另一条自定义文本后端菜单路径，同样 inflate `0x7f0e136b` 和行 layout `0x7f0e136c`，构造 PopupWindow；其条目 adapter 复用 `au5.z` 动作数据与 `au5.a0` 回调协议，并锚定 `CustomTextView` 更新/显示。该路径也应纳入共享资源回归。

## 精确资源与动作

- 根菜单 layout：`0x7f0e136b`；横向 RecyclerView：`0x7f0a5bec`；指示 ImageView：`0x7f0a17f8`。
- 菜单行 layout：`0x7f0e136c`；动作 TextView：`0x7f0a48cc`。
- 行间 decoration 的 `ColorDrawable` resource id：`0x7f060787`（不要误当根菜单背景或文字颜色）。
- Android action IDs：全选 `0x0102001f`、剪切 `0x01020020`、复制 `0x01020021`、粘贴 `0x01020022`。菜单包含可选微信扩展项。
- 原生窗口时序：创建时 inflate 并持有 PopupWindow；每次刷新 `au5.s.b()` 更新数据、测量和位置，已显示则 update，不在弹出时重新构造颜色；首次未显示才 `showAtLocation`。

## 工具、输入和边界

- 输入 APK：`/sdcard/Download/微信8078.apk`，版本 8.0.78（3180；此版本信息由委托请求提供，代理未另做 manifest 校验）。解包 DEX 目录 `/tmp/wechat8078_dex`；定向 smali 源 `/sdcard/Download/wechat8078_decoded/smali_classes3`、`smali_classes14`。
- 本次菜单使用的 `classes14.dex` 已单独与 APK ZIP 原 entry 做完整字节比较：两者均 14,338,836 B，`byte_equal=true`，SHA-256 均为 `7493167456db8f4560724fe7f8d9050d019d53b6cb105cfb6839e8e27088e225`。比较命令退出 0，独立记录 `classes14-origin.json`；不借用公告其他四个 DEX 的核验替代该项。
- DexSQL：`/usr/local/bin/dexsql`。先 `dexsql tables --input APK` 查表字段，再对 classes 查询已知 descriptor 和对 method_calls 查询精确方法／callee；成功的类与调用查询输出保存在 `dexsql-classes.txt`、`dexsql-files.txt`、`dexsql-targeted.txt`、`dexsql-calls.txt`。
- JADX：`/root/workspace/.apk-tools/jadx-1.5.6-o61rrh02/lib/jadx-1.5.6-all.jar`；用既有 `WechatSelectedDecompiler.java` 仅选择上述少数类，成功结果放 `jadx14/`、`jadx3/`。辅助输出目录均在 `/tmp/nice-edit-menu-native-20261201/`，不复制完整宿主源码进项目。
- Smali 交叉核对：`MMFlexEditText.smali` h 方法（1835–1865）、`au5/s0.smali`、`au5/s.smali` 构造和 `b()`、`au5/o.smali`、`au5/n.smali`、`au5/q.smali`、`ut5/g.smali`／`ut5/f.smali`，与 DexSQL 方法调用和 JADX 选类还原相符。
- 未检查或声称：真实设备弹窗截图对应的具体后端选择、每个微信主题 variant 的资源叠加结果、Android framework ripple 绘制及莫奈在实机上的准确写入顺序；不从图片推断这些根因。测试覆盖应包括 `au5.s` 与 `ut5.g` 共用 layout、浅/深/莫奈色面、前景配对及剪切／复制／粘贴行为不变。
