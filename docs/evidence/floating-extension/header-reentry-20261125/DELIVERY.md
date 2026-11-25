# 1.0.119 远端整合与交付

用户最新明确要求：“查看远端，远端目前已经更新，拉取远端适配，然后提交推送。”此前仅保留本地、不提交推送的要求和记录为历史时点，本次以此授权为准。

## 整合范围

- 基准从 `aec157c5477cfc36166399b3dfad5eb7657f1274` 快进至 `b85247ddde6115c3dbfb9e0fb3e8a2de631389b8`（远端 Nice 1.0.118／127）。本次接续再次执行 `git fetch origin`，退出 0，远端 dev 仍为此提交。
- 保留远端新增的独立“系统时间样式”、消息绑定共享接入、设置和备份，以及资源预算协作规范。远端本次 55 个变更路径中，除版本／交付摘要的 `AGENTS.md`、`README.md`、`app/build.gradle.kts` 外，其余 52 个路径逐项与基准 Git 对象校验；七个本地生产／验证文件与整合前备份校验。见[保留清单](integration/preservation.json)。未使用 stash、reset 或隐式覆盖。
- 本地分体标题栏修复保留：背景交接后采集原生恢复基线，自绘三卡从当前莫奈只读色板按同一生产分类映射；精确聊天左段 `osp` 仅抑制绘制 alpha，保留原生未读文字、可见性、多选状态和返回回调，切回一体式或关闭比较恢复。
- 最终版本为 **1.0.119（128）**。不新增设置，不改变配置／备份格式，不改变远端系统时间样式的实现。

生产修改为 `FloatingChatHeader.kt`、`MonetColorPolicy.java` 和 `MonetUiTheme.java`；检查修改为标题专项、莫奈专项及两份行为夹具。原生 DexSQL → JADX → Smali 定位、旧生产两项失败对照、本地阶段五组结果及边界保留在[修复审查](REVIEW.md)。本轮仅补整合验证与交付说明，不重复原生采证或修改历史结果。

## 资源与共存

[预算记录](integration/budget.json)按当前 32 个功能重新核算：393 修改型申报、1006 通用句柄、408 转交句柄、32 observe、204 after、4 scoped、58 任务、41 能力租约、21755 缓存条目／100237312 B。相对远端 `b85247d`，本地修复各项增量均为 **0**；全局缓存申报上限仍为 100663296 B（96 MiB），余量 425984 B（416 KiB），未扩容。

时间样式沿用远端已有 3 通用／2 转交／1 after／1 备用租约／1 MiB 申报；标题栏仍为 8 修改／13 通用／2 转交，输入框仍为 11 修改／15 通用／2 转交，莫奈仍为 31 修改／60 通用／26 after／1 任务／4 MiB。新增 alpha 属性使用原 mutation ledger 和现有 32 根／512 视图边界。无新增 Hook、线程、任务、轮询、全窗遍历或常驻缓存。申报额度不等于设备实测 RAM。

本地修复未修改 Hook 签名、阶段、共享白名单和通用资源管理器。直接关联的标题栏／输入框／莫奈／四页沉浸通过现有共享恢复链验证；远端系统时间样式与消息详情／防撤回共享链使用当前消息专项复验。两种启停顺序、迟到回调、失败回滚、容量拒绝和清理失败重试仍由对应生产管理器／实际安装器回归覆盖，Android／宿主方法体明确为 JVM 替身。

## 当前验证状态

接续时原 `integration/verify.py` 进程仍在执行，保留原进程并接收最终结果，没有重复启动七组检查。原批次前四组均退出 0；第五组 `check_message_details.py` 因缺少 KXML 2.3.0 运行库而退出 1，Compose 和项目组尚未执行。[原汇总](integration/summary.json)和[原失败日志](integration/message-time.log)保持不变，1,250 项输入前后 SHA256 一致。

已从 Maven Central 获取 `net.sf.kxml:kxml2:2.3.0`，核对发布的 SHA1 与解析器／XMLPull 类条目，仅补入构建工具的依赖缓存；未运行 Gradle、未改仓库依赖配置、未跳过解析器检查。[依赖来源与哈希](integration/kxml-dependency.json)保留完整记录。[续跑入口](integration/complete.py)使用新的临时输出目录，仅续跑消息／时间样式、SDK/Compose 和完整项目三组。最终 **7／7 组全部退出 0，1,250 项输入前后 SHA256 一致，且与原批次相同**，见[最终整合汇总](integration/completion-summary.json)及[续跑输入](integration/completion-inputs-after.json)。

接续时[保留核对](integration/resume-audit.json)确认远端 52 个路径、本地 7 个生产／验证文件和全部验证输入未漂移；[暂存源码核对](integration/index-check.json)进一步确认 1,250 项源码／配置输入均与暂存 Git blob 一致。[独立只读复核](integration/REVIEW.md)未发现生产／测试差异中阻碍提交的问题，且未启动额外测试。七组完整命令与 SDK／工作目录分别由[原验证入口](integration/verify.py)、[原工作目录](integration/work.json)及续跑记录确定。

| 组别／命令 | 返回码 | 当前证据 |
| --- | ---: | --- |
| `python3 -u scripts/check_immersive_first_chat.py` | 0 | [SDK/API102／沉浸联动](integration/sdk-immersive.log) |
| `python3 -u scripts/check_floating_header.py --sdk <SDK> --work <HEADER>` | 0 | [标题栏返场／未读／重绑](integration/floating-header.log) |
| `python3 -u scripts/check_floating_runtime.py --sdk <SDK>` | 0 | [共享恢复／额度／关闭重试](integration/floating-runtime.log) |
| `python3 -u scripts/check_floating_install.py --sdk <SDK> --work <INSTALL>` | 0 | [实际安装器](integration/floating-install.log) |
| `python3 -u scripts/check_message_details.py` | 0 | [消息／时间样式](integration/message-time-completion.log)，KXML 62 条断言、完整 DEX 哈希、共享两序与独立关闭 |
| `python3 -u scripts/check_payment_page_sdk.py` | 0 | [全部页面／路由 SDK/Compose](integration/compose-completion.log) |
| `python3 -u scripts/check_project.py` | 0 | [完整项目回归](integration/project-completion.log) |

## Git 交付

提交前快照：①仓库／远端核对、②整合适配与七组验证已完成；③证据整理完成并统一中文提交，④随后推送并核对远端同哈希／干净工作区。完整源码交付以这四项全部达成为准。

统一中文提交包含本文件和全部本轮修复／验证证据；推送后以当前提交为 `dev` 与实际 `refs/heads/dev` 同哈希、提交树与验证输入一致、工作区干净及差异格式检查通过为最终完成凭据。提交主题为“修复分体悬浮标题栏返场配色与未读角标并适配远端”。实际提交哈希和联网推送核对由本轮会话交付给出；本文件为随提交封存的准备记录，不预填后续执行结果。

## 待实机验收

本轮未运行 Gradle、构建本地 APK、操作手机或追踪 CI。Android/R8、真实 ART Hook、首入及连续返场像素／触摸、未读为 0／正数／99+、多选进入退出、浅深色与莫奈开关、分体／一体切换、输入框／沉浸／时间样式共存，以及至少 60 分钟同条件帧耗时／GC／内存趋势仍待用户实机验收。本地 SDK/JVM 与静态检查不能替代这些结果。
