# 首页悬浮底栏自动隐藏修复（独立审查）

## 范围与结论

- 基准：`dev@a5311371d6d89f0fc508ecdc90711c2f7827adf2`（Nice 1.0.133 / 142）；本子任务只负责首页悬浮底栏自动隐藏。工作树同时有主代理负责的聊天记录修复；未改动那些文件，也未改 `AGENTS.md`、README、版本字段或共享功能文档。
- 范围：只改 HomeBar 自动隐藏的生产判定、它的专属运行时夹具/平台替身，以及本独立证据目录。
- 修复结论：滚动消费方向本来由 3180 的 RecyclerView 回调直接提供 `dy`，当前实现却在处理该方向前，额外要求先收到另一条 state 回调并建立相同列表的弱身份。若该独立前置回调未进入当前 owner，真实消费的 `dy` 会被静默忽略。修复后在 `onScrolled` 成功回调里读取 RecyclerView 当时的真实状态；只在 `DRAGGING` 时按 `dy > 0` 隐藏、`dy < 0` 显示。列表仍经既有 `homeSession` 按 Pager 祖先优先、Activity 回退归属当前首页会话，不新增 Hook 或资源；Activity 回退不是对当前可见列表实例的严格校验。
- 设备边界：这证明当前生产链存在可复现的额外门禁缺口，并用 3180 DEX/编译资源和同一回归构造旧失败、新成功；本轮没有取得用户设备的进程内事件时序，**不宣称已证明设备上具体漏掉了哪次 state 回调，也不代替新版本实机验收**。

## 精确原生合同与证据

目标为微信 8.0.78（3180）主进程、宿主 ClassLoader，现有 API102 订阅保持不变：

- `po5.y.onScrolled(androidx.recyclerview.widget.RecyclerView,int,int):void`：第二参数是 `dx`，第三参数是实际竖向消费 `dy`；该监听器在 `ConversationRecyclerView` 构造时创建并注册。自动隐藏的状态和方向处理在宿主方法成功后读取。
- `po5.y.onScrollStateChanged(androidx.recyclerview.widget.RecyclerView,int):void`：传递单独的状态变化事件。它仍用于有界手势身份清理，但不再是消费 `dy` 的前置授权。
- `androidx.recyclerview.widget.RecyclerView.getScrollState():int`：返回当前内部状态 `T`。`setScrollState(int)` 先写入 `T`，再通知监听者。AndroidX 状态值沿用既有定义：idle `0`、dragging `1`、settling `2`。
- `ConversationRecyclerView` 的内部监听器 `new po5.y(this)` 随后经 RecyclerView listener 注册入口加入列表；`po5.y` 对外转发 `onScrolled` 的同一组参数和 state。

原件/合同输入指纹：

- APK：`/sdcard/Download/微信8078.apk`，SHA-256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。
- `classes16.dex`：`/tmp/wechat8078_dex/classes16.dex`，SHA-256 `464dd9fdaae5d3c1712566d0ccf7f052128a467a453db12cc020c27d2262c7c3`。
- `classes17.dex`：`/tmp/wechat8078_dex/classes17.dex`，SHA-256 `7f2767e8b7b50eff1af7cff9a2d06f77be5f88b0f253e8d4a0f9351d64f839c3`。
- 对应 APK/保留 DEX/smali 合同检查见 [native-contracts-3180.json](native-contracts-3180.json)；反编译结果仅作方法体阅读辅助，DEX/APK 才是所记录输入。

## 修改

1. `HomeBarOwner` 在现有 `po5.y.onScrolled` 成功回调中，缓存目标已解析的 `getScrollState()` 方法，读取 RecyclerView 当前真实 state，再将 state 与 `dy` 传入会话判定。会话只在 `DRAGGING` 时更新显隐；滚动停止时清理对应弱列表身份。`homeSession` 的 Pager ancestry/Activity 回退、首页分页重置、ListView 逻辑和 Compose 显隐消费链均保持。
2. `HomeBarTargets` 只新增对精确实例方法 `androidx.recyclerview.widget.RecyclerView.getScrollState():int` 的安装期解析；目标签名通过现有反射合同校验，不新增 Hook。
3. 专属平台替身加入当前滚动状态 getter。运行时回归先设置 live state 为 `DRAGGING`，**不先调用** `onScrollStateChanged`，再发 `dy=+1`；还验证 `dy=-1` 恢复及 idle 状态下的正向布局回放不隐藏，并保留双窗口/非首页隔离场景。

## 旧路径复现与当前验证

- 旧生产路径严格基于 a531137 的 `git archive` 副本；只向临时副本加入本次测试及平台替身。旧代码以 `draggingList === list` 作为 RecyclerView 方向更新的必要条件，测试未先发状态回调，因此确切触发：`AssertionError: A live RecyclerView drag hides the owning home bar without a prior state callback`。进程测试返回码 `1`（预期旧路径失败），完整日志见 [old-path-regression.log](logs/old-path-regression.log)；基准生产文件和同步测试夹具的 SHA-256 见 [old-path-inputs.sha256](old-path-inputs.sha256)。第一次临时归档遗漏了测试脚本所需的库存 JSON，失败发生在测试启动前；补齐归档中的 `docs` 后重新运行，才取得上述断言级旧失败。该初次准备失败保留于 [baseline-input-setup-failure.log](logs/baseline-input-setup-failure.log)，不计为测试结果。
- 补强前工作树 `--suite owner`：exit `0`，对受影响生产 Kotlin/Java 类重新定向编译后执行真实预算/owner 管理器与显式 JVM 平台替身；日志在任务运行目录 `/tmp/nice-homebar-auto-hide-134/verification.log`。
- 补强前工作树 `--suite all`：exit `0`，包含 owner、中央预算、应用图形资源和 `SharedHomeBarTargets/RuntimeServices` 共享目标/所有权回归；日志见 [new-path-all.log](logs/new-path-all.log)。
- `check_home_bar_native.py`：exit `0`，检查 54 个 3180 原生成员合同；7 个保留合同 DEX 与 APK 内相应文件匹配（APK 共 17 个 DEX 条目）。
- `git diff --check`：exit `0`。
- `validated-inputs.json` 是 `--suite all` 运行时对生产/夹具/脚本输入的 SHA-256 冻结清单；检查脚本在编译及运行前后核对这些哈希，源码若变化则失败。

命令与退出码汇总见 [results.json](results.json)。警告仅为已存在的 Android API deprecation、Kotlin 清理代码 lint 和未检查操作警告；上述记录中的 Kotlin/Java 编译及套件均成功。

### 后续专属夹具补强（已完成最终串行验证）

- 审查确认，补强前 `validated-inputs.json` 的 127 项输入与工作树一致，旧路径两份生产文件的 SHA-256 与 `a531137` 一致；旧失败准确证明“缺少先行 state 回调”的构造场景，不证明设备发生了该时序。
- 仅补强 `HomeBarRuntimeChecks`：分别断言 `dy == 0`；live `SETTLING=2` / `IDLE=0`、未先发停止回调时双向消费均保持已有显隐；非首页保持 live `DRAGGING=1`，避免被 idle 门禁提前挡住；B 窗 Pager 归属优先于冲突的 A 窗 Context；无 Pager 且无已登记 Activity 的列表不改任何窗口；返回首页后无需新 state 回调即可接收 live drag。
- 新增夹具及当前生产已由主代理重新串行执行 `--suite all`，退出 **0**；包含 owner／中央预算／共享目标全部套件。最终日志见[补强后全套日志](logs/final-expanded-all.log)，当前127项冻结输入见[最终输入](validated-inputs-final.json)，实际命令／退出码见[最终回执](final-result.json)。本轮仅新增夹具与相同列表弱引用复用，未扩大功能；前述日志、`results.json`、`validated-inputs.json` 与 `evidence-sha256.txt` 保留为补强前快照，最终交付以新增回执及 `final-evidence-sha256.json` 为准。
- 未覆盖的真实行为仍包括：同 Activity 但已脱离/隐藏的旧会话列表经 Activity 回退归属、原生 listener 内重入并改变 state、用户触摸/惯性与 Hook 实际先后。JVM 直接赋值 live state 和手工派发回调不能证明这些设备行为。

## 预算、Hook 与共存

- 无新 Hook/订阅、线程、任务、缓存、句柄或共享白名单；既有 `po5.y` 成功阶段订阅保持，实际/声明预算均不变。
- 不改 `FeatureBudget`、`FeatureResourcePlan` 或共享适配器。`SharedHomeBarTargets` 中唯一与列表共享的目标仍是 `ConversationListView.onScroll(AbsListView,int,int,int):void`（底栏/置顶分组）；本修复没有改变它。RecyclerView 滚动监听 `po5.y` 仍为底栏既有专属入口。
- 补强后完整 `--suite all` 的共享目标／中央资源／所有者及新增滚动断言均退出0，见[最终回执](final-result.json)。预算为准入声明，非设备 RAM、GPU 使用或性能实测。

## 尚待设备验收

由用户在测试微信账号/非重要场景操作：开启“悬浮底栏 → 自动隐藏”，以列表消费方向验收：`dy > 0` 隐藏（普通竖向拖动时手指向上、内容向上移动，滚动位置增大），`dy < 0` 显示（手指向下、内容向下移动，滚动位置减小）；停止/惯性阶段应保持最后显隐，不因惯性方向或 idle 布局回放翻转。再切换到通讯录/发现/我并返回首页，确认显隐不会串页。此补丁不覆盖联系人或发现页列表（原合同只监听会话列表）。另需 Android/R8、ART Hook、真实像素/动画及同条件长期帧耗时与内存验收。本轮未操作手机、未运行 Gradle/APK、未追踪 CI。

## Git 状态

不提交、不推送。主代理的聊天记录改动与本分支共享工作区；本子任务只拥有上列 HomeBar 生产文件、专属夹具和本证据目录，未触碰其他改动。
