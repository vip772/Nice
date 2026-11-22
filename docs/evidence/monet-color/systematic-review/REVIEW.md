# 莫奈修复交付与全范围审查记录

基准：dev / 70862bb。开始时工作区干净，git fetch 后与 origin/dev 一致。
用户目标为微信全部页面及控件协调配色，并控制运行时成本。此次不得把静态清单数量或已有回归成功当作全范围覆盖证明。

## 固定清单及当前进度
1. 仓库现场、完整安装链及动态色机制：首轮完成。
2. 指定 APK 的页面、控件和绘制入口静态清单：首轮完成；已从 APK 资源表核对布局名称与有序元素标签。
3. 已定位缺陷的源码修复及定向编译/JVM 回归：本轮设置页即时返场着色、置顶分组可见前同步色板、并发遍历异常及有界队列压缩修复已完成；本地 SDK/API102 与 JVM 验证通过。
4. 全部候选自绘、嵌入页面及特殊容器逐项语义审查与修复：269 个候选均有部分语义记录；颜色来源、调用方和运行时可达性仍有未闭环项。
5. 源码交付：待本轮变更提交并核对远端 dev。
6. 用户已确认上一修复版实机验收成功；本轮新增修复仍需安装后复验，长期性能测量尚未完成。

第 4 项已对 269 个静态候选逐类记录初步绘制语义。仍有部分路径需要追踪调用方、颜色来源和运行时可达性，已将 `Lci2/b;` 的红色描边追溯至 Finder 信息流的诊断叠层。该叠层受配置控制，且仅挂载到 ViewGroup。其余静态发现的运行时可达性需对应页面实测。`canvas-disposition.json` 记录全部候选的绘制操作与适配处置。证据不足的绘制路径沿用宿主行为。

本轮实机前用户已确认与修复提交 `3768c0e` 对应的签名版本验收成功。随后反馈的设置页换色返场、入聊时置顶分组闪色及日志异常已按微信 3180 调用链完成源码修复和定向 JVM/SDK 验证；该新增修复版本尚未生成或安装，等待用户安装后复验。本轮不运行 Gradle、不构建本地 APK。

## 机制依据

Android 官方动态色文档：https://source.android.com/docs/core/display/dynamic-color 。Android 12+ 为三组强调色和两组中性色提供各13个亮度资源；应用应按用途分配颜色角色，而非给全部像素套统一滤镜。
Nice 的系统模式使用 Android 已生成的资源，不自行读取壁纸。自定义模式仍为项目独立 OKLCH 实现，并非 Google HCT；本轮没有宣称替换为官方算法。

## 指定输入和真实清单

指定输入 `/sdcard/Download/微信8078.apk`，SHA256 为 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。
DexSQL 直接读取该 APK，获得249909个类、2047个Activity派生类、296个Fragment派生类、3712个View派生类、126个Drawable派生类及2302个候选绘制/布局方法。平台类不在DEX内，清单生成沿已知 Android widget/drawable 边界终止。它是候选发现，不能保证发现原生库、网页、PAG及运行时下发页面中的全部元素。
已有解码目录 `/sdcard/Download/wechat8078_decoded` 有7267份布局，XML均解析成功；其 original/AndroidManifest.xml 与指定 APK 的二进制 Manifest 相同，但这不能单独证明全部解码资源未经修改。`layout-inputs.json` 保留解码输入哈希。`layout-tag-comparison.json` 记录资源表中的 7,188 个布局 ID 与 7,267 个布局变体。按资源名和有序元素标签比较，两边 7,267 项均匹配。此项比较的范围是布局结构，属性值与精确配置映射待核对。

复现静态清单：

```sh
python3 scripts/audit_monet_apk.py \
  --apk /sdcard/Download/微信8078.apk \
  --dexsql /root/.local/share/dexsql/v0.1.1/dexsql \
  --resources /sdcard/Download/wechat8078_decoded \
  --output docs/evidence/monet-color/systematic-review
```

`canvas-calls.tsv` 有 725 条静态调用记录，涉及 269 个类。`canvas-candidates.json` 按类列出 416 个去重后的被调用签名记录。`canvas-direct-complete.json` 从同一 APK 逐类解码并索引 516 个符合筛选条件的方法，包含绘制入口之外的辅助方法。`canvas-review.json` 当前记录 269 个已部分审查的类。已核实的路径包括系统栏填充、`SelectColorBar` 的调色样本及轮廓、`SubsamplingScaleImageView` 的整图和瓦片位图。调色样本及位图保留宿主用色和图像数据。另核实 `AddressView` 的状态化联系人文字、`SimpleLineChart` 的图表专用 Paint、`PhotoMaskView` 的媒体遮罩及 `PhotoTextView` 的编辑器颜色。直接解码摘要及方法哈希随条目保存。

`canvas-direct-final.log` 保留 `SelectColorBar` 超过 120 秒并以 1 退出的历史记录。最终重跑逐类处理并限制 DexSQL 为 2 个线程，`canvas-direct-complete.log` 记录退出 0。额外复现结果与最终索引逐字节一致，见 `canvas-index-repro.log`。725 条调用均可在对应的 271 个方法体索引中找到。早期 510 个方法的索引保留为历史。复现最终索引可执行：

```sh
python3 scripts/audit_monet_canvas.py \
  --apk /sdcard/Download/微信8078.apk \
  --dexsql /root/.local/share/dexsql/v0.1.1/dexsql \
  --candidates docs/evidence/monet-color/systematic-review/canvas-candidates.json \
  --output docs/evidence/monet-color/systematic-review/canvas-direct-complete.json
```
## 已修改的生产路径
- 导航区：`EdgeToEdgeWrapperLayout.dispatchDraw(Canvas)` 通过父类 Paint 绘制字段 `C`。莫奈观察精确的 `setNavigationBarBackgroundColor(int)`，结合底部与横屏两侧几何及 Paint 是否存在来判断绘制区域。关闭和沉浸交接执行比较恢复。

- 启动窗口：DexSQL确认 `WeChatSplashActivity` 继承 `SplashActivity`，由原生设置窗口背景和系统栏；另核实 `WeChatSplashFallbackActivity` 及父类。原生Splash主题lv引用cgq，解码资源显示其为渐变底层加居中位图。原准入规则只检查com.tencent.mm前缀，会接纳启动窗口。现在精确排除5个已查明启动类，避免普通页面染色逻辑改写启动展示。LauncherUI仍接入，不能以排除首页掩盖问题。
- 分组底层：`syncBackdropVisible(true)`原先只绑定owner，从未调用`setVisible(true)`；仓库全局搜索确认没有其他激活调用。现在每次同步把实际可见性传入owner，调用在owner中幂等返回。底层未就绪时，只在布局变化或render事件复位绑定尝试标志，禁止每帧重复反射。隐藏/关闭保持既有最后可见owner比较恢复；没有新增hook或资源额度。
- 色板层次：系统模式BACKGROUND和SURFACE原先读取同一资源，现在页面底色使用neutral1_50/1000，容器表面使用neutral1_10/900。自定义浅色同步调整为页面底色略深、容器略亮；深色保持底层暗、容器亮。色板生成不在滚动回调执行，角色数量和快照协议不变。

## 本地证据和限制

- `delivery-monet.log`、`delivery-monet_policy.log`、`delivery-monet_drawables.log`、`delivery-monet_host_contracts.log`、`delivery-pinned.log`、`delivery-integration.log` 均记录退出 0。宿主合同命令首次缺少 `--host-root`，退出 2，原记录保留在 `delivery-host-contract-invocation.log`。补齐解码目录参数后重跑通过。
- `delivery-integration-result.json` 记录 416 个生产 Java 源码、228 个生产 Kotlin 源码及 1,100 个前后哈希一致的输入。Android/R8、ART、真实像素、触摸、冷启动和长期性能待验收。
- 新导航观察限定微信 8.0.78（3180）主进程，由宿主类加载器解析 `com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout.setNavigationBarBackgroundColor(int):void`，经 `FeatureContext.after` 在宿主成功执行后回调。生产来源检索只发现莫奈注册此签名，关联共享目标的协作检查见 `sharing-final.log`。

- baseline-windows.log：实际旧生产70862bb在相同启动页回归失败（退出1，startup child被改色）。windows.log：当前生产相同回归通过（退出0）。这是JVM窗口替身，未证明真实启动页像素。
- monet-all.log：完整现有莫奈JVM回归退出0，包含1050组浅深色板、生命周期/开关/晚写/首帧/资料页等。
- performance.log：现有有界工作量/队列/隐藏滚动回归退出0，不能代替实机帧耗时、CPU、GC和长期内存测量。
- module-theme.log：共享色板、门控、alpha、对比度和配置传输回归退出0。
- drawables.log：生产Drawable SDK编译及12类JVM检查通过。
- `sdk-final.log`：416 个真实 Java 和 228 个 Kotlin 源码通过 SDK/API102 联合编译。`policy-final.log`、`drawables-final.log` 和 `contracts-final.log` 退出 0。
- `monet-acceptance.log`、`geometry-final.log` 和 `handoff-final.log`：通过导航区浅深色、零面积、左右横屏区域、图标标志、比较恢复及沉浸交接的 JVM 回归。
- `pinned-session-final.log`：分组安装/关闭回归退出 0。JVM 夹具调用生产 `GroupBarRuntime.Session` 的可见性同步方法，覆盖激活、隐藏、释放和连续 120 次稳定可见性同步。隔离命令设置 `NICE_PINNED_SKIP_MESSAGE_MENU=1`，跳过已有的消息菜单失败断言。真实宿主布局、触摸及绘制待验收。
- `integration-final.log` 和 `sharing-final.log`：沉浸安装、首聊、恢复协作以及五个精确共享目标的双向启停和失败回滚通过。验证范围是生产管理器和 JVM 替身。

已注册的修改目标仍为 31 个。成功观察由 12 增至 13，句柄预算由 48 增至 49。4 MiB、2048 弱记录及 32 根的额度保持。分组使用自己的 `setDrawColor` 入口，通过背景所有权交接与莫奈协作。

旧修复版六项定向命令退出 0，联合验证覆盖 416 个 Java 与 228 个 Kotlin 生产源码，1100 个输入前后相同。用户已确认旧修复版实机验收成功；本轮新增修复的 SDK/API102、莫奈 JVM 和置顶分组专项 JVM 回归退出 0。Android/R8 构建、ART、真实像素、触摸、冷启动及长期 CPU、GC、内存和帧耗时仍未测量；本轮新增修复等待安装后复验。
