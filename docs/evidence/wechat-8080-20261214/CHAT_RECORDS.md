# 输入框提示与本地消息编辑双版本合同

本轮保留8078，迁移8080原生输入／菜单／分表／内容通知链，未增加Hook、配置、线程或资源上限。以下是脱敏合同声明，原生反编译正文只保留临时目录。

| 合同 | 8078 | 8080 |
| --- | --- | --- |
| Footer输入 | 原有有界字段查找 | ChatFooter.m:nu5.i，getHint/setHint(CharSequence) |
| 分表 | storage.f9.Za(String):String | storage.g9.mb(String):String，经gb(talker)的分表名 |
| 原生消息 | storage.e9 | storage.f9 |
| 菜单行tag | viewitems.ps.c():e9 | viewitems.ws.c():f9 |
| 菜单创建 | o0.a(kj5.i4,View,ContextMenuInfo):void | o0.a(ak5.h4,View,ContextMenuInfo):void |
| 菜单选择 | r0.onMMMenuItemSelected(MenuItem,int):void | 同声明 |
| 完整行解码 | e9.convertFrom(Cursor):void | f9.convertFrom(Cursor):void |
| 正文setter | e9.b1(String):void | f9.a1(String):void，最终调用lm.d8.a1并置内容dirty位o |
| 数据通知 | qf5.s0.doNotify():void | gg5.s0.doNotify():void |
| 消息事件通知 | f9.Z0(vn3.l0):void | g9.q1(ip3.l0):void，入原生事件分发器 |
| 事件构造 | vn3.l0(String,String,e9,int) | ip3.l0(String,String,f9,int)，保存talker／update／原生完整消息／0 |

MessageStorage使用当前公共profile适配器，8080接口gp3.c4、zp0.j1.v(Class):eq0.a、foundation.h2.Oj():g9；8078旧合同保留。消息编辑仍只做正文CAS，成功后fresh全行解码、原生内容setter和双通知；通知失败不得重试已经成功的持久化。原生f9的setter重写也保留，不用反射直接赋值替代。

共享创建菜单仅新增已审edit_message，保留message_forward；未因ak5.h4可解析就开放script、analysis、mention或voice owner。Footer原有精确共享及容量不扩。

## 验证进展

```sh
python3 scripts/check_chat_records_8080.py \
  --sdk-classes /tmp/nice-wechat8080-sdk-final \
  --work /tmp/nice-chat-records-manifest-v1 --manifest
```

退出0，日志 `/tmp/nice-chat-records-manifest-v1.log`。双profile生产requirements／manifest完整ChatRecordChecks及各19组EditMessageRepairChecks、7个真实SQLite预览条件通过；8080非TextView的nu5.i包装对象／null输入／关闭恢复及现代未审菜单owner拒绝专项通过。两个生产feature入口要求各自独立cap和DIRECTORY；两profile发布同样合同。

最后补齐入口DIRECTORY guard后，在同一current目录仅重编两个feature入口，再运行：

```sh
python3 scripts/check_chat_display_admission.py \
  --sdk-classes /tmp/nice-wechat8080-sdk-final \
  --display-work /tmp/nice-chat-display-manifest-v1 \
  --details-work /tmp/nice-details-manifest-v2 \
  --records-work /tmp/nice-chat-records-manifest-v1 \
  --work /tmp/nice-chat-admission-v5
```

退出0，日志 `/tmp/nice-chat-admission-v5.log`。六功能共32准入负例零Hook／零缓存残留；输入／编辑各8例包括缺独立cap但其它cap全给、UNKNOWN全cap、foreign legacy、强制绕requirements的独立cap guard、缺DIRECTORY但其余cap全给、强制DIRECTORY guard、直接注入UNKNOWN到真实installer及UNKNOWN精简cap。后两者不以registry先拒绝代替installer验证。

覆盖输入冷等待20轮、统计关闭不触库、普通异常可见、7变量色彩与20次热配置、原生后写保护、窗口resume恢复；编辑文本／群前缀／引用／转账及首次原文恢复、菜单顺序及真实MenuItem身份、原生选择清理；80组双开双关；13处Hook安装失败、精确资源／日志限额、unhook失败债和重试；四Footer及已审菜单共享双向启停；真实RuntimeFeatures输入／编辑安装器的配置重装、账号变化、阻塞worker退出与迟到发布隔离；65536统计边界与超限恢复；编辑→共享WCDB→统计联动。

编辑专项还覆盖打开快照／完整身份CAS竞争、规范分表、acquisition期间账号变化、fresh解码／dirty／通知顺序、通知失败不重写、预览与原文日志失败、保存恢复循环、转账markup与fresh容量、级联冲突、跨实例日志并发及关闭时worker未退出持续计费。

## 失败记录与边界

v1新版公共MessageStorage拒绝旧夹具kernel v(Class)的Object返回，已将测试平台改为真实lp0.a／eq0.a声明，生产未放宽。v2输入／编辑基础与共享均通过，后被无关默认quick_settings／chat_toolbar的旧平台缺wg/getContentView中断；v3只保留RuntimeFeatures实际注册的两项definitions及真实installer，其余功能不在此专项运行，直接共享peer业务体明确为替身。v3完整通过。

当前定向编译重建core、RuntimeServices、共享管理器、RuntimeFeatures、MessageStorage、chatrecord／inputhint／editmsg／floating Kotlin及输入编辑feature；旧SDK仅依赖。Android、宿主、数据库和通知UI观察器是显式JVM替身；独立XML解析及真实SQLite条件不是微信ART／像素／数据库验收。Android/R8、实机输入／编辑／通知刷新、覆盖安装和60分钟性能仍待验收。未Gradle/APK、未操作微信、未追踪CI；本代理无Git写入。
