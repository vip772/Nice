# 消息气泡本地交付

## 状态
本地版本 **1.0.121（130）**；固定清单①来源／完整链／预算②Nice适配③最终允许本地验证与交付，**本地3/3**。这只表示代码、下列本地检查和文档完成，不表示Android/R8、实机验收或整个Nice项目完成。

当前仓库 `/root/Nice`，分支 `dev`，HEAD保持 `0d20f6b49872a2e24d86d4160b72675e6fdbddcf`。保留原首页文字颜色及全部本轮工作树，**未暂存、未提交、未推送**；不核远端、不拉取或隐式stash。来源 `/root/pl` 保持只读、无修改，HEAD `678d1bf887926c077eceacdd17f0989f3bd402dc`。用户最新“不提交推送”覆盖历史默认统一提交约定。

## 完成范围
- 独立默认关闭功能及14图片槽、16项INCLUDE配置；普通／红包／转账／系统 Nice 页面、OpenDocument选图、移除及同类深色回退。
- 保留来源分类、目标匹配／优先级、普通图与compiled/raw NinePatch算法、原图像素／尺寸／字节边界和文字对比规则。
- worker预准入图片owner、精确原生item受管理绑定、原生一次／异常不吞、有限恢复账本、取消与未发布结果回收、已发布别名退役继续计费。
- 共享item与详情／撤回／时间、full→item及消息文字优先、独立莫奈背景claim／前景保护交接；旧首页文字等已有改动保留并在最终冻结输入复测。
- 先验证后发布附件、摘要与图片、ZIP／原始配置恢复校验、损坏拒绝／配置失败回滚，旧备份消费者及旧原始配置语义保持。
- [功能说明](../../MESSAGE_BUBBLE.md)、[审查与预算依据](REVIEW.md)、[最终动态预算](final/budget.json)、[文件清单](delivery-files.json)。历史失败／编译中断证据不删除、不改写为通过。

## 最终验证（12个唯一命令，全部退出0）
下面均在1351项非文档工作树输入冻结后运行；第一次工具超时中断另列，不算通过。SDK输出只在同一冻结输入、本次生成后复用，未复用旧提交的编译产物。路径 `final/` 下每项日志有同名 `.rc`；名称带`-2`者为保留首轮失败后的有效重跑。

| 检查 | 命令（仓库根目录） | 证据／返回码 |
| --- | --- | --- |
| SDK/API102及消息共享图 | `NICE_MESSAGE_WORK=/tmp/nice-message-bubble/final-integration python3 scripts/check_message_details.py` | `final/message-sdk-2.log`／0 |
| 消息文字生产链 | `python3 scripts/check_message_text_color.py --reuse-message-work /tmp/nice-message-bubble/final-integration` | `final/text-color.log`／0 |
| 气泡真实安装／资源／附件 | `python3 scripts/check_message_bubble.py --reuse-message-work /tmp/nice-message-bubble/final-integration` | `final/bubble-runtime.log`／0 |
| 气泡与真实莫奈 | `python3 scripts/check_message_bubble_monet.py --message-work /tmp/nice-message-bubble/final-integration --work /tmp/nice-message-bubble/final-monet` | `final/bubble-monet.log`／0 |
| 来源方法分类与等价 | `python3 scripts/check_message_bubble_source.py --output docs/evidence/message-bubble/final/source-review.json` | `final/source-review.log`／0 |
| 首页文字生产链／共享 | `python3 scripts/check_home_text_color.py --reuse-message-work /tmp/nice-message-bubble/final-integration` | `final/home-color.log`／0 |
| 首页与真实莫奈 | `python3 scripts/check_home_text_color_monet.py --message-work /tmp/nice-message-bubble/final-integration --work /tmp/nice-message-bubble/final-home-monet` | `final/home-monet.log`／0 |
| ConfigStore真实恢复／回滚 | `python3 scripts/check_payment_restore_runtime.py` | `final/restore.log`／0 |
| 项目／框架／分区／资源守卫 | `python3 scripts/check_project.py` | `final/project.log`／0 |
| 图片原算法／14槽／边界 | `python3 scripts/check_message_bubble_leaf.py --work /tmp/nice-message-bubble/final-leaf` | `final/leaf.log`／0 |
| 全设置UI／SettingsModel编译 | `python3 scripts/check_payment_page_sdk.py` | `final/payment-page-sdk-2.log`／0 |
| 旧归档消费者／迁移 | `python3 scripts/check_payment_backup_archive.py` | `final/archive.log`／0 |

气泡×消息文字及气泡×莫奈各80轮双启／双关闭组合；精确item全部直接所有者分别两启两关各20轮。SDK消息套件另验证真实详情／艾特／撤回／时间生产安装器及完整共享栈、宿主异常／短路、失败安装／卸载保留重试。背景/原生调用/BitmapFactory/AtomicFile/SQLite/像素等被替身替代的位置在审查及测试说明明确，不能将JVM结果当真实微信证明。

冻结文件`final/inputs-before.json`记录全部非文档tracked/untracked非忽略文件的SHA256；`final/inputs-after.json`为1351项、unchanged=true、changed=[]。包含生产、测试、脚本、资源、构建参数；排除docs与README，后续只写交付文档及README。交付后再次比较冻结输入、`git diff --check`和暂存区，结果见`final/verification.json`／`final/git-state.txt`。外部SDK／API102／Compose库和保留DEX由脚本原有声明及校验使用，非Android构建证明。

## 预算变化
气泡128MiB声明＝图片封套120＋状态8；全局声明106528768→240746496 B，上限102→230MiB，仍余425984B。不是开关一开就分配230MiB，也不是设备RAM上界；完整推导及native暂存边界见REVIEW。通用6、转交5、1修改、2缓存、1备用租约，0业务工作任务／observe／after／scoped；原有相关功能未缩额。
附件64→78、256→704MiB（流式持久／归档边界，通用单附件100MiB不变，气泡32MiB）；不是704MiB堆分配。已发布图不强制回收，旧代仍可达时继续计费／阻止重开，需后续控制事件清债；真实GC和重开等待时长待实机。

## 用户统一实机待验收（本轮未操作）
目的：验证ART真实合同、NinePatch像素／触摸、恢复与独立性，避免分小项反复装包。操作由用户执行；本轮没有构建APK、等待或下载CI产物。先备份配置，若日志显示安装失败／清理未完成，关闭功能并保留脱敏错误，不反复切换绕过旧代清债。潜在风险为宿主私有接口／字段或native图片实现差异导致失败／显示异常。
1. 微信3180主进程冷启动，先确认真实运行状态，再检查四类别左右／浅深14槽，普通／语音／VoIP／引用正文／群接龙／拍一拍／折叠系统，聊天记录与无图卡片保持原生。
2. 普通图、compiled/raw NinePatch、按压alpha／filter／padding及文字对比，2048／200万／32MiB边界；移除、关闭、浅深主题与微信后写不残留。窄屏、大字体、选择取消、返回层级、触摸正确。
3. 分别单开／同开气泡、消息文本颜色、莫奈、消息详情、撤回、系统时间、艾特／快捷引用；交换启停顺序至少20轮，重绑、进出聊天、前后台／账号更换、配置重装与旧代迟到不互相覆盖。清理失败不虚报释放。
4. 全配置并开启→导出→清数据／重装→导入，核14张独立图及原有媒体、开关／颜色和真实业务一致；损坏／超额失败保持原设置。此完整真实设备流程尚未执行。
5. 同设备、宿主版本、刷新率、温度和操作条件比较关闭、单开、关联同开、反复启停，记录至少60分钟内存趋势、GC／分配、线程队列、CPU、滚动及转场帧耗时／长帧。当前无量化数据，不承诺零掉帧、即时GC或内存收益。

Android/R8、ART／真实显示／恢复／触摸及长期性能全部待验收；未把旧版反馈、专项通过率或文档完成当新版实机成功。本地可执行范围无未关闭测试失败；平台验收尚未完成。

## 中断后交付复核
工具恢复后重新核对真实工作区、12项有效退出码／日志和1351项冻结输入；只同步PLAN／README与交付证据，没有修改冻结后的生产或测试输入，不重复运行已通过的重型编译。已生成文件清单、最终Git状态和机器可读验证记录。此前工具不可用造成的文档同步阻塞已解除；本地清单3/3，实机边界仍如上所列。
