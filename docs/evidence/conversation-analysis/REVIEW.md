# 群聊分析移植核对

## 基准与范围

- Nice：dev，起点 `af2608f139cc238a4d490e1ba5aba84336019cb8`，开始时工作区干净。
- pl：只读 dev `678d1bf887926c077eceacdd17f0989f3bd402dc`，未修改、未提交。
- 目标：Nice「功能 → 群聊功能 → 群聊分析」；用户要求的七项分析图表移除，保留消息统计、周期、发言排行、近期活跃检测、AI总结和报告截图发送；浅粉／浅蓝弹窗及 Nice 设置主题。
- 新版：1.0.80（89）。用户已明确授权完成后中文提交推送。

## 完整接入链

`ConversationAnalysisSettings` 定义 14 字段 → FeatureDefinitions / ConfigSchema / 搜索目录 → RuntimeFeatures 的真实安装器 → FeatureContext → 原生菜单共享适配器 → 报告弹窗 → HostDirectory worker 查询及 AI 请求／截图发送。

持久化沿用 SettingsModel / ConfigStore，不建立旧项目 preferences。hostSnapshot 在同一存储锁内产生公开配置和功能私有 AI 配置 Bundle，避免第二次独立读取引入不一致；仅启用该功能时向受信任微信进程提供密钥。支付快照不携带群聊分析密钥。便携备份排除两项 API Key，其余十二项全部恢复。修改 AI 用户字段不重装菜单 Hook，关闭开关会卸载本功能订阅。

## Hook、共享和资源

微信版本3180，主进程，使用 Application 的实际类加载器。精确、实例、void：

- `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,android.view.View,android.view.ContextMenu$ContextMenuInfo):void`：宿主成功执行后按群消息添加菜单。
- `com.tencent.mm.ui.chatting.viewitems.r0.onMMMenuItemSelected(android.view.MenuItem,int):void`：只消费本功能菜单 ID，其余点击原样继续。

同目标消费者为 N转发和脚本菜单。`SharedForwardTargets` 仅新增 `conversation_analysis` 对上述两条目标的准入；没有扩展到转发完成、SNS或其他目标。`SharedChatBindings` 保持宿主至多一次和异常传播；各自菜单 ID／绑定／关闭独立。新增 owner 的通用订阅为2；物理句柄沿用 `forward_menu_sharing`，不增加物理目标容量。

功能预算：0个直接独占目标、4个通用句柄（2菜单订阅＋目录租约＋菜单生命周期owner）、2个转交句柄、4个运行/排队任务、1个目录租约，无观察Hook／私有运行时线程池／长期业务缓存。修改资源不足、安装失败回滚由既有管理器执行。对共用目录仅增加有限只读查询，不修改群聊、消息、联系人或事务字段。

间接影响：N转发和脚本菜单共用物理目标；资料页／分组等共用 HostDirectory 只读目录；原生图片服务由既有 PaymentImageSender 按当前代调用，统计不截获数据库写。截图原生入口 `qs5.v5.ij` → `jj` → `kj` 把路径交给 `da0.g` / `ha0.w.rj`，因此提交后保留有限截图文件而不立即删除。

## 已运行的检查

以下均使用 Java17（`PATH=/usr/lib/jvm/java-17-openjdk/bin:$PATH`），不使用 Gradle 或 APK 构建。

1. `python3 scripts/check_project.py`：退出0。新增分析默认关闭／14项本地及备份往返／密钥排除／旧schema迁移／开关关闭／仅AI配置不重装的测试，连同原项目核心生命周期通过。
2. `python3 scripts/check_payment_page_sdk.py`：退出0。真实全部 core/runtime/app 与官方SDK/API102/Compose定向编译通过；存在项目既有弃用和参数名警告，不是Android/R8验证。
3. `NICE_FORWARD_WORK=/tmp/nice-analysis-forward python3 scripts/check_forward.py`：退出0。真实群聊分析和N转发安装器共享菜单，两个开启顺序／两个关闭顺序、继承消息字段／消息包装、原生一次、原生无关点击透传、关闭后排队UI隔离、80轮重开，以及原有脚本菜单/SNS/收藏/发送资源全部直接回归通过。
4. `python3 scripts/check_conversation_analysis_sql.py`：退出0。抽取生产HostDirectory实际SQL，SQLite假数据覆盖：历史与周期区分、自发消息、多成员、群间隔离、系统排除、前十显示数据来源、最新type1样本和群备注标题。
5. `python3 scripts/check_conversation_analysis_logic.py`：退出0。生产SSE CRLF／多行／DONE／finish／中断／超限／取消、1000分片仅4次更新；日周月历史周期边界；生产设置接口助手配合fake连接，HTTP200..499可达、POST/GET路径、Bearer、模型去重／格式／字节／条数上限、过期回调取消、后台断连、20次关闭及100次清理阻塞拒绝。
6. `python3 scripts/check_choice_ui.py`：退出0，统一设置选择样式保持。
7. `git diff --check`：通过。

最终七项检查均退出0，检查期间1072个源码／配置／验证输入的SHA256前后一致，见[validation.json](validation.json)与[inputs-after.json](inputs-after.json)。各命令完整日志同目录保留。

## 失败记录与边界

早期默认 Java21 在本环境启动失败（无法标记可执行内存），改用已安装 Java17 后检查恢复。早期草稿曾有重复方法／局部函数／关闭接口不一致和功能目录计数未更新，均在最终源码中修复；旧编译结果不算最终成功。代理服务失败及AI分支超时不作为验证结果。

本轮未操作手机，未执行Gradle/APK/R8，未查看或轮询CI。实际微信菜单、切周期／前后台、真实数据库/接口返回、长报告与图片送达、触摸大字体及长期资源／性能均待用户实机验收。已有pl用户验收不转记Nice新版通过。源码提交与远端证据以最终Git记录为准。
