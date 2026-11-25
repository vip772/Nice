# 原生 p4/v1 输入区域首次录制缺口

本分工基准为 `dev / f24d2791738c30014ac36538f7479c5803cd3941`、Nice 1.0.119（128）。只修改 `MonetServices.java`、`MonetFooterPaletteChecks.java` 及现有 `check_monet.py` 的 footer-palette 选项；不修改版本、资源申报、其他代理文件，不暂存／提交／推送。未读取用户录屏或聊天截图。

## 已证实的源码缺口

[生产类](../../../../runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetServices.java)原有 `isChatFooterPanel` 已按微信3180精确识别：Button `p6x = 0x7f0a7199` ＋ `nt5.p4`，或 LinearLayout `d9e = 0x7f0a1c39` ＋ `e0.v1`；还校验 ChatFooter 祖先、无原生 tint／Paint filter及背景所有权交接。实际填充映射和比较恢复逻辑存在，本次不改它们。

缺口在着色前的录制遍历：`drawBatch` 只对已确认消息列表和 `revealSurfaceRoot` 认可的 AppPanel／ChatFooterPanel／WcPayKeyboard 允许 attached+shown 子树在入场裁剪时提前准备。`ChatFooter` 与其 p4/v1 控件不在资格中；既有 `prepareMountedChats` 即使拿到真实挂载事件，也只登记消息列表的祖先路径。Footer 自身或它外面的横移 wrapper 返回空 global rect 时，遍历会提前跳过，原生填充保留至后续真实事件。

这是一条可独立复现的生产源码缺口；不是本次用户“重启微信首次入聊闪原色”的唯一设备根因证明。没有新版进程内采样来区分从未着色、后写覆盖、模块卡片初色或其他层；本分工不以本地 JVM 记录替代真实首帧像素／ART。

## 最小修复与边界

- `markChatMount` 在 surfaces+text 开启、bubbles 关闭时仍接收 Footer 相关挂载；真实消息列表及其行在 bubbles 关闭时早退，不为 Footer 探测扫描消息行。
- 复用已有每窗口一个 `Bars.pendingChatMount` 弱提示；`prepareMountedChats` 在同一有界 identity probe 中识别实际聊天祖先下、精确运行时 ChatFooter 类、attached+shown 的节点。只向既有 `batchPanelPath` 登记 Footer 到 decor 的身份路径；不为 wrapper 或无关离屏兄弟授予着色资格，也不把整个窗口标为聊天。
- `revealSurfaceRoot` 仅将上述精确 Footer 子树和直接 dirty 的精确 p6x/d9e 原生填充接入已有 reveal 规则；原生后写直接入队的控件不依赖已消费的挂载提示。隐藏父、外部 WebView／模块／媒体边界、非聊天归属、停止窗口和 detached 节点继续排除。
- `addPanelPath` 从既有 AppPanel／emoji 路径逻辑抽取；路径总身份数仍为 `MAX_DEPTH=48`，probe＋路径＋正常着色遍历共享 `MAX_TRAVERSAL=4096`，达到边界拒绝整批。着色仍先走 `admitBatch`，共享 4 MiB 与现有候选／日志／属性容量，不在容量拒绝时写入半批。
- 没有新增 Hook、线程、任务、轮询、弱索引或独立缓存。原弱挂载提示在成功消费／停止／关闭时清理；固定路径表在每批 finally 清空，不强持有 View 跨批。稳定帧、容量拒绝和遍历拒绝不会轮询，后续真实原生事件才重试。

## 对照、检查与保留失败

[旧生产结果](native-first-before.result.json)和[旧生产日志](native-first-before.log)使用：

`python3 -u scripts/check_monet.py --production-revision f24d279 --footer-palette first-frame`

退出 **1**，在首个真实旧生产正例精确失败：`first clipped ChatFooter recording... wrapped=false bubbles=false dark=false cycle=0 voice=#ffffffff input=#ffffffff`。脚本从 Git archive 编译旧 core／莫奈生产类，使用当前明确的平台／宿主替身；没有以修复版生产类覆盖旧版。其后未重复执行这条旧版对照。

新版首次尝试通过160次首录后，失败于新增错误宿主负例中错误硬编码了 p4 替身的初始颜色期望。已改为捕获构造时原值再比较，生产代码未因此放宽。该次失败[日志](native-first-after-attempt1.log)及[结果](native-first-after-attempt1.result.json)保留。随后 first-frame 专项通过，[中间结果](native-first-after-attempt2.result.json)保留。

最终仅执行以下三组短定向检查，不运行全量 SDK／项目／Gradle／APK：

| 命令 | 覆盖 | 最终记录 |
| --- | --- | --- |
| `python3 -u scripts/check_monet.py --footer-palette` | 默认 all 包含 first-frame；160次浅深／气泡开关／direct与wrapper冷挂载、隐藏／归属／foreign／停止边界、直接原生后写、5000离屏消息行旁独立Footer首录、4MiB整批拒绝／真实事件重试／关闭、4096总遍历拒绝；原有 pair／alpha／unknown／quota 全保留 | [日志](native-first-final-footer.log) |
| `python3 -u scripts/check_monet.py --first-visible panels` | 抽取后 addPanelPath 的 AppPanel／emoji 直接消费者、合并裁剪祖先、迟到可见性、隐藏与容量边界 | [日志](native-first-final-panels.log) |
| `python3 -u scripts/check_monet.py --cached-mount all` | 原挂载提示和消息列表路径的直接消费者、两宿主、多列表／重挂／迟到录制、无重复行探测、容量和4096总遍历 | [日志](native-first-final-cached.log) |

最终三组的实际返回码、时间、三份修改输入 SHA256 及运行前后不漂移结论见[最终汇总](native-first-final-summary.json)。本文件不替代父代理的整合验证。

## 资源与待验收

本分工莫奈申报前后保持：31 修改目标、60 通用句柄、3 转交、26 after、1任务、20480 缓存登记／4 MiB；4096遍历、384候选、48路径、32根及16窗口边界不变，增量为0。公共总额与其他代理的恢复预算由父代理按最终工作树统一核算，本分工不更改它们。准入额度不是实测 RAM。

JVM Case 使用真实 FeatureRegistry／FeatureContext／资源预算及生产 Monet owner；Android global-visible-rect／onDraw／Hook dispatch 和原生 p4/v1 方法体为显式替身。用例采样的是录制前实际生产填充字段／Paint输入，不是设备像素。ART/R8、真实冷启动入聊、浮窗卡片层与原生层区分、触摸和长期帧耗时／GC／内存均待实机。没有已验证挂载／刷新入口的预存离屏 wrapper，不因这次修改获得无事件全窗探测保证。
