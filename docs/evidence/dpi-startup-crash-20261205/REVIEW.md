# Dpi 调节启动退出修复审查

## 1. 现场、结果与授权
- 基准：`/root/Nice`，`dev@77506f424f9d4ca639f639554e08de0430a37954`，恢复时工作区／暂存区干净。已保全基准，不改 pl 或其他功能实现。
- 用户实机反馈：**1.0.138（147）调节后微信进不去、持续退出，验收失败**。上一版源码提交和本地成功日志仍是历史证据，不代表功能成功。
- 本轮版本：1.0.139（148）。①现场止损建议、②原生定位与源码修正、③允许的本地验证已完成3/4；④统一中文提交推送dev按用户接续授权执行，Git最终完成以固定备份 `git-close.txt` 的实际提交、联网远端同SHA和干净工作区为准。
- `git fetch origin dev` RC=0，远端仍为77506f4，没有待整合更新。未运行Gradle、不构建APK、不操作微信、不跟踪CI。只读采证没有启动／强停微信，没有修改模块配置、微信MMKV或系统DPI。

## 2. 已取得的证据及因果边界
详见 [设备摘要](DEVICE_EVIDENCE.md)；原始精准字段输出、SQL／JADX／Smali保留于固定备份。
1. Android16/API36、Nice1.0.138/147、微信8.0.78/3180；只读取的DPI配置为开启／500。设备物理基准首次查询为600。
2. 用户0主进程在06:39:48.029～06:39:55.596连续16条 `reason=1 (EXIT_SELF), status=0`，不是已取得Java异常或native信号崩溃堆栈。其他用户的旧LOW_MEMORY等不作本次归因。
3. 微信精确检查键 `screenResolution_density_dpi` 后的有效编码反复为 `02 d8 04`（600）和 `02 f4 03`（500）。仅提取必要字段，未归档完整用户配置、聊天、联系人或xlog。
4. 按DexSQL→JADX→Smali查证：`le5.j.updateConfiguration(Configuration,DisplayMetrics)` 调用密度管理器；`le5.f.l(Configuration,DisplayMetrics)` 从 `gk.u()` 取设备DPI，与保存值比较，不同则写新值并转到监听分支。`gk.u()`实际调用 `WindowManager.defaultDisplay.getMetrics`；监听 `re5.n.a()` 结束同UID其他非push进程并 `System.exit(0)`。JADX的f.l重构有警告，条件及跳转以Smali为准。
5. 77506f4将Display.getMetrics/getRealMetrics都改为目标DPI；这会使原生检查的设备输出在安装前后从600切为目标500，与已观察的持久键往返和EXIT_SELF对应；实际每次调用的阶段并未动态采集。**已定位并修正的是模块污染原生检查基准这一直接源码缺陷**。没有取得每次退出的进程内调用栈，不把静态链或本地夹具冒充该动态栈；新版能否稳定启动仍待实机。

### 原生目标定位
| 目标 | DexSQL file_id / method_idx | 实际DEX | 用途 |
| --- | --- | --- | --- |
| le5.f.l(Configuration,DisplayMetrics):void | 2 / 46878 | classes11.dex | 设备密度差值检查／监听分支 |
| com.tencent.mm.ui.gk.u():DisplayMetrics，static | 6 / 35199 | classes15.dex | Display设备输出 |
| re5.n.a():void | 14 / 55521 | classes7.dex | 退出监听 |
| le5.j.updateConfiguration(Configuration,DisplayMetrics):void | 5 / 48299 | classes14.dex | 检查调用者 |
| w9.c(Configuration,DisplayMetrics,boolean):void | 5 / 23474 | classes14.dex | 原始getter给小程序缓存赋值 |
file_id不按DEX数字顺序推算。输入仍为用户提供280614450B微信8078.apk；APK/DEX不提交仓库。

## 3. 修复、完整链与方法范围
- **删除**Display.getMetrics和getRealMetrics两个修改Hook，原生设备输出不再由DPI功能改写。不是拦截System.exit／killProcess，也不写微信检查键。
- `le5.f.d()`原生返回原始metrics的新建副本。它不再对普通调用全局转换，仅在原生 `w9.c` 同线程资源缓存更新作用域内转换该副本，满足小程序缓存赋值和DP换算；正常、异常及嵌套退出均在finally恢复原作用域。没有按调用栈扫描、类名猜测或计时。
- `le5.f.e/b`、框架资源、微信包装资源及小程序／代理资源的逻辑缩放保留。不会通过关闭核心缩放、改网页JS或增轮询掩盖启动问题。只依赖原生签名3180，没有备用猜测目标。
- 完整配置链仍为：DpiSettings → 统一schema/备份/Provider → 主HostRuntime／子DpiChildRuntime → 首份有效配置进程锁存 → FeatureRegistry → DpiFeature → DpiRuntime。11个精确显示进程、子进程仅DPI业务、DPI在底栏前安装、Nice主题52dp页面和120～960范围不变；两项配置和备份、默认关闭保持。无新权限／账户条件。
- 开启／修改／关闭／导入仍要求完整重启微信及所有子进程。卸载Hook不等于已采用资源热恢复。旧检查值若残留500，原生可能先校正并自行退出一次；本轮不修改它，也不声称设备已自然恢复。

### 当前14个修改目标
均通过FeatureContext.modify／RuntimeServices所有权管理；框架为boot声明，微信类经Application ClassLoader解析。安装前完整签名、返回／静态要求及7个getter去重数校验；缺失／冲突失败回滚。
| 声明与完整签名 | 数量 | 保留／变更语义 |
| --- | ---: | --- |
| Resources.getDisplayMetrics():DisplayMetrics；getConfiguration():Configuration | 2 | 原生成功后按需更新本资源 |
| le5.j.getDisplayMetrics():DisplayMetrics | 1 | 包装资源；Configuration继承去重 |
| com.tencent.mm.plugin.appbrand.widget.a.getDisplayMetrics():DisplayMetrics；getConfiguration():Configuration | 2 | 委派资源 |
| com.tencent.mm.plugin.appbrand.ui.w9.getDisplayMetrics():DisplayMetrics；getConfiguration():Configuration | 2 | 独立缓存 |
| le5.f.e():DisplayMetrics | 1 | 有效UI输出按需副本转换 |
| static le5.f.d():DisplayMetrics | 1 | **仅w9.c作用域**转换其新建副本，其他调用保持原始 |
| le5.f.b(Configuration):Configuration | 1 | 配置入参／结果按需副本 |
| xc1.f.a(DisplayMetrics,Configuration):DisplayMetrics | 1 | 代理UI输出 |
| ResourcesImpl.updateConfiguration(Configuration,DisplayMetrics,CompatibilityInfo):void | 1 | 原生资源参数副本 |
| Resources.updateConfiguration(Configuration,DisplayMetrics):void | 1 | 同上 |
| w9.c(Configuration,DisplayMetrics,boolean):void | 1 | 更新线程作用域及副本，不改变boolean |
除d外均实例方法。宿主至多一次执行、原生异常不吞；全部安装完成才armed，迟到和关闭回调检查代际。小程序线程局部标记不持有页面／资源，finally清除，无新线程、任务、日志或窗口扫描。

## 4. 预算、生命周期和独立性
[当前生产类核算](budget.txt)，申报不是RAM实测。
| 类别 | 修改前 | 本轮变化 | 修改后／上限 |
| --- | ---: | ---: | --- |
| 功能数 | 52 | 0 | 52／256 |
| 独占修改 | 469 | -2 | 467／4096 |
| 通用句柄 | 1227 | -2 | 1225／8192 |
| DPI单功能修改／句柄／资源会话槽 | 16／16／16 | 各-2 | 14／14／14 |
| owned／observe／taskSlots | 475／32／142 | 0 | 475／32／142；上限8192／4096／2048 |
| cacheEntries／cacheBytes | 22455／659456000B | 0 | 22455／65536；659456000／659488768B |
| capability／after／scoped | 59／242／6 | 0 | 59／242／6，各上限1024 |
所有旧功能申报、共享白名单、生成适配器额度、缓存上限不改，余32KiB不变。14个真实目标都仍需要；两个删除目标不再申报，不是削减缩放能力来过准入。失败卸载保留实际未清理句柄计费，旧代未清完不重装。
子控制器仍两普通／两keyed待办、底层drain1、最多一个按需控制线程（15秒空闲退出）、ResourceScope2和一个生命周期恢复登记；无新控制资源。ThreadLocal仅有界Boolean作用域／恢复值，不是缓存或业务线程。关闭／空闲不增唤醒。

- 同目标审查：[源码候选记录](target-owner-review.txt)与现有安装器／专用注册器核查，没有新增同目标受管理所有者；一般modify/observe/after/scoped冲突仲裁不变。测试把人为冲突目标改到仍安装的le5.f.e，避免保留已删除Display目标的错误测试前提。任意可信插件若另行修改相同目标仍拒绝，并不承诺任意脚本无副作用。
- 间接链：莫奈读取资源uiMode，底栏／悬浮／沉浸／头像／消息样式读取dp与字体；保留fontScale/uiMode/方向和像素，不写它们的配置、背景所有权、消息／账户／数据库／去重状态。新增直接依赖是宿主设备检查及小程序缓存；不更改公共共享适配器。
- 回归的80次双owner／两种关闭顺序是DPI真实安装器加monet_color名下独立目标，不是完整DPI＋莫奈同装像素测试。完整莫奈、底栏／沉浸原有安装器另跑当前源码检查；两者均不替代新版全部功能实机共存或性能验收。

## 5. 验证与失败记录
命令、RC及边界见 [VALIDATION.json](VALIDATION.json)，日志在logs。
- 改生产代码前，77506f4原实现配新Smali依据夹具，回归RC=1：`Display physical baseline must remain 600, not UI target`，保留原始失败日志。它证明旧源码污染输出，不是凭空模拟掉色顺序或声称取得ART栈。
- 新版本：6组允许的本地命令均RC=0。完整SDK/API102/Compose编译962生产输入、changed_inputs=[]，BuildConfig=1.0.139/148；项目检查在本轮版本元数据递增前执行，除元数据外生产输入相同。
- DPI：1188启动检查断言（设备600／UI120、500、960；空、600、旧500状态；真实变化仍触发监听；小程序一次DP转换／异常作用域恢复），1227真实安装器／管理器断言（14安装位置、13拒14容量、卸载债／重试、20代启停、11进程域、80双owner），222真实子控制器／配置连接／失败恢复断言。
- 平台、微信检查持久层及退出监听在JVM中是显式替身；夹具只实现已核实的设备密度条件，**不覆盖无关字体迁移／通话分支，不执行System.exit**。SDK编译也不验证真实AssetManager、Binder、ART、像素或触控。
- 项目、HostRuntime状态、完整莫奈、完整底栏/沉浸检查通过。上一版支付／余额／插件成功日志仅保留历史，本轮未重跑，不转记本轮通过。
- 1735项生产／测试／构建输入最终清单用于提交前一致性核验；SDK自身检测编译期间输入变化。差异格式、文档链接和最终输入比对在PRECOMMIT.json登记，不以哈希替代行为检查。

## 6. 交付与实机边界
本轮源码修正和允许本地检查完成；**新版实机启动／缩放0/1，待用户完整重启复测**。Android/R8、ART、真实11进程/Binder/权限、首帧/触控及至少60分钟同条件CPU／GC／内存／帧耗时均未通过，不能报整体100%或保证不再退出。
安装新版后由用户本人完整强停微信再打开，先确认能稳定进入，再验证保存500与关闭恢复、首页／聊天／浮窗／网页／支付／小程序及触控。若继续反复退出，停止重复启动并保留记录。没有助手代操作或已确认恢复的记录。
固定备份：`/storage/emulated/0/1-Nice备份/dpi-startup-crash-20261205/`，含基准、源码差异、逆向及脱敏设备字段；不归档聊天或完整用户配置。最终提交／远端／工作区证据在该目录git-close.txt，提交后不跟踪CI。
