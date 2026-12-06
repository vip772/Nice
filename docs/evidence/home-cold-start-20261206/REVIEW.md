# 首页扩展及四页沉浸冷接管修复审查（2026-12-06）

## 1. 任务现场、状态和授权

- 用户反馈：更新 Nice 或重启微信后首次进入，首页扩展缺失、通讯录沉浸异常，进入「我 → 设置」再返回才恢复。用户说“加入 DPI 的版本之后”是调查时间范围，不是根因判断，具体首次异常版本不记得。
- 仓库 `/root/Nice`，`dev`，起始提交 `70f601ebb466d0404bc27c6b7a0b99977457011c`。起始工作区、暂存区干净；最后核对远端时仍同提交、差异0/0。本轮修改均保留，未重置其他工作。
- 固定清单：①现场及原生链核查、②最小源码修正和历史对比、③允许的本地关联验证已完成3/4；④以包含本记录的统一中文提交、实际远端同SHA、干净工作区和固定备份回执闭环后计**源码交付4/4**。设备两项修复验收仍为0/2，不能与源码清单混算。
- 用户已授权完成后提交推送，并要求持续推进；版本保持 **1.0.139（148）**，不运行Gradle、不构建本地APK、不操作微信、不追踪CI。
- 上轮「新加群免打扰」已收到用户明确“验收成功”，只登记基本手动1/1，不转记本轮显示修复或量化性能成功。

## 2. 已定位的两个源码缺口

### 2.1 首页扩展安装晚于首轮生命周期时漏接管已有列表

完整链为 `ConfigStore → 配置通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → HomeExtensionFeature → HomeServices.start → HomeExtensionRuntime.install/attachVisibleLists`。

原代码先注册生命周期和列表观察，最后仅 `main.post { next.attachVisibleLists() }`。该扫描依赖本代 `currentActivity()`；若原生 Launcher 已resume、ConversationListView已attach并setAdapter，Application不会重放旧事件，owner没有当前Activity，首次扫描直接返回。下一次进入设置返回触发resume后才有Activity并补挂，是明确可达的源码漏接管链。

修正：安装时在宿主ClassLoader定位并验证静态 `LauncherUI.getInstance():LauncherUI`，在**原有一次**受管理main任务中读取当前原生Launcher，核验非finishing/destroyed及同Application，再复用 `resumed()` 的原路径。原生实例未就绪则不虚构Activity，后续真实生命周期与列表观察继续接管。反射查找不在高频回调执行；不增加轮询、延时重刷、Hook或全局Activity强引用。

### 2.2 沉浸把缓存聊天Fragment优先当成首页页根

原 `currentFragment()` 先调用 `LauncherUI.getCurrentFragmet()`，类名含chatting就提前返回，未读首页当前tab。微信3180的该方法可能返回 `NewChattingTabUI.o` 保存的聊天对象；它不等价于首页当前tab。

当 `resolveTarget()` 已判断当前首页slot为通讯录、但上述方法返回缓存聊天对象时，`applyLauncherBackground()` 的页面准备无法选中真实通讯录根；公共chrome扫描刻意不进入 `CustomViewPager` 内部，不能代替页根接管。既有测试手工注入 `rememberFragmentRoot`，遗漏了这条晚安装路径。

修正：删除缓存聊天对象优先分支，首页页根继续走已有 `LauncherUI.getHomeUI() → HomeUI.getMainTabUI() → MainTabUI.g()` 及原字段后备路径。`g()`只读当前 `o[e]`，不创建页面。真实聊天仍先由既有 `chatBackgroundHost/resolveTarget` 检查可见聊天容器；没有取消聊天背景或改变聊天业务。

**证据边界：**上述是已证实的生产源码缺口、旧代码负例和修正后的本地合同验证。设备状态显示ENABLED、功能整批安装约11.4秒只支持晚安装线索，不证明哪一功能耗时或实际首屏已经接管。没有覆盖故障首屏完整时序的进程内记录，不能将两处缺口宣称为用户两张截图全部现象的唯一根因，也不能宣称新版实机已修好。

## 3. 原生合同与历史范围

遵循 DexSQL → JADX → Smali。MCP未连接后使用已安装CLI完成查询；查询/JADX/四次Smali提取回执均已保留。

| 真实合同 | 结论 | 证据 |
| --- | --- | --- |
| `LauncherUI.getInstance():LauncherUI`，public static | 从原生静态实例列表读已有Launcher，空则null | `native-query.*`、`smali-launcher-instance.txt` |
| `LauncherUI.getCurrentFragmet():MMFragment` | 按 `NewChattingTabUI.k` 可返回保留的 `o`，否则调用super | `JADX_EXCERPTS.md`、`smali-launcher-current.txt` |
| `HomeUI.getMainTabUI():MainTabUI` / `MainTabUI.g():MMFragment` | 首页tab读取链，`g()`只读HashMap的 `o[e]` | `contacts-query.*`、`smali-main-tab-current.txt` |
| `MvvmAddressUIFragment.w0(Bundle):void` | 原生页初始化有根背景、列表和header写入，不能混同布局对象刚创建 | `JADX_EXCERPTS.md`、`smali-contacts-create.txt` |

原始输入为仓库外保留的3180 `classes11.dex` 和 `classes9.dex`。片段仅宿主结构，不含截图、配置、聊天或联系人数据；原始Activity dump不归档。

`history.json` 和 `startup-range.diff` 对比 DPI加入前 `77506f4^` 到本轮基准HEAD：两份问题生产文件范围内**逐字节相同、无修改记录**，最后此前修改分别为首页 `c0dbde8`、沉浸 `0507f1e`。范围内启动注册/配置链增加过其他功能和DPI优先安装，但没有逐版实机对照，故**首次表现异常的版本未确定、具体新增功能触发归因未确定**。修复既存接管缺口，不以时间关联指认某个新增功能。

## 4. 资源、生命周期、独立性与性能

本轮未改 `FeatureDefinitions/FeatureBudget/FeatureResourcePlan/RuntimeServices`。`budget.txt` 是当前生产定义的实际求和，所有数均为准入声明，不是设备RAM实测。

| 资源 | 修复前后全局申报／上限（保持） | 本轮增量及依据 |
| --- | --- | --- |
| 功能数 | 63／256 | 0，无新入口 |
| 修改目标／通用／owned句柄 | 523／4096、1320／8192、498／8192 | 0；不增Hook或所有权对象 |
| observe／after／scoped | 32／4096、244／1024、6／1024 | 0；原观察阶段及共享身份不变 |
| 统一任务槽 | 147／2048 | 0；首页只替换原有一次main回调内容 |
| 缓存条数／字节 | 22463／65536、777748480／777781248 B | 0；余32KiB，无扩额或缩减功能 |
| 能力租约 | 66／1024 | 0；没有新域或租约 |

首页仍为2修改、24通用、10owned、3after、1目录租约、64条／8MiB；沉浸仍为64修改、160通用、8owned、96after、1租约、8条／40MiB。0统一任务槽不表示没有既有专用执行器：它们仍按原owner管理，未改线程与队列额度。

首页main回调经 `HomeHandler → KeyedCallbacks`，每代64槽／全局128，关闭取消且实际退出前保留计费。补挂只保存原有弱Activity，原会话上限2；关闭前排队、缺实例、销毁/finishing、外Application及新代重开均有新增回归。沉浸复用原页根恢复账本、背景setter比较恢复和关闭重试，1200节点扫描上限、图像/任务/初始刷新额度保持。

没有新增磁盘/网络/图片解码、日志、配置复制、每滚动事件任务或高频反射查找；首页仅启用/生命周期沿既有遍历补挂，沉浸减少一次聊天候选反射。不把这些静态事实当成零掉帧或长期内存收益证明。

关联核查覆盖：原首页加11相关消费者的121物理目标与80次整图重开，沉浸/侧屏/消息/快捷引用/艾特/撤回组合、聊天首显及返场、浮窗标题/底栏背景与系统栏交接、共享触摸和入口生命周期，以及DPI/宿主状态。没有修改共享适配器、白名单、参数/结果/宿主执行次数或其他功能开关，未做无依据全功能排列。

## 5. 配置、主题和版本兼容

本轮只有两个生产运行文件变更，无配置键、ID/类型/默认值/语义、Schema/Codec/Store/Provider、数据库、附件、备份、宿主通信、UI主题或路由变化，因此新增跨版本数据迁移/往返不适用，不重做无关历史矩阵。生产仍写format3、读1/2/3，SQLite2及ZIP/Bundle合同保持；最低已发布兼容基线仍未建立。未宣称历史format2 APK直接兼容，也未宣称覆盖安装已验收。

## 6. 验证、失败记录及命令

权威逐项命令/退出码见 `results.json`、`related-results.json`；完整编译身份见 `sdk/validation.json` 和 `sdk/report/inputs.json`。所有检查针对本轮工作树，而非仅检查基准提交。

| 范围 | 退出码与证据 | 结论/限制 |
| --- | --- | --- |
| 1006生产输入SDK/API102/Compose | 0，`sdk-final.log`、`sdk/report/result.json` | 生产集不变、重复类0；不是Gradle/APK/R8 |
| 基准旧生产反例 | 1（预期），`before-r2.log` | 首页晚安装、通讯录缓存聊天页根各断言失败；初版夹具编译缺签名不算业务反例 |
| 最终冷启动/退出回归 | 0，`cold-final.log` | 首页500＋沉浸100断言；各场景20轮，另核验物理Hook清零；显式JVM替身，不是设备复现 |
| 原首页、沉浸/聊天/返场/交接/触摸七驱动 | 全0，`related-*.log` | 真实生产安装器/所有权，Android/微信方法体为明确替身 |
| 首页静态/入口共享/DPI/宿主状态/JDK17项目 | 全0，逐项同名日志 | 原容量拒绝、回滚、清理债/重试和双向启停断言保留 |
| 初次底栏检查 | 1，`homebar.log` | 注册顺序夹具误调用了关闭时仍安装基础Hook的工具栏真实安装器 |
| 底栏错误分辨 | 1，`homebar-diagnostic.log` | 仅仓库外临时打印定位到 `ChatToolbarRuntime.start`；不改变生产合同 |
| 底栏夹具修正后完整复验 | 0，`homebar-final.log` | 顺序测试统一使用事件trace，并明确包含基础工具栏和默认开启快捷设置；保留无错误及独立关闭断言，未绕过生产检查 |

复验命令（新工作目录必须为空，JDK17）：

```sh
NICE_SDK_OUTPUT=/tmp/nice-cold-sdk-new python3 scripts/check_payment_page_sdk.py
python3 scripts/check_home_cold_start.py --sdk-classes /tmp/nice-cold-sdk-new --work /tmp/nice-cold-new --case all
python3 scripts/check_home_bar_runtime.py --sdk /tmp/nice-cold-sdk-new/runtime --work /tmp/nice-cold-bar-new --suite all
python3 scripts/check_project.py
```

SDK生产输入在冷启动检查前后核对一致；底栏回归重新编译直接受影响类并保存输入清单。本次交付前还核对最终源码/测试输入、文档链接和 `git diff --check`，回执在固定备份；生产源码未再变更时复用本次已验证SDK，不把复用写成再次全新编译。

## 7. 交付、备份与待验收

修改范围：两个生产文件、冷启动脚本/夹具、底栏顺序夹具修正，以及本记录和功能/验收文档。没有修改DPI生产实现、新加群免打扰业务、其他功能开关或版本号。

固定备份 `/storage/emulated/0/1-Nice备份/home-cold-start-20261206/` 保存原文件、最终变更全集及实际Git回执；最终提交/推送/工作区状态以该目录 `final-delivery/git-close.json` 为准。仓库外接续记录位于用户指定 `/storage/emulated/0/1修复中/`，不另设临时接续目录。

本地源码交付无剩余阻塞；以下**不是已通过项**：

1. 更新后/完整重启首次进入，不先进设置，首页扩展能否出现、通讯录沉浸是否正确；分别单开和与原常用功能同开，DPI开/关分轮并按其原规则完整重启后比较。仅用户操作，不要求清数据。
2. 四页切换、进入/退出聊天、返回设置、前后台及分别关闭两功能；应保持原生恢复和相关底栏/侧屏/消息功能独立。
3. 新版真实ART、Android/R8、像素/触控/裁剪，以及同设备/宿主/刷新率条件关闭/单开/多开/启停的至少60分钟内存、线程/队列、GC、CPU和帧耗时。

实机两项都通过后才登记本轮显示修复验收成功；若仍有异常，需在实际故障路径取得能区分“未接管”与“接管后原生后写”的有界进程内证据，不能继续用本地替身或延时刷新冒充根因。
