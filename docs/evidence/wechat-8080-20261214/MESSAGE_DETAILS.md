# 消息详情双版本合同复核

8080沿三条精确聊天绑定及原生getItem(int)读取消息，8078原行为保留。安装入口要求MESSAGE_DETAILS，生产定义要求DEX及独立MESSAGE_DETAILS；双profile manifest已发布相同独立合同。未改变功能配置或资源上限。

## 专用卡片语义

下表仅保存脱敏声明，不保存原生反编译方法体。所有新映射来自指定APK的定向DexSQL字段及Smali初始化证据，并非依据类名相邻推断。

| 语义 | 8078 | 8080 |
| --- | --- | --- |
| 模板完整正文 | viewitems.cs.b:LinearLayout | viewitems.hs.b:LinearLayout，bkn |
| 服务模板继承 | as继承cs | fs继承hs |
| 红包完整卡片 | viewitems.b4.clickArea | viewitems.c4.clickArea，bkg |
| 音乐正文 | viewitems.bf.c | viewitems.cf.c:LinearLayout |
| 应用正文 | viewitems.w1.q | viewitems.x1.q:ViewGroup，bkg |
| 内部footer | viewitems.id.e | viewitems.jd.e:View，gbh |
| MVVM框 | kn5.d9.b | ao5.w9.b:FrameLayout |
| 文本卡片框 | viewitems.kb.f | viewitems.lb.f:FrameLayout |
| 转发记录正文 | kn5.z4.b | ao5.a5.b:ChattingRecordMvvmView |
| 收藏笔记正文 | ChattingNoteMvvmView声明类型 | ao5.i4.b:ChattingNoteMvvmView |
| 视频号完整卡片 | viewitems.p7.r | viewitems.q7.r:View，bkg |
| 非卡片文件holder | kn5.c3 | ao5.d3，f:ChattingNewFileMvvmView |

模板始终读取已核实声明类自己的b，避免服务子类同名字段遮蔽。8080 q7的getMainContainerView返回l，不是r；视频号仍用已证完整r卡片及原有card-width列，关闭恢复原生父容器、槽位和params。record和note必须是完整语义正文，隐藏或脱离时等待原生绑定，不猜昵称／头像／header几何。

## 验证命令与结果

```sh
python3 scripts/check_message_details_8080.py \
  --sdk-classes /tmp/nice-wechat8080-sdk-final \
  --message-fixtures /tmp/nice-wechat8080-voice-v2/fixtures \
  --work /tmp/nice-details-manifest-v2 --manifest
```

退出码0，日志 `/tmp/nice-details-manifest-v2.log`。脚本新编当前core、SharedChatBindings、ChatBindingContract、生产manifest、全部message／chattime运行时与安装器，以及当前PaymentNetwork／TextSender／XmlSender和RecallRendering。旧SDK仅复用依赖和无关平台；不将其旧validation声明为当前全项目通过。

双版本覆盖专用卡片正文、模板继承字段遮蔽、脱离／隐藏拒绝、视频号不同main/r字段及恢复；Finder真实安装代清理20轮；8078详情／mention／recall实际安装器240次重开，8080详情／time实际安装器双向80次重开；五Hook安装失败回滚；嵌套full/item/payload单次原生执行；原生字段和record类型枚举、位置、清理失败重试；普通行标签复用及新点击身份、原生异常和下一次成功恢复；桥分块读取、原文保留、超时、旧窗口、同窗／跨窗并发、账号替换和worker文本/XML发送。

8080精确owner矩阵专项覆盖item/full/payload三目标、三目标容量、双向启停及独立关闭；mention、swipe、history及script owner不得因新版目标存在而获得共享准入。

```sh
python3 scripts/check_chat_display_admission.py \
  --sdk-classes /tmp/nice-wechat8080-sdk-final \
  --display-work /tmp/nice-chat-display-manifest-v1 \
  --details-work /tmp/nice-details-manifest-v2 \
  --work /tmp/nice-chat-admission-v4
```

退出码0，日志 `/tmp/nice-chat-admission-v4.log`。四功能各四种拒绝共16负例：缺独立cap、UNKNOWN即使全cap、foreign LEGACY grant、强制入口测试真实installer guard。均零原生Hook及缓存残留。

## 失败与边界

早期v7卡片夹具误将Finder放入RelativeLayout而失败；v8改原生Linear父结构后又缺少实际待清理标签而未触发标签清理。v9补齐真实结构和标签后双profile全通过，生产恢复策略未放宽。manifest-v1夹具误调用不存在的capabilities方法编译失败，v2使用生产environment(profile)后通过。admission-v3误构造message_details.enabled而schema拒绝，v4使用真实SettingKey后16负例通过。

Android视图、原生方法体、数据库、Binder、窗口与发送网络为显式JVM替身；定向编译不等于Gradle／APK／R8。当前anti_recall只重新编译行显示类，其整项收包／内容选择／通知链尚未完整迁移，未由本页授cap。实机ART、UI像素／真实点击发送、覆盖安装及60分钟同条件性能仍待验收。未操作微信、安装APK或追踪CI；没有Git写入。
