# 头像设置、媒体与页面接入核对

本文件记录限定子任务，不代替主代理的运行时、预算总额、Hook 共存及最终交付记录。

## 已实现接口

- `CustomFriendAvatarSettings`：`custom_friend_avatar`；分类 `avatar-extension` 不登记为功能／开关，具体路由 `avatar-extension/custom-avatar`。总开关默认关闭，聊天／会话／通讯录／资料页／朋友圈／其他界面／桌面／消息通知／朋友圈通知／会话长按共十个子开关默认开启。11 个布尔字段和 `ENTRIES` 均 INCLUDE 备份。
- `entries/encode/withAvatar/validId`：不透明宿主标识与不可变 PNG 引用按 tab 分列、换行分行，排序唯一，最多128项；标识最长512个 UTF-16 单元、无控制字符、无孤立代理项、首尾无空白；完整引用为 `nice-media:[a-f0-9]{64}.png`。拒绝重复／乱序／损坏／超容量，不截断。
- `CustomAvatarMedia.importDocument(Context,Uri)`：只能工作线程执行。保留来源按2的幂采样至1024、中心裁成正方形、PNG100质量压缩的业务；原始输入最多100MiB，规范 PNG 最多5MiB，校验方形且最长边1024，内容哈希后原子发布。独立临时文件／未发布位图逐项清理，清理异常保留为 suppressed，不以首个异常跳过其余清理。
- `CustomAvatarMedia.validate(File)/validateReferences(Map,Map)`：恢复及提交时校验 PNG 签名／MIME／尺寸／真实解码／分配边界，逐张顺序执行。旧备份没有本功能字段时默认空映射。
- `ConfigStore.updateCustomAvatar(id,reference)`：工作线程先校验新引用和对应附件，锁内以最新持久映射作单项合并，避免旧页面快照覆盖其他联系人配置；空引用表示恢复微信头像。成功提交后统一通知。设置导入／恢复通过此接口执行，成功文案在真实提交之后显示。
- `SettingsModel`：`importCustomAvatar`、`restoreCustomAvatar`、`loadCustomAvatar`；预览复用已有2线程、32排队、2MiB LRU 的设置头像加载器，最长边128的预览不在主线程解码。未新建常驻预览线程池。不可见组件通过取消标记隔离迟到回调。

## 配置附件与容量计算

原附件上限78个（64历史＋14气泡），总量704MiB（256历史＋14×32MiB），单附件100MiB。

新增头像最坏128个不同的5MiB规范PNG：

- 名额 `78 + 128 = 206`；
- 总字节 `(704 + 128×5)MiB = 1344MiB = 1409286144`；
- 既有单附件100MiB保持不变，头像专项5MiB在规范化／提交／恢复独立校验；
- 原始100MiB输入只用于单个临时文档，不作为备份图片，不增加单附件通用上限；
- 引用重复时按内容哈希去重。头像映射只读取值列收集附件，不扫描标识列，避免不透明身份里恰有 `nice-media:` 文本误收附件。

上述是磁盘与流式归档准入，不是内存分配。旧功能名额和字节没有削减；不可变媒体历史文件仍沿既有存储容量拒绝语义，不在恢复或更换时擅删其他功能附件。

运行时缓存声明以主代理最终源码审查为准：沟通过程中的48MiB为中间估算；最终声明52MiB（图像44MiB＋状态8MiB，包含菜单快照），不是本段1344MiB磁盘／归档额度，也不是进程RAM实测。

`ConfigStore` 的原始 bin 和 ZIP 两条恢复路径均加入头像校验；ZIP 继续先校验完整引用集／哈希／图像，再锁内发布、写配置。写配置失败沿用本次新发布文件的回滚，不删除已有文件。导出也校验头像引用，损坏文件不作为成功备份输出。

## Nice 页面与导航

- 美化分类 → 头像扩展分类 → 自定义头像设置；分类卡上仅具体功能独立开关。
- 设置页保留十个子开关、好友／群聊单选、选图／更换／恢复、已配头像管理；未知或已不在联系人目录中的已配标识仍显示并可管理，不因名单缺项丢配置。
- 使用 Nice MaterialTheme、OutlinedCard、PaymentSwitchRow；选择器复用 SettingsModel 联系人目录、缓存与 PaymentContactAvatar。单选页在 FeaturesPage 的外层路由分流，独立全高 LazyColumn，不嵌入 Page 无限高度滚动。
- 已配列表采用明确最大360dp的有限 LazyColumn，避免一次性创建128个预览与无界测量；内容本身最多128项。
- `.../edit/` + `Uri.encode(wxid)` 校验编码往返和 validId，自动显示指定目标的设置／更换／恢复。联系人选择路由可携带原选中值，取消／返回不改配置。
- 消息通知文案仅说明微信原生通知；朋友圈通知保留偏好开关并明确本功能不主动生成朋友圈通知、不包含来源项目独立通知能力。

## 本次限定验证

1. 生产全部 core Java ＋ `CustomFriendAvatarSettingChecks`：`javac --release 17 -Xlint:all -Werror`，再运行该测试，退出0。覆盖12字段、所有默认值、标识／引用损坏拒绝、128刚好到限与129拒绝、替换／删除、配置／备份往返及旧字段缺省。
2. 生产 `CustomAvatarMedia/PaymentMediaStore/PaymentBackupArchive` 对 Android36 SDK 定向 javac：退出0；peer `ConfigStore.URI` 为显式最小替身，不是完整 ConfigStore 编译。
3. 同生产媒体实际方法的JVM定向检查退出0：仅收集映射值、哈希引用去重、206个接受／207拒绝、1344MiB加法额度、两个故障临时文件均尝试删除且异常 suppressed。图像解码／Android对象行为不在该检查内。
4. 最终生产 `CustomAvatarPage.kt` 对 Android36＋真实Compose编译器定向编译退出0；SettingsModel／两个共享小组件使用显式接口替身，不能算完整app编译。验证期间页面SHA256 `33ef4ef8d97f9d794d251da20b250bd501cc16f532d85e4cad99ab33f64a6ebe`。
5. 限定修改 `git diff --check` 退出0。

## 最终完整配置／媒体恢复回归

按主代理后续委派补齐 `scripts/check_payment_restore_runtime.py`：真实 `CustomAvatarMedia` 列入编译，新增 `scripts/fixtures/avatar_restore/BitmapFactory.java` 与 `AvatarRestoreChecks.java`；生产 core/runtime/config 文件未修改。图片替身使用 PNG 签名＋宽高／颜色的确定性测试格式，明确不是真实PNG解码器；平台 URI／ContentResolver／Bitmap／AtomicFile／SQLite 是显式替身。

- `python3 scripts/check_payment_restore_runtime.py` 首轮退出0，见 [首轮日志](restore-initial.log) 和 [返回码](restore-initial.rc)。
- 增补未知字段／畸形映射／129项恢复拒绝和整映射提交检查后，最终同命令退出0，见 [最终日志](restore-final.log) 和 [返回码](restore-final.rc)。129项生产／脚本／fixture验证输入前后 SHA256 无漂移，见 [输入清单](restore-inputs-before.json) 和 [复核](restore-inputs-after.json)。
- 保留原三组配置／并发回滚／气泡恢复suite，新增头像：12设置＋两不同附件导出→清空→全新安装恢复；引用集严格相等、缺失／多余／哈希损坏／未知字段／损坏映射／超限／非方形／非PNG拒绝并保留原配置；原始bin附件校验；按最新持久映射合并保留他人／单项删除；128／129项边界和满额替换；媒体仓发布容量失败保留旧映射；来源采样→中心裁方；取消／压缩失败／100MiB原始输入拒绝及临时文件清理；写配置失败回滚新发布附件。
- 经主代理单独授权，仅同步旧 `BubbleRestoreChecks.java` 的容量边界字面量：旧78／79及8×100MiB拒绝已不适用于获准206／1344MiB。改用公开 `MAX_ATTACHMENTS` 和总量常量，保留刚好到限接受与超限拒绝的原意，所有旧业务／故障断言保持。额外证明总量恰好1344MiB时通过前置校验并尝试打开流、加1字节在前置校验即拒绝；使用明确的 File metadata 替身而非分配／复制1344MiB。未把小附件数量到限代替总字节到限。

全 SDK／真实 SettingsModel 联合编译、运行时／通知／菜单／共存回归仍由主代理统一交付，本节不将JVM图片／平台替身结果计为Android实机成功。

未运行Gradle／本地APK，未操作手机，未暂存、提交或推送。Android/R8、ART、真实PNG解码与本机显示／触摸／通知及长期性能仍待最终统一验证或实机验收。
