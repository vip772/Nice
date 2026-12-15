# 半屏相册、自动勾选合并、自动查看原图：双版核验

基准 `dev2@b43f147b`，Nice 1.0.139（148）。2026-12-15，三项均已通过正式清单下的本地专项，**不是微信实机验收**。开工时三项均由 `LEGACY_CONTRACTS` 拦下；现在分别只要求 `HALF_SCREEN_ALBUM`、`AUTO_MERGE`、`AUTO_VIEW_ORIGINAL`，8080 不获得旧合同。未知档案及非主进程不准入。不改变开关 ID、默认关闭、备份策略、设置路由和存储格式。

## 目标及语义

只读用户提供的微信 8.0.78（3180）和 8.0.80（3220）APK。先以 DexSQL 查询方法、调用者、字符串和字段，再用 JADX 1.5.7 定向阅读、`dexsql decode` 与现有 baksmali 核对关键分支，`aapt dump resources` 对照两版 ID。JADX 单 DEX 有跨包类型警告及 3180 邻接菜单类型推断错误，不将伪代码当作字节码结论。半屏高度 lambda 最初查错分包（退出 1），按实际声明重新解码后通过。下表左→右为 3180→3220，`chat` 为 `com.tencent.mm.ui.chatting`，`half` 为 `com.tencent.mm.ui.halfscreen`，`Fragment` 为宿主 `androidx.fragment.app.Fragment`。Android 类型使用平台同名类。

| ID | 精确声明及阶段 |
| --- | --- |
| `half_screen_album` | 实例 `chat.v4→s4.c(int):void` 只包围参数 1 的同步相册入口，`finally` 恢复；实例 `chat.k4→h4.Y(boolean,int,int,int,int,String,String,Intent):void` 仅范围内、非空目标、有效 Intent 复制后选择原生旧相册。 |
| 同上 | `hc5.l→yc5.l` 两个静态入口 `j(Context,String,String,Intent,Bundle):void` 与 `p(Fragment,String,String,Intent,int):void`，仅包装有标记的 `gallery/.ui.AlbumPreviewUI`，保留 requestCode、引用、选择参数及原会话。 |
| 同上 | 实例 `half.MMHalfScreenDialogFragment.C0→I0():int`，仅标记页短路成 `max(1, 可用高度/2 - 导航栏)`。可用高度 `K0→Q0():int`，导航栏 `com.tencent.mm.ui.gl→ol.c(Context):int` 静态；3220 的 `K0` 已是宽度。`onViewCreated` 的 height/width 写入、`half.i0.invoke` 及 `half.r1.invoke` 分别核对。 |
| `auto_merge` | 实例相册 `l93.c0$$f→db3.e0$$e.run():void`、预览 `l93.q3$$k→db3.s3$$k.run():void`，仅原方法正常返回后，主线程、活跃聊天发送页（source 3 且目标非空）按原生点击联动状态和复选框。 |
| `auto_view_original` | 双版均为实例 `chat.gallery.ImageGalleryUI.onResume():void` 成功后复用或附加可移除监听，`onDestroy():void` 前清理；`n:com.tencent.mm.ui.base.MMViewPager` 继承 `com.tencent.mm.ui.mogic.WxViewPager`，`getCurrentItem():int`、`addOnPageChangeListener`／`removeOnPageChangeListener(androidx.viewpager.widget.ViewPager$OnPageChangeListener):void`。 |

- 半屏：3220 `s4.c(1)` 仅旧选择器分支登记原回调；`h4.Y(false, …)` 会直接走 `com.tencent.mm.pluginsdk.ui.tools.q7.g`。故仅切换新选择器且 request 为 -1 时，经 `h4.j:wk5.d` → `wk5.d.c:chat.manager.c` → `a(qk5.z1.class):ho.e` → `chat.component.sm.w0(String)` 补同一 `album_query_session_id`，使用 `na3.b` 原生弱引用及移除路径。缺 session 或登记失败保留原选择器；旧选择器和带结果路径不重复登记。`lq5.a.d` 装入 extras，`v/B/y` 分别写 activityClassName/requestCode/forceOrientation，`half.k.a(Bundle,lq5.a)` 装包，`half.d0` 解包，`half.z0` 读回 Intent；`half.l1.invoke` → `VASActivity.applyActivityResult()`、透明 Activity `D7` 的 `setResult` 为静态证据。准备失败回退完整旧相册；启动异常原样传播，不重试。模块不建立发送表，不接管发送或取消。
- 合并：3220 `AlbumPreviewUI.H7→db3.e0$$e.run→I7` 和 `db3.s3$$h.run→db3.s3$$k.run` 新增代次与宿主可合并数量，过期 run 也正常返回，少于三项时动画期间容器可能还可见。检查任务 `e` 与页面 `v2/x2` 一致且 `f ≥ 3`，不重跑宿主文件检查。相册 `m:db3.a.g`（选中列表）、`l2/m2/k2`，预览 `n` 按 `m` 路径筛选、`V1/W1/U1`，点击语义分别由 `db3.s0/b4` 复核。保留最多 100 个媒体、100 条路径和类型 1/2 限制，实际选中至少三项才点击，不重复反选，宿主抛错不补点。
- 查看：通过 `ImageGalleryUI.onClick` 和资源表，图片 `cnb` 为 `0x7f0a17b3→0x7f0a17c4`，视频 `p1o` 为 `0x7f0a70ac→0x7f0a6f68`。继续按资源名解析，仅点击已显示、可用且有监听的原生按钮；不替代下载、确认框、保存或联网。补齐当前 Activity 的 Pager 对象身份检查；移除监听失败或主线程清理尚未实际完成，使用 `cache(runtime)` 保留原 64 KiB 权重，成功后归还。

## 生命周期、关联与预算

`HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → features/media` 的真实安装器在工作线程按当前 `Application.getClassLoader()` 预解析，主进程 `com.tencent.mm`；无新增权限、账户、DEX、目录或网络依赖。三项各自使用 `FeatureContext.modify`，同名声明、专用共享管理器和间接调用核查未发现同一修改目标。发送原图只改两页 onCreate 的发送选项，合并走刷新完成，半屏只改前置路由，查看原图在另一个页面；好友直达等无标记及非聊天路径保持原状。缓存的 AddMsg 入口独立。原生 Activity、线程和网络行为仍归微信。

- 三项声明前后均为修改目标／通用句柄／owned：`5/5/0`、`2/2/0`、`2/8/2`。同开实测替身管理器 9 物理目标、11 通用句柄、2 owned、1 缓存条目／65536 B、0 租约，另开发送原图为 11 目标。关闭失效后逐项卸载，失败保留计费并阻止旧代重开。无新增任务槽、线程、轮询、共享白名单或全局上限。查看沿用四个弱页面、每页 256 个成功位置、六次退避，主线程回调／清理上限 8／2。
- 适配前 `FeatureResourcePlan` 现场 66 项，独占 541/4096、通用 1367/8192、owned 511/8192、observe 32/4096、任务 147/2048、缓存 22982/65536、931538056/931570824 B、租约 69/1024、after 252/1024、scoped 6/1024。本组增量均 0；并行功能的最终总额以整合复核为准，非实测 RAM。

## 实际本地验证

JDK 17，重型 JVM 经 `flock /tmp/nice-next-jvm.lock` 串行；日志目录 `/tmp/nice-next-album-verify/` 为有时效的本机材料，不提交原始文件。`SDK=/tmp/nice-dev2-entry-stage/sdk-final`，`validation.json` 位于此根目录。正式专项先针对工作树的 core、RuntimeServices、HostEnvironment、正式清单、媒体安装器与实现共 169 项重新编译，其他依赖复用历史 SDK，不冒充全量编译。两版在独立 JVM 运行，3220 仅变换宿主声明及其夹具调用者；API102、Android、微信及调度为替身，注册器、资源管理、业务实现真实。

| 命令或步骤 | 退出码与证据 |
| --- | --- |
| `python3 -B scripts/check_host_admission.py --rows`（接手前） | 0，`admission-before.log`；三项原为 8080 BLOCK。 |
| 临时能力预验 | `staged-r1.log` 退出 1：两个共用聊天夹具仍引用 `gk5.d`，补映射 `wk5.d` 后 `staged-r2.log` 退出 0；此轮不作为正式结果，已移除临时授权分支。 |
| `python3 -B scripts/check_album_8080.py --sdk "$SDK"` | 0，`published.log` 第 20、39 行两版均为 `published manifest`。每版半屏与发送原图／合并两种启闭顺序 160 轮，四项整组 80 轮，9 个安装位置失败和三项容量拒绝、无关配置、撤销各能力、未知档案、迟到回调、卸载失败与清理债重试。另测 301 页、视频按钮、替换 Pager、四页满额／第五拒绝、重试耗尽；3220 异步代次、数量及合并点击。发送原图 136 断言，单独缺项按各自精确能力拒绝。 |
| 定向重编上述媒体输入后复用 `check_media_features.run`，`python3 -B /tmp/nice-next-album-verify/related.py related-r1` | 0，`related-r1.log`；原四媒体、缓存、共享、半屏及 3180 原 86／96 组合与 80 次重开通过。其他非专项依赖取自历史 SDK。 |
| `NICE_GROUP_SDK="$SDK/runtime" python3 -B scripts/check_auto_cache_8080.py --manifest` | 0，`auto-cache-r1.log` 两版正式清单，缓存与共享入口回归。 |

未运行 Gradle、构建／安装 APK、操作手机或真实发送。未验证 Android/R8、ART Hook 及真实半屏高度、返回／取消、媒体预览、回调解绑、微信网络动作与 60 分钟同条件帧耗时、GC、内存。用户可先用自有测试图检查两个版本的单开、同开、切页及取消，不需发送消息；自动查看可能触发微信原生流量。保留工作区，未暂存、提交或推送。
