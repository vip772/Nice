# 解除群成员昵称长度上限

独立开关 `group_nickname_width`，默认关闭，入口位于「功能 → 群聊功能」。唯一配置进入 Nice 统一 Schema，并纳入配置备份；旧配置缺少该键时保持关闭。

## 宿主契约

来源实现仅验证微信 8.0.78。Nice 将其登记为微信主进程、版本代码 3180，并在运行时再次核验准确反射签名：实例方法 `com.tencent.mm.ui.chatting.viewitems.b0.p(com.tencent.mm.ui.chatting.viewitems.h0, gk5.d, com.tencent.mm.storage.e9, java.lang.String): void`。昵称控件为 `h0.userTV: TextView`，群标识来自 `gk5.d.x(): String`。

只处理以 `@chatroom` 或 `@im.chatroom` 结尾的会话。绑定成功后将该昵称 `TextView.maxWidth` 设为 `Int.MAX_VALUE`；文本、省略、行数、颜色、头衔、尾字和父布局都不变。控件复用于非群聊时恢复原宽度；关闭时只恢复当前仍为 `Int.MAX_VALUE` 的控件，保留其他代码已经改写的宽度。

## Hook 共存与资源

昵称绑定已由 `chat_name_sharing` 管理，已有消费者为 `member_title` 和 `real_name_tail`。本功能只增加一个精确 binder 订阅，位于组合链最外层：先让宿主、头衔和实名尾字完成，再设置最大宽度。宿主仍至多执行一次，原异常继续传播；宽度功能不订阅 `q2.w0()`，也不增加物理 Hook。共享适配器仍管理两个物理目标，分配给新功能的订阅可独立关闭。

功能声明 1 个修改订阅、2 个通用句柄（订阅与恢复 owner）、1 个 owner 句柄、1 个缓存账本、64 KiB 权重，无任务或宿主能力租约。账本使用弱视图键，最多保留 512 个宽度记录；超出容量时不改动新控件并报告一次。关联功能预算审查发现，原全局缓存准入余量只有 32 KiB，无法容纳完整状态账本，因此总准入上限增加 64 KiB；相较新账本，仍保留 32 KiB 余量。该权重是准入预算，不是实测 RAM。

关闭时先撤销共享订阅，再通过主线程恢复弱账本中的仍归本功能所有的宽度。投递失败或恢复失败会保留资源和预算，后续生命周期重试继续清理。

## 首次移植验证与实机边界

- `scripts/check_group_nickname_width_ui.py`：设置页、群聊分类入口尺寸和返回路由。
- `scripts/check_project.py`：配置、备份、目录、资源准入和项目现有回归，通过。
- `scripts/check_home_bar_ui.py`：全生产 SDK/API102/Compose 编译通过，978 项输入未漂移；未运行 Gradle 或构建 APK。
- `scripts/check_chat_name_sharing.py`：共享物理 Hook、三方订阅顺序与独立关闭，共 2,121 项断言通过。
- `scripts/check_real_name_tail.py --installation`：实际 `RuntimeFeatures` / `RuntimeServices` 安装器回归，共 2,743 项断言通过。完整生产注册图先行编译，行为执行明确限定实名尾字、群员头衔、资料扩展及昵称宽度四个 owner；平台和 API 102 边界使用明确的 JVM 替身，未替换生产安装器或资源服务。

失败修正、可复现命令、复用编译产物范围及首次证据见[移植审查](evidence/group-nickname-width/REVIEW.md)。随后已整合远端语音扩展及同页开关，当前目录为 57 项；相对远端新增的仍只有本功能 64 KiB，缓存声明／上限为 693,338,112／693,370,880 B，余 32 KiB，均为准入权重。合并后的验证及提交推送以[远端整合记录](evidence/group-nickname-width/remote-integration-20261205/REVIEW.md)和实际 Git 回执为准。

本地源码与替身检查不等于 Android/R8、微信 ART、真实群聊显示／触摸或长期内存、GC 和帧耗时验收；这些仍待实机检查。本次保持 Nice 1.0.139／148。用户最新已授权远端适配后统一中文提交并推送，首次仅本地保留要求已被覆盖。
