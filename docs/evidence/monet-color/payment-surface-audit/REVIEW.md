# Nice 1.0.110（119）：支付键盘、动态适配器与子窗口取色审计

## 结论与范围

本轮基于仓库基线 `fc95f8e2cad1676928bd2b51a0c9e1c487bf1521`，继续用户报告的莫奈首次聊天面板、红包／转账金额输入及确认/子窗口面板漏色审计。只修改 Nice 源码；不操作手机、不构建 APK、不运行 Gradle、不追踪 CI。

已定位并修复两个具体运行时触发缺口：

1. 非聊天页面 `RecyclerView`／`AdapterView` 的缓存行可通过 `ViewGroup.attachViewToParent` 直接重新挂载，绕过 `onViewAdded`；原实现只为聊天列表／聊天面板处理该入口，钱包、支付等普通 adapter 行可能没有新着色队列信号。
2. 微信 8.0.78 的 `WcPayKeyboard` 自身是普通 View 子树，但其初始化／显隐控制会在组件隐藏期间创建或重用键盘。初次窗口扫描会跳过不可见树，原先没有针对该组件的成功显隐边界观察；键盘显示后可能缺少及时队列信号。

未把这些结论扩展成“所有四级页面均已逐个覆盖”或“设备像素已证明”。系统化处理依赖已登记宿主 Activity／独立 Window 的通用窗口所有权和有界可见子树遍历；下文列出已用 DEX 核验的支付页面族和仍待实机确认的边界。

## 微信 APK / DexSQL 证据

- 输入 APK：`/storage/emulated/0/Download/微信8078.apk`。用户指定的 `/sdcard/Download/微信.apk` 在本机不存在，使用同版本现有文件；`apk_reverse_inspect` 确认包名 `com.tencent.mm`、版本 `8.0.78`／`3180`。SHA-256：`41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。
- DEX 查询均只读，DexSQL 版本位于 `/root/.local/share/dexsql/v0.1.1/dexsql`；APK 文件 ID `4` 对应 `classes13.dex`。
- 查询 `classes` 得到 34 个 `com.tencent.mm.plugin.luckymoney.*UI` 类；红包、钱包、汇款筛选得到 87 个 UI 类；全 APK 有 67 个不同调用类引用 `WcPayKeyboard`。
- `LuckyMoneyPrepareUI.getLayoutId()I` 返回 `0x7f0e1494`（资源映射 `res/layout/bv5`）；该页面包含 `LuckyMoneyNumInputView` 与 `LuckyMoneyMoneyInputView`。`LuckyMoneyNewPrepareUI` 也调用同一 `WcPayKeyboard`。
- `WcPayKeyboard.k()V` 对 `0x7f0e1ee4`／`0x7f0e1ee6`（布局 `d96`／`d98`）执行 `inflate(layout, this, true)`；键盘根 `keyboard_base`（ID `0x7f0a3d61`）为键盘 View 树的一部分，页面还绑定数字键、删除键和动作键。`WcPayKeyboard.u()V`、`v()V` 分别是 `showNormalStWcKb()` 与 `showSingleActionStWcKb()` 的入口，成功路径最终使键盘可见；其键盘显示属于窗口内 View 树，不是操作系统输入法窗口。
- DexSQL 的 `method_calls` 将键盘连接到红包 `LuckyMoneyPrepareUI`／`LuckyMoneyNewPrepareUI`、转账 `RemittanceBaseUI`／`RemittanceNewBaseUI`／`RemittanceBusiUI`／`MobileRemittanceUI`、AA 汇款、零钱存取 `WalletBalanceFetchUI`／`WalletBalanceSaveUI` 等宿主类。红包准备／详情、remittance 和 balance 路径均处在对应微信 Activity 或由 Activity token 归属的窗口内。
- 红包提交入口 `LuckyMoneyPrepareUI.s7(I)V` 读取数量与金额并进入原有提交／进度流；旧红包页面还使用 Dialog。这里不将 DEX 中任一日志标签或 Dialog 直接等同于用户截图里的“确认发送面板”。面板根是否首帧着色仍需设备复测。

复查可用命令示例：

```sh
/root/.local/share/dexsql/v0.1.1/dexsql query -i /storage/emulated/0/Download/微信8078.apk \
  -s "SELECT descriptor,superclass_descriptor FROM classes WHERE descriptor LIKE '%plugin/luckymoney/%' AND descriptor LIKE '%UI;' ORDER BY descriptor"
/root/.local/share/dexsql/v0.1.1/dexsql decode -i /storage/emulated/0/Download/微信8078.apk --file-id 4 \
  --method 'Lcom/tencent/mm/wallet_core/keyboard/WcPayKeyboard;->u()V'
```

## 实现

- 在既有、由 `FeatureContext` 管理的 `ViewGroup.attachViewToParent(View,int,LayoutParams):void` 修改包装中，识别普通 `RecyclerView`／`AdapterView` 父容器。遍历已登记且可见的窗口时，为每个窗口最多记 64 个弱父容器引用，并在窗口注销／功能清理时仅清除仍指向本所有者的 tag。
- 直接挂回时优先使用弱 owner tag，只有 tag 不可用且 child 已附着、父容器可见、child 非 foreign 时才回退到已注册窗口查找；避免 detached／foreign 高频路径进行窗口查找。该回退保证 64 项索引容量满时不静默漏掉显示行。对索引满额后未登记的溢出父容器，不再重复扫描 64 项记录；每次有效直挂仅按已登记窗口回查归属，再提交至有界单任务绘制队列。384 可见候选与原 4MiB颜色账本不变，不做全局无条件 root 搜索、不增加轮询。
- 对精确 3180 类 `com.tencent.mm.wallet_core.keyboard.WcPayKeyboard` 的 `u()V` 和 `v()V` 安装两个由 `FeatureContext` 管理的成功观察。仅在原调用成功后，且键盘 View 已附着并实际显示、窗口仍已登记、节点非 foreign 时，将键盘子树交给已有队列。宿主仍执行一次，异常仍原样传播；不延时重刷、不轮询、不扩大每帧绘制预算。
- 更新 `FeatureBudget`：31 修改 Hook 不变；成功观察从 21 增至 23；通用句柄预算 55 增至 57；会话资源槽由 57 增至 59，以覆盖实际预算句柄和既有 cache／task owner。单任务槽、20,480 项／4MiB账本、2048弱视图、32共用根、384候选、48层／4096遍历不变。
- 版本递增至 Nice `1.0.110`（versionCode `119`）。

## 本轮实现说明
- `RecyclerView` 由类名沿 superclass 检测，不引入 AndroidX 生产依赖；类型层级解析以 `ClassValue` 缓存，避免全局 `attachViewToParent` 高频回调反复反射遍历类链。回归覆盖直接 RecyclerView、继承子类与 AdapterView。
- 支付键盘成功观察仅在 `surfaces || accents || text || bubbles` 至少一项开启时注册，与聊天面板绘制消费者的开关门控一致；系统栏单独开启不会额外安装键盘 observer。精确宿主类／方法缺失时由拥有该功能的启用代次回滚。


新增 JVM 场景使用仓库实际 `MonetServices` 生产源码和显式 Android／微信替身，不代表 ART、微信原生方法或截图像素：

- `RecyclerView` 与其子类、`AdapterView` 的 direct-attach 回收行：首帧队列、背景与文字着色、关闭比较恢复、弱 owner tag 清理。
- 65 个 adapter 父容器验证 64 项弱索引上限；第 65 个父容器无 tag 时仍能在真实直挂后通过注册窗口 fallback 着色，并在关闭时恢复。
- 独立子窗口中的键盘先隐藏，再分别调用 normal／single-action 显示入口；断言键盘与文字在后续窗口绘制前着色，移除该窗口时仅恢复自身颜色。
- 完整 `python3 scripts/check_monet.py` 默认全量脚本以工作树生产源码运行，exit 0；包括 31 modifiers／23 successful observers、全部可见窗口／配置／安装回滚与资源回收场景，新加 adapter、键盘与索引溢出回归均 PASS。JVM 场景只验证替身队列和显示列表输入顺序，不是 ART 或像素证据。
- 当前工作树的 `python3 scripts/check_monet.py --scene-boundary windows` exit 0；旧生产基准 `--production-revision fc95f8e2cad1676928bd2b51a0c9e1c487bf1521 --scene-boundary windows` exit 1，首个定向反例为 RecyclerView／AdapterView 新直挂行未能在首次显示前着色；这证明该基准缺少本次适配器触发，不代表键盘旧版场景也已单独做基准失败对照。
- `python3 scripts/check_monet_integration.py --deps /tmp/nice-monet-sdkdeps-110 --work /tmp/nice-monet-integration-110-release` exit 0：当前工作树生产 Java/Kotlin SDK36、Xposed API102 直接编译，既有沉浸消费者、API102 managed-hook 分享、关闭顺序及资源释放回归通过。纯 SDK/JVM 联合检查；未运行 Gradle、未构建 APK。
- `python3 scripts/check_monet_policy.py` 与 `python3 scripts/check_monet_drawables.py` 均 exit 0；验证生产颜色策略及 Android SDK Drawable 签名/JVM Drawable 场景，不代表 ART 像素。
- `git diff --check` 通过。尝试对 8.0.78 APK 做只读完整 apktool 解包时在 5 分钟上限内仅到 `classes11.dex` 且未完成；因此没有运行 `check_monet_host_contracts.py` 全量 host-root 验证。目标键盘与支付调用链按前述 DexSQL 记录核对，不能把未完成的全APK解包说成完整宿主合同复核。

## 尚未验收 / 明确边界

- 新版尚无用户实机结果：微信重启首次进聊天表情／加号面板、红包与转账金额键盘、实际确认发送 UI、钱包多级页面、弹窗反复开合和首帧色彩均待复测。
- JVM 替身只能证明队列／owner／恢复的预期逻辑；不证明真实 WindowManager 类型、微信 R8 后方法可拦截性、ART 执行顺序、真实颜色候选或像素表现。
- 未逐一为所有 87 个钱包/汇款 Activity 手工枚举其每个布局；这些 Activity 的共同覆盖来自已核实的 Activity／Window 注册和有界子树扫描机制。未知自绘画布、Surface／Texture、WebView／小程序与无法证明 token 所属的外部应用窗口仍按既有保护边界跳过。
- 实机 ART/R8、真实像素、冷启动／首帧时序及长期滚动性能必须由用户安装 1.0.110 后验收；源码/JVM通过不代表整体功能已实机完成。
