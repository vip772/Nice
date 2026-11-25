# 微信 3180 聊天返回区域未读角标：原生静态核查

本轮仅只读核查 APK、已有解码资源与 smali，并创建本目录证据。未修改生产代码，未操作手机，未运行 Gradle／APK 构建，未 git add／commit／push。基准为 dev / `aec157c5477cfc36166399b3dfad5eb7657f1274`；开始时已有生产与检查脚本修改，均保留。

## 精确目标

[资源片段](resources.txt)确认：`id/osp = 0x7f0a6ec8`（2131390152），是返回区域内独立 `TextView`，XML 初始 `GONE`。可点击父容器 `actionbar_up_indicator = 0x7f0a0158`，箭头 `a4p = 0x7f0a05f7`，备用返回文字 `fv = 0x7f0a010e`；这三者都不是未读角标。

`layout/ba = 0x7f0e0068`。聊天 `fg.I0(ViewGroup):View` 精确 inflate 该布局，并复用／移除已有父容器中的缓存根 `q`；`fg.F0():void` 的两条 ActionBar 路径均重建 `com.tencent.mm.ui.j`。本结论仅针对已验证的 `ba`，不泛化到 `bl` 或其他布局。

## 按要求的证据链

1. [DexSQL 查询和完整返回](dexsql-queries.txt)：从 `osp` 常量查到 `j.<init>(View)`；另有 `rg.getView(...)` 使用相同常量，该类不据此认作聊天标题栏。查明声明 DEX、字段、更新签名、直接调用者及 `e/u/s` 的全部访问。
2. [JADX 必要上下文](jadx-context-excerpts.txt)：定向导出并阅读 `j`、`fg`、`bh`、`ch` 和编辑模式 `a1`；仅保留必要行，标有完整类名及原生成文件行号。
3. [现成 smali 关键分支](smali-key-branches.txt)：核对精确资源绑定、整数与开关分支、异步调用、编辑进入／退出、布局复用。[直接从 APK 解码的 j.h](dexsql-j-h.smali)再次交叉确认关键更新方法。

## 绑定、更新与可见性

真实声明类 `Lcom/tencent/mm/ui/j;` 位于 `classes11.dex`。其 `public final e:Landroid/widget/TextView;` 仅在构造器中由 `findViewById(0x7f0a6ec8)` 绑定；`a` 绑定可点击返回父容器，`b` 绑定箭头，`c` 绑定备用返回文字。聊天 `fg.p` 持有该 `j`。

更新方法为实例 `public j.h(int):void`：

| 条件 | 原生行为 |
| --- | --- |
| `e == null` | 返回，无写入 |
| `count <= 0` | `e.setVisibility(GONE)`；不清零缓存 `s` |
| `count > 0 && u == true` | 先 `s=count`，再 `VISIBLE`，文字为十进制计数 |
| `count > 0 && u == false` | 仅 `s=count`，可见性与文字均保持当前值 |

构造初值为 `s=0, u=true`。直接调用 `j.h` 的方法有 `fg.a1()`、`bh.run()` 与 `BaseConversationUI.setUnread(int,boolean)`。

聊天更新链为：`fg.A()/A0()`、`hh.K0()` 或 `o9.a(e9)` → `fg.a1()`。其中 `EnterpriseConversationUI` 直接 `p.h(m)`；`LauncherUI / ConvBoxServiceConversationUI / ChattingUI` 经原生 200ms 调度执行 `ch.run()`，调用 `b41.g2.c(1)` 后交给 `bh.run()`，最终调用当时的 `fg.p.h(count)`；其余 Activity 直接隐藏 `p.e`。

还有绕过 `j.h` 的原生可见性写入：

- `fg.F0()` 检测 `key_record_msg_select=true` 后隐藏 `p.e`，并设置 `p.u=false`。
- `classes8.dex` 的 `chatting.component.a1.Z(long,String):void` 进入编辑模式时隐藏 `p.e`，设置 `u=false`。
- 同类 `c0():void` 退出编辑模式时设置 `u=true`；若 `e!=null && s>0`，直接显示并写入 `s`。

因此仅在分体布局持有期间隐藏精确 `osp` 叶节点，并保留返回父容器、箭头和点击链是有依据的。恢复时应尊重真实宿主最后可见性写入，不能一律 `VISIBLE`，不能改原生 `u/s`，也不能仅凭 `s>0` 推导恢复值。需要覆盖原生异步更新、多选退出直接显示，以及根复用／`j` 重绑后重新确认精确叶身份的路径。这是静态实现约束，不是本轮已实现或已实机验证的结果。

## 输入和执行结果

[输入哈希、工具与运行记录](provenance.json)绑定 APK SHA-256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。JADX 使用的既有 `classes8.dex`、`classes11.dex` 已分别与 APK 内对应条目 SHA-256 比较，两项一致。解码 XML 是单独提供的输入，已保存哈希；未宣称它与 APK 二进制资源逐字节等价。

- DexSQL 精确查询：退出 0；APK 直接 `j.h` smali 解码：退出 0。
- 首批 classes11 定向 JADX（j／fg／bh）：退出 0。
- 补读 ch／a1 首次使用 classes11：退出 2，ch 成功导出，a1 不在该 DEX。保留失败，不误记为完成；随后 DexSQL 确认 a1 在 classes8，定向补读退出 0。
- 两次证据收集均退出 0，DEX 哈希一致。第二次仅补齐已读关键片段，没有再次 JADX。
- 首次证据格式检查的 Python 断言失败：摘录空行编号后带空格；已仅去除编号后的尾空格，保留源码内容与原始行号。最终七文件集合／JSON／引用／尾空格检查和目录差异格式检查通过。
- 完整五类 JADX、目标清单、完整警告日志与临时收集脚本已经在核验所有实际绝对源／目标路径后移至临时目录；路径记录在 [provenance.json](provenance.json)，仓库仅保留本轮最小片段。

主代理另转述 f3 的独立只读核查：`j.e` 仅构造器一处 put；get 方法集合与本轮 DexSQL 相符；j／fg／a1 的 setAlpha／animate／alpha 查询为 0 行，未发现单独替换 osp 的证据。此 alpha 负结果不是本代理亲自执行的查询，不据此证明运行时绝无动画或替换。

## 缺失条件和验证边界

本轮完成目标 ID、声明／绑定类、主要更新与全部已查字段访问可见性分支的静态证据链。没有运行时视图身份／当前加载补丁、实际未读数时序、像素／触摸、ART Hook 或长期性能数据；不能将这些静态结果计作新版实机成功。未进一步解释 `b41.g2.c(1)` 的业务聚合规则，恢复方案也不应依赖自行重算未读数。未对 `rg.getView` 或其他布局推广隐藏策略。
