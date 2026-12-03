# 主时间线查询与转发缺缓存修复（整合后1.0.137／146）

基准 `Nice/dev@3da6db6e8d3e14a46b9d0b5a230f3d9a96ec34a1`。用户要求修复经典样式朋友圈主时间线刷新后动态提示延迟，并追加排查转发错误截图；保留已实机确认正常的评论提示。修复阶段按原要求仅本地保存；用户随后明确授权全部完成后拉取远端、适配后统一中文提交推送，覆盖此前禁止暂存／提交／推送的限制。不运行Gradle／APK、不操作微信或手机UI、不追踪CI，未写来源仓库。远端整合与实际Git交付见下方记录。

## 已核实的原生链与修复

微信8.0.78／3180的 manifest 注册 `ImproveSnsTimelineUI`。它同时导入 `ImproveDataUIC` 与监控名为 OldVersionUIC 的 `improve.component.f2`；后者将自身作为 `a5` 交给经典 `et` renderer。`getItem` 经共享 `MvvmList.o → lk4.b.n() → jk4.p.Z0()` 获取该模型的 SnsInfo。经典外观不能据此判为独立旧数据源。

`Z7 → P7 → MvvmStorage.K7` 查询数据库并新建模型；K7与T7均选择 `rowid, *`，`im.t6.convertFrom` 读取rowid到systemRowid。UPDATE经 `ImproveDataUIC.L7 → MvvmList.G/F → zs3.l1` 按 `sns_table__<systemRowid>` 匹配并替换 staging 列表，内容比较包含content／attrBuf，CHANGE可经 `zs3.z1` 通知RecyclerView重绑。OldVersionItemView同SNS ID也会更换模型并重载。OldVersionUIC的空 `notifyDataSetChanged`／`c4` 不是这条分发链，不能据此添加全页通知、force flag或懒缓存重置。jp0工厂获取与官方owner链一致；原生也会在q3／响应线程发布，未发现要求模块改到主线程的证据。

正常首页刷新只从OnlineRepository取得响应数量；count>0且非unread模式时再由数据库数据源 `lk4.e → lk4.g.T7` 装载模型。T7经uf5 builder生成：

```sql
SELECT rowid, * FROM SnsInfo
WHERE (SnsInfo.sourceType & 2) <> 0
ORDER BY SnsInfo.createTime DESC LIMIT <count> OFFSET 0
```

可另带stringSeq边界。旧 `SnsRecallSql` 的SELECT gate只接受星号在前，时间线谓词只接受 `(sourceType & 2 != 0)`；实际原生格式在两处都不匹配，数据库真实sourceType=0的缓存行被排除。这是本轮确定修复的兼容缺口。修复只扩现有精确SELECT列序与实际带SnsInfo限定的谓词，保留序列边界、排序、LIMIT／OFFSET、参数、字面量屏蔽及原profile规则。比较0的后边界防止将0.5或0+1误当目标。

原生 `f2.g5` 通过 `p2.A` 执行 `UPDATE SnsInfo SET sourceType=sourceType & -3`，q5／r5在空响应等路径调用；它不经过Y4／ContentValues，因此真实库中0可达。反之，w5.h缺项时临时行清位不等于库中0：Nice保留写在独立CV副本中移除来源列，原库带2的行通常仍带2。count=0也不会自动清空当前列表；已有item若匹配应能接收UPDATE。不能把这些条件拼成“所有缺项必不入列表、UPDATE必丢、重进必修好”的无条件因果链。

本轮没有现场Hook命中、数据库查询、loadId／listVersion、observer生命周期或绘制记录。因此已修复SQL覆盖缺口，不宣称它唯一解释用户这次“同一可见动态旧正文到重进才变”的现象。未增加页面Hook、全局重载、轮询、通知Hook、页面对象登记或主线程SQL。

## 新增转发日志

原截图仅给出 `feature.lifecycle.message_forward: FileNotFoundException ← ErrnoException @ KavaReflector.invokeOrThrow:12`，没有缺失路径、errno值或后续调用者，不能唯一定位具体现场文件或认定一定是ENOENT。

生产链中 `SnsForwardContentResolver.materializeLocalMedia` 在普通文件不可读后尝试微信VFS；本地原图缺失可由FileNotFoundException抛出，外层 `resolveLocalImage` 会先上报，再继续原有CDN／原生下载回退，原生等待阶段还可能重复尝试。本轮修复范围限定为这个确定可达的缺缓存错误分支：仅在VFS打开阶段确认底层errno表示文件或父路径不存在时按缓存未命中处理；其他文件、权限、反射和读写错误保持原有上报。具体实现及验证结果以最终补丁和下方记录为准。

## 回归与验证记录

- SQL新增断言先在旧生产上编译运行，失败于 `3180 Improve timeline query must retain cached rows`。旧执行在第一条新断言停止，不冒记其后的断言已执行。日志：`/tmp/nice-sns-improve-sql-old-13f9kixa/baseline.log`。
- 修复后三源文件定向 `javac --release 17 -Xlint:all -Werror` 与SnsRecallChecks通过，日志：`/tmp/nice-sns-improve-sql-fixed-x0nisyd1/validation.log`。
- Python SQLite执行旧／新真实rewrite输出，初页及带seq／LIMIT／OFFSET两查询×DB0、DB2、混合共6例通过；DB0初页旧为空、新返回缓存行，DB2结果不变，库中source／content前后不变。日志：`/tmp/nice-sns-improve-sqlite-44d10ldp/sqlite-validation.log`。
- 十条共享查询回归已换用实际原生T7字面式，检查两个安装顺序、SNS／pinned任一关闭后的保留行为和selection参数身份。旧SDK对照补齐依赖后真实失败于 `native T7 query missed SNS retention through shared target`；首次尝试漏android.jar而失败于Cursor缺失，不将此环境失败计为缺陷对照。日志：`/tmp/nice-sns-t7-sharing-old-vw2ise6f/baseline.log`。
- 当前生产源码从空SDK目录完成SDK/API102联合编译，随后七套SNS suite全部退出0（包含已验收评论修复、保留写入、详情／启动／账号数据库隔离及十查询共享）。命令：`PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH NICE_SNS_WORK=/tmp/nice-sns-forward-20261203 python3 scripts/check_sns_recall.py`；日志：`/tmp/nice-sns-forward-sdk-20261203.log`。
- 项目规范与核心／关联检查退出0。命令：`PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_project.py`；日志：`/tmp/nice-sns-forward-project-20261203.log`。资源声明仍为659587072／659619840 B、余32768 B；这是准入权重，不是进程RAM测量。
- 转发旧SDK对照实际退出1，停止于首个ENOENT用例 `cache miss is not logged as an error`，证明旧实现会在成功下载回退前记缺缓存错误；其余新增边界不冒记旧版已执行。日志：`/tmp/nice-sns-forward-old-vfs-20261203.log`。首次命令因未把scripts目录加入Python模块路径而在测试启动前失败，修正路径后取得上述断言失败，不将环境问题计作生产对照。
- 转发15套suite全部退出0，复用本轮刚完成编译的当前SDK。命令：`PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH NICE_FORWARD_WORK=/tmp/nice-sns-forward-check-20261203 python3 scripts/check_forward.py --sdk /tmp/nice-sns-forward-20261203/sdk`；日志：`/tmp/nice-sns-forward-check-20261203.log`。新增5例经真实prepare→本机HTTP回退取得文件：打开时ENOENT／ENOTDIR不误报，EACCES、普通IOException及已打开流read阶段ENOENT仍保留原异常对象上报；图片解码和原生方法为显式替身。

本轮先在1.0.136／145完成上述修复验证，随后按新授权整合远端快捷设置并保留1.0.137／146版本；具体整合验证见下节。原有SnsWriteChecks等页面替身只证明生产发布器调用了简化MVVM端点，不实现完整微信lifecycle／列表匹配／diff／binder；本轮没有用任意doNotify语义制造“经典页面旧失败”。本地检查不替代Android/R8、ART、真实当前页像素或至少60分钟性能验收。评论已验收实现、Hook合同及资源额度保持，未扩大预算。

## 远端整合与交付

拉取前已审查本地9项改动与远端唯一新增提交 `8a966fb`。本地补丁及未跟踪说明保存在 `/tmp/nice-sns-forward-sync-20261203/`，显式备份stash为 `6e0d80f608b2ee82d12129a7ba5021f1aec379d6`，未使用隐式autostash／覆盖／重置。随后 `git pull --ff-only origin dev` 从 `3da6db6` 快进至 `8a966fb`，精确恢复已记录stash，无冲突；恢复后逐项核对全部36个远端文件：34个仍与远端blob逐字节一致，另两项快捷设置证据文档仅追加了本次整合回归记录。

保留快捷设置的默认开启规范键、显式false持久化、现有强停页面双开关、白色圆圈N图标、根设置连接桥及两个受控共享菜单目标。SNS查询改写与plus菜单共享合同分离；转发改动只涉及本地VFS打开异常处理，没有更改远端FeatureDefinition默认项例外、RuntimeServices分发或菜单owner。版本保持远端1.0.137／146，不另增版本。

整合后生产／功能套件均以当前工作树退出0：

| 检查 | 命令／复用条件 | 结果与边界 |
| --- | --- | --- |
| 当前生产SDK/API102联合编译＋SNS | `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH NICE_SNS_WORK=/tmp/nice-sns-forward-integrated-20261203 python3 scripts/check_sns_recall.py` | 退出0；七套SNS suite。生产SDK新鲜编译，日志 `/tmp/nice-sns-forward-integrated-sdk-20261203.log` |
| SNS印证复跑 | `NICE_SNS_WORK=/tmp/nice-sns-forward-integrated-20261203 NICE_SNS_SKIP_SDK=1` 下运行 `check_sns_recall.py` | 退出0；SDK输入指纹匹配，仅复用上述同一生产编译，日志 `/tmp/nice-sns-forward-integrated-sns-20261203.log` |
| 转发及关联特性 | `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH NICE_FORWARD_WORK=/tmp/nice-sns-forward-integrated-forward-20261203 python3 scripts/check_forward.py --sdk /tmp/nice-sns-forward-integrated-20261203/sdk` | 退出0；15组检查，复用同一新鲜SDK；日志 `/tmp/nice-sns-forward-integrated-forward-20261203.log` |
| 项目／核心 | `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_project.py` | 退出0；包含FEATURE声明与默认值、SNS SQL测试及跨项目守卫；资源准入659587072／659619840 B、余32768 B；日志 `/tmp/nice-sns-forward-integrated-project-20261203.log` |
| 快捷设置／强停菜单 | `python3 /tmp/nice-sns-forward-integrated-menu-runner-20261203.py` | 退出0；复用上述SDK，执行原 `check_quick_terminate.py` 的完整UI静态断言和安装器/菜单主体，四个强停／快捷设置suite与所有者关联图通过；日志 `/tmp/nice-sns-forward-integrated-menu-20261203.log` |
| 全设置UI／Compose | `scripts/check_payment_page_sdk.py`，补入已有完整 Compose SDK/API102 jar 依赖后重跑 | 退出0；编译真实runtime及全部app设置UI／路由，日志 `/tmp/nice-sns-forward-integrated-compose-retry-20261203.log`。未运行Gradle、APK或R8 |

第一次SNS SDK复用命令漏传 `NICE_SNS_WORK`，被runner在测试启动前拒绝；随即使用已记录工作目录和逐项匹配的SHA256 stamp正常复跑。第一次原样Compose runner只取旧版Compose AAR和不完整转换缓存，编译在既有首页悬浮组件缺少`LocalResources`、Material Symbols及Miuix类处失败；未改生产源码，补用仓库已有完整Compose依赖后，完整runtime及app UI／路由编译退出0。失败日志 `/tmp/nice-sns-forward-integrated-compose-20261203.log`，成功日志如表；旧缺依赖运行不视为生产失败或通过。

整合后的Git提交、推送及远端同SHA核验在固定目录 `/storage/emulated/0/1-Nice备份/quick-settings-20261203/` 的最新 `git-receipt.json` 登记。原显式备份stash `6e0d80f608b2ee82d12129a7ba5021f1aec379d6` 保留，不drop。Android/R8、ART、朋友圈实际当前页像素、N菜单点击跳转、强停真实进程、服务器数据及长期性能仍待用户实机验收；未以本地替身冒充真实业务执行。
