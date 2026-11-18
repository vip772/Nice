# 朋友圈三项伪功能修复核查

基准 origin/dev 11d3cd214c1fb564961fdaf2e6f07b40712275d6。独立工作区保留 /root/Nice 原有防撤回未提交修改。pl 只读。

1. 用户日志在 ForwardDisk 初始化反复拒绝安装。三个伪功能复用 ForwardHost，提前占用文件清理所有者和生命周期监听额度；它们不需要文件。仅这些消费者禁用提前文件初始化，原转发消费者保持原时机和额度。
2. 业务记录每次持久写入会改变安装快照，原 registry 对任意配置变化重装。三所有者仅排除各自 records 字段，开关、菜单、清理请求仍按原规则重装。账号代际仍由原有账户失效处理。
3. 菜单传入 runtime=null，绕过原生图标入口。补齐原生 c(int,int,int,CharSequence,int) 元数据及 MenuItem 图标回退；独立 itemId、绑定及原有专用共享不变。旧配置菜单文字运行时移除方括号 N 标记，默认值同步清理。
4. SharedSnsTargets 的异常回退原先直接再次 call.proceed，存在宿主二次执行和异常覆盖。改保留首次结果，原样传播下游异常；功能回调失败只报告一次。

Hook 目标和白名单未增加。直接关联消费者为三伪功能、message_forward、同 SNS 数据路径的 sns_anti_recall；文件适配器其余消费者保持默认构造行为。pl 原始来源标记为6，与本项目一致。此次未将未证实的刷新路径当作完整根因。

验证：基础项目检查、SDK/API102联合定向编译、转发专项、SNS防撤回关联检查均通过。最终转发与防撤回重跑退出码均为0，git diff --check通过。转发夹具覆盖共享目标双安装顺序、回调/卸载失败、独立关闭重试、菜单及相关转发回归；SDK编译结果为395个Java与198个Kotlin源码。

未运行 Gradle/APK，不操作手机、不跟踪CI。刷新持久保留与微信运行时菜单显示、图标仍需实机确认；本次仅提供基于源码和替身的验证，不将其表述为实机验收。

当前结果：check_project.py=0；check_sns_recall.py=0；check_payment_joint_sdk.py=0（395 Java / 198 Kotlin）；最终转发专项=0；最终SNS防撤回关联检查=0；git diff --check=0。版本号更新至1.0.78/code 87。未运行Gradle或构建APK。
