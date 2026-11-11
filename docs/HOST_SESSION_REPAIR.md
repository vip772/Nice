# 1.0.17（26）宿主退出后的关联页面修复

> 历史验收更新（2026-11-11记录）：用户已明确确认第4、5项实机通过，历史五项清单5/5，见[历史验收确认](HISTORICAL_ACCEPTANCE.md)。本文3/5及相关待验收描述保留为当次交付或独立专项的证据边界，不代表历史五项的当前完成数；本次未回填逐项测试、量化性能或Android/R8结果。

基线4a603c8。用户报告微信入口打开Nice设置后回桌面，强停并重启微信仍出现旧Nice页面，返回时微信闪退。

## pl对照与源码证据

只读参考仓库/root/pl，678d1bf（v11.3.8），未修改。`MiuixSettingsPage.kt` 的show将context转成Activity，取得window.decorView，创建FrameLayout(activity)及ComposeView(activity)，安装EmbeddedComposeOwner，使用DisposeOnDetachedFromWindow；页面关闭disposeComposition并从decor移除。模块Manifest没有设置Activity。因此设置页在微信Activity及微信进程内，微信强停直接销毁其运行环境。

Nice按既有架构由独立应用进程的MainActivity承载Compose。旧入口直接startActivity，未显式隔离任务；MainActivity没有宿主死亡监听、缺失连接参数也继续展示设置。因此存在旧跨应用页面和宿主失效后仍可操作的源码缺口。未取得本次返回闪退的异常堆栈，不能声称已经确定崩溃的具体抛出点。

## 修改

- 微信入口持有Binder并随Intent传递，Nice页面拥有单个死亡订阅；宿主死亡后在主线程结束页面、移除独立设置任务并解除回调。没有轮询、服务或保活。
- MainActivity创建、恢复、触摸和按键入口校验存活；缺少或死亡令牌不展示设置。配置握手回包也校验当前会话，onNewIntent更新Intent并重新关联。
- 设置页独立taskAffinity，NEW_TASK|CLEAR_TASK启动，排除最近任务，不允许任务重挂。只清理Nice设置任务，不对微信执行CLEAR_TASK。
- 表情选择页同样接入宿主死亡监听；位于微信任务内时只finish自身，不删除整个微信任务。宿主死后不再回发用户选择。
- SettingsModel关闭宿主关联引用；已发生的设置编辑仍按原有有界保存机制落盘。结束关联页面不等于Android对Nice应用执行系统force-stop；无权也无必要强杀配置Provider进程。

## 本地验证与边界

- check_project.py通过，新增check_host_session.py纳入统一检查。
- 生产HostSession在Binder/Activity替身上覆盖缺失/死亡令牌、20次宿主死亡、操作前存活检查、旧回调隔离、重复解除、独立任务移除/子页面关闭、页面重建。
- core/runtime SDK36/API102定向编译及现有Hook回归通过；新增HostSession.java对SDK36定向编译通过。
- 未运行Gradle或构建APK。修改的Kotlin/Compose页面未执行完整Android编译，替身测试不验证Android真实任务管理，Android/R8和新版实机均待验收。提交后不追踪CI。

本轮源码交付清单：pl关联对照、会话及任务修复、本地验证、文档证据4/4。实机待统一验证：设置各子页停留/回桌面→强停微信→启动微信；Nice独立进程被系统回收后恢复；正常返回微信；旋转/文件选择返回；表情选择时强停；连续20次启停。目标为旧Nice页关闭、不能继续操作、重开微信进入微信、返回无崩溃。尚无本版实机确认，不宣布故障验收完成，历史大项仍3/5。

1.0.18（27）：修复1.0.17新增按键分发覆写触发的AndroidX RestrictedApi Lint阻断。仅对MainActivity、EmojiChoiceActivity的dispatchKeyEvent添加局部SuppressLint及委托说明，保留宿主存活检查与父类分发，不禁用全局Lint或添加baseline。附件日志报告6 errors/29 warnings，仅展开首条RestrictedApi，不能断言其余错误均同源。实际Core 1.16.0字节码确认底层ComponentActivity的LIBRARY_GROUP_PREFIX限制。本地项目、SDK/API102、HostSession编译均退出0；完整Lint/Android构建和实机待验收，未运行Gradle。证据：docs/evidence/key-dispatch-lint。
