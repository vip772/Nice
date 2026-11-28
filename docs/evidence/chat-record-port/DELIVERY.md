# 1.0.132（141）双功能交付

## 完成范围与状态

完成「功能 → 聊天功能 → 输入框提示／修改聊天记录」的来源业务移植、Nice主题、配置备份、API102真实安装器、生命周期／预算和本地验证。源仓库只读。功能说明见[CHAT_RECORDS](../../CHAT_RECORDS.md)，详细链路、预算与边界见[REVIEW](REVIEW.md)。

固定清单①来源及完整链路、②实现与接入、③当前源码本地验证已完成3/4；④按用户授权统一中文提交推送，以实际提交树、origin/dev同SHA与干净工作区核验闭环，不以文档文字替代Git结果。最终提交号与核验另写入用户固定接续目录。实机验收0/2，不纳入源码交付完成数。

## 本地命令与返回码

以下均为0；日志位于本目录logs。SDK／宿主输入在本机现有缓存，不调用Gradle或构建APK。

| 命令 | 证据 | 范围 |
| --- | --- | --- |
| `python3 scripts/check_project.py` | logs/project.log | 目录／Schema／备份／框架与资源静态守卫 |
| `python3 scripts/check_home_bar_ui.py --classes-dir /tmp/nice-chat-delivery-sdk --report-dir /tmp/nice-chat-delivery-sdk-report` | logs/sdk.log、sdk-result.json | 全量SDK/API102/Compose及javac，822输入未漂移 |
| `python3 scripts/check_chat_records.py --sdk /tmp/nice-chat-delivery-sdk --work /tmp/nice-chat-delivery-runtime-final2` | logs/runtime.log | 两新功能、生产绑定／适配器、失败／边界及联动；22649断言 |
| `python3 scripts/check_member_title_database.py` | logs/database.log | 九写库目标／720重开序列，既有排序与保留计费 |
| `NICE_FORWARD_WORK=/tmp/nice-chat-delivery-forward python3 scripts/check_forward.py` | logs/forward.log | 既有转发及相关生产安装器 |
| `python3 scripts/check_floating_install.py --sdk /tmp/nice-chat-delivery-sdk --work /tmp/nice-chat-delivery-floating` | logs/floating.log | 悬浮标题栏／输入框安装与恢复 |
| `python3 scripts/check_host_runtime_status.py` | logs/status.log | HostRuntime／控制器／注册器及诊断状态；业务与传输为替身 |
| `NICE_SWIPE_WORK=/tmp/nice-chat-delivery-swipe python3 scripts/check_swipe_quote.py` | logs/swipe.log | 引用／共享目标及失败释放 |
| `NICE_HOME_WORK=/tmp/nice-chat-delivery-immersive python3 scripts/check_immersive_install.py` | logs/immersive.log | 沉浸及相关生产安装、80启停、40后台返回 |

JVM中Android、微信、API102执行体和SQL为替身，不能证明ART、真实像素或SQLite行为。输入校验在input-check.txt／validated-inputs.json；差异检查与暂存树核对在提交前执行。故障／超时日志保留，不把失败尝试改写为成功。

## 预算和风险

- 全目录声明：38→40功能，缓存451→479 MiB（输入20＋编辑8 MiB），不是实测RAM；未改共享物理Hook分区、旧功能能力或线程数量。详情见budget.csv及审查。
- 用户设置可备份；统计和微信私有原文不导出。修改聊天记录只影响本机；转账仅本地显示，不改变真实款项或对方记录。建议先用非重要消息验收。
- 本次不修复首页液态玻璃高亮等独立历史问题，不修改它们的业务实现。

## 用户实机待验收

目的：在支持的微信版本验证真实Hook、显示／触摸、消息存储及资源释放。由用户操作，助手本轮未进入微信。

1. 默认均关闭；输入单开配置模板／变量颜色，测试发送、跨会话、重启与关闭恢复；与悬浮输入框／沉浸／快捷引用同开及两种关闭顺序。
2. 编辑单开，用非重要文本、群消息、引用和转账测试菜单位置／铅笔图标、保存／恢复、原文首次保留、退出重进与重启；转账只核本地显示。再与N转发／群聊分析及受审核脚本菜单同开。
3. 两功能同开，编辑／恢复自己发的文本，确认总条数不增长而字数随正文更新；账户切换不串原文／统计，配置导入后行为一致。真实WCDB通知、SQLite事务／容量文件增长仍未验收。
4. 同设备、微信版本、刷新率与温度，比较关闭／单开／多开／反复启停，覆盖滚动、转场、前后台及至少60分钟帧耗时、CPU、分配／GC、内存、线程／队列趋势；未测不宣称长期收益。

Android/R8构建与ART／真实显示验收均待外部结果；不主动追踪CI、不等待或下载产物。
