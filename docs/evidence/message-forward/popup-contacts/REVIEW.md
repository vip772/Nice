# Nice 1.0.50 N转发五项修复与兼容审查

基准为 `/root/Nice` 的 `dev`，HEAD `7bf094f9060cb34d43d5b9d67ff26870f8a72ae8`。恢复工作时保留了前三项生产修改、联系人专项夹具及历史检查日志；本轮在同一范围补齐朋友圈入口和图标。版本为 Nice 1.0.50 / versionCode 59，继续使用原生 libxposed API 102。未运行 Gradle、未构建 APK、未操作手机；提交后不追踪 CI。

## 五项实现

| 编号 | 问题与修改 | 本地证据与边界 |
| --- | --- | --- |
| ① | N转发动作、好友／群聊／标签选择统一使用透明 Activity、遮罩和圆角卡片，列表在卡片内滚动，保留搜索、多选、清空、确认、返回及点击遮罩关闭 | 真实 app/runtime/core 的 SDK/Compose 编译；窗口布局、键盘、深色模式及交互待实机 |
| ② | 普通联系人不再依赖 ContactLabel 表；按 username keyset 每页128条读取，公众号／系统账号在SQL中过滤，使用统一20000条和总字符容量；仅选择标签时加载标签。缓存区分标签能力，失败保留旧快照，关闭／账号变化拒绝迟到结果和显示 | 生产加载器JVM与真实SQLite语句专项；5002条／40页、标签缺失、游标关闭、缓存过期和关闭竞态；真实微信数据库／账号切换待实机 |
| ③ | 删除多选朋友圈媒体准备 toast，并移除普通朋友圈媒体加载文案“正在准备朋友圈媒体…” | 生产源码无该文案；准备、取消、失败处理和原生编辑器交接保留；真实媒体准备／发送待实机 |
| ④ | 菜单创建时捕获原生 listener.c.e 的当前View／TimeLineObject，不再依靠遍历监听器字段猜取“发现”内容；按同步调用恢复作用域，嵌套菜单去重并保留一次绑定；备用解析只读取当前View，避免旧监听器内容污染 | 9类原生DEX交接链＋生产菜单／管理器JVM验证；原生ART Hook与发现页面实际长按待实机 |
| ⑤ | 朋友圈菜单复用聊天／收藏已有 addIconMenuItem：优先宿主五参数图标添加，失败或不支持时普通add＋setIcon，资源缺失仍保留普通项 | 原生图标签名复核及JVM原生图标／调用失败／无方法／无资源路径；真实菜单图标渲染待实机 |

## 真实入口与目标

功能 ID 为 `message_forward`，只有 `MessageForwardSettings.SNS_ENABLED` 开启时，`MessageForwardInstaller` 才创建和安装 `SnsForwardMenus`。安装仍要求微信 8.0.78 / 3180 主进程、Application 实际 ClassLoader、有效账号和 DIRECTORY 能力；目标缺失、预算拒绝或冲突使该代安装失败并逐项回滚。

新增成功后观察目标完整描述符：

```text
Lcom/tencent/mm/plugin/sns/ui/listener/c;->e(Landroid/view/View;Ljava/lang/String;Lcom/tencent/mm/protocal/protobuf/TimeLineObject;)V
```

它是实例方法，通过 `FeatureContext.after` 在原生成功后读取参数，不改参数、结果或异常，不跳过宿主。外层菜单继续使用原有实例修改目标：

```text
Lcom/tencent/mm/plugin/sns/ui/listener/h1;->onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V
```

外层先建立最多4层的同步作用域，宿主执行一次。原生 `listener.n.b(View)` 会从 hp 标签查出 SnsInfo 并交给 `listener.c.e`；现代 `gk4.w/y/a1/e0/g1/k0/w0/s` 则通过具体模型或标签交给同一目标。[原生调用审查](native-handoff.log)确认上述9类继承h1且调用同一交接，`gk4.w0.a` 还会再委派h1；因此没有分别新增这9类的Hook。新增观察只记录当前调用中相同View的原生时间线，不增加数据库查询、文件／网络I/O或图片解码。菜单结束或宿主抛错均由finally立即清除View／原生时间线引用，主线程不等待后台结果。

`listener.j`、`gk4.j` 的具体创建器是头像权限菜单，`gk4.r` 是评论操作菜单；调查发现这些类并不构成本次内容长按的缺失Hook，不因看到相同方法名而加入白名单。类／字段声明和原DEX SHA256保存在[精确盘点](host-3180-exact-inventory.json)。

原有点击目标仍为 `listener.c`、`gk4.c`、`gk4.d`、`gk4.n0` 的 `onMMMenuItemSelected(MenuItem,int):void`；只消费自身ITEM_ID及对应快照，无关项继续原生执行。好友入口现有View时间线备用路径保留。图标调用依赖 `Lkj5/i4;->c(IIILjava/lang/CharSequence;I)Landroid/view/MenuItem;`，没有新建图标Hook或全局菜单扫描。

## 所有者、预算与间接影响

[生产所有者检索](owner-audit.log)未发现其他内建功能使用新增目标。`RuntimeServices` 的 `ModificationTargets` 对观察和修改入口统一冲突检查；新夹具验证脚本所有者经modify进入同目标被拒绝，原来的observe／after／scoped／modify冲突回归仍保留。没有扩大通用白名单或共享适配器。

`FeatureBudget(24,64,24,0,4,16,4*1024*1024,2,4,0)`不变。本功能四入口全开由20增至21个物理目标：18个修改＋3个成功后观察；新增after消耗原有4个额度中的第3个。总目标只是本地实际选定路径，不能把调用合同数量作为Hook数。原三目标 `forward_menu_sharing` 的允许所有者、顺序、短路与至多一次原生执行不变。

相关九功能图为旧87＋本功能21－共用转发完成1＝107物理目标。选择关联功能的理由沿用原审查：脚本菜单共用聊天入口；快捷引用复读共用转发完成、文件和原生转发页面；消息详情／艾特／防撤回共用聊天绑定；红包／收款／余额涉及同宿主预算和发送／账号资源。联系人只读数据库及功能私有短缓存，不写联系人／标签／事务，不消费其他功能事件；提高的是显示目录容量，单次选择仍最多256，发送预算未提高。

所有Hook由FeatureContext接收所有权；安装失败逐项回滚、关闭使旧代失效。同步捕获不创建任务或常驻缓存，调用退出前在finally清空；菜单快照只关联弱MenuItem并在新的外层菜单／点击／关闭时清理。折叠内容监听继续保留逐项隔离恢复、失败额度保留和显式重试。联系人与菜单结果应用前校验账号代际，关闭一个功能不清理其他owner的状态或Hook。

## 验证与历史失败

最终检查结果登记在 [final/results.json](final/results.json)，各命令、返回码和完整日志均在同目录。执行程序为 [run-final.py](run-final.py)。六组检查6/6退出0，873个非文档输入前后SHA256一致；精确DEX合同47/47，原生交接引用审查退出0，提交前再次逐项核对。

- `scripts/check_forward.py`：生产SDK/API102编译；四开关16种配置、20次启停、21处物理安装失败回滚；多选worker/UI链、联系人、朋友圈菜单、共享菜单实际PluginMenus／BeanShell、编辑器／折叠清理、九功能双向启停和80次整图重开、文件分享。
- `scripts/check_payment_page_sdk.py`：真实SettingsModel及全部app设置／路由的SDK/Compose编译。
- `scripts/check_project.py`：核心纯Java、配置、生命周期、Hook资源／容量、XML及源码边界。
- `scripts/check_forward_provider.py`：分享Provider真实生产权限／发布／读取／清理逻辑，Android边界为替身。
- `scripts/check_forward_contacts_sql.py`：真实SQLite执行本次联系人／标签SQL。
- `host-3180-audit.py`：当前精确方法合同及原生声明／字段／DEX哈希核对，另以SnsHandoffAudit验证原生交接引用。

历史中间结果全部保留：最初联系人组合回归和其复核出现 `General handles released`，原因是夹具只等Activity监听器清零、未等待折叠监听延迟恢复额度释放；修正为等任务、功能DISABLED及清理完成后通过，见[初次复核](combination-recheck.log)和[清理复核](combination-cleanup-recheck.log)。本次首次SDK检查出现新增嵌套depth类型推导错误，显式Int后修正；第二轮生产编译通过，但新增after路径暴露既有dispatch替身没有支持无参proceed，补齐替身后[快速复核](sns-fast.log)通过。这些中间失败不计最终全通过。

所有JVM菜单、Looper、Binder、数据库和原生方法体均为明确替身；它们验证生产调用、资源和回退语义，不能证明ART真实Hook、Android/R8、真实数据库权限、窗口布局、图标渲染、编辑器或发送完成，也不能证明长期内存和流畅度收益。

## 交付与实机边界

当前编号为⑤后统一验证／提交阶段；五项源码实现具备，最终验证和Git条件闭环后才能记本轮源码交付5/5。实际提交、origin/dev同哈希及干净工作区为Git凭据，见[交付核对](DELIVERY.md)。

本轮五项新版实机复测0/5。用户统一复测：N转发动作和好友选择卡片；普通好友列表／搜索及多选；朋友圈准备过程无指定提示；发现→朋友圈长按内容有N转发且内容正确；好友朋友圈菜单图标正确。另需冷启动、账号切换、取消／关闭及相关功能同开，Android/R8与至少60分钟同条件内存／帧耗时／CPU／GC记录均待验收。此前版本成功不转记为1.0.50的实机通过。
