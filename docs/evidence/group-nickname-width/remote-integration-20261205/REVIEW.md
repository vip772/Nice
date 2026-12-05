# 昵称宽度与远端语音扩展整合

用户最新要求「远端已有更新，拉取远端适配后提交推送」，覆盖首次移植阶段的本地保留限制。版本保持 Nice 1.0.139／148；不运行 Gradle、不构建 APK、不操作微信、不跟踪 CI。

## 基线与保留范围

本地移植基线为 `dev@c15152c23f5708cafe9e31eca30268462c800e1f`。联网 fetch 后远端领先两提交：`fbdf898`（语音转文字和语音预览）及 `eeebe22ead342cff34f390c237d2f4eef0b030ce`（语音同页独立开关及名单返回层级）。已先保存 30 个本地文件、二进制差异和状态，再建立 stash `56e348b3f39a63f7282d75a5dbe1f7fafda57d83`，快进到远端后恢复本地移植。备份在 `/storage/emulated/0/1修复中/Nice-昵称宽度-远端整合-20261205-191211/`，不随源码推送。

7 处冲突为协作说明、缓存上限公式、三份资源／目录检查及 UI 目录检查、项目检查入口；均合并两侧新增项。自动合并后的设置页面 dispatch、返回路由、功能定义和真实安装器已逐项核查。19 个文件从备份原样恢复，11 个重叠文件经过整合；远端独有文件保持原样。生产业务没有为消除冲突而重写。

保留远端两个独立默认关闭的语音开关、三项配置备份、指定联系人／群聊、原生转换节奏、只读预览、共享菜单及播放器；保留 `eeebe22` 同页两个开关、关闭保留名单、名单保存／取消／返回到语音分组以及目录旧路由。新增昵称宽度仍在「群聊功能」，只在原生群昵称绑定成功后放开 `maxWidth`，512 条弱记录、关闭／私聊复用比较恢复和失败清理计费保持。

## 依赖与预算

语音转换目标为 `bq.n(h0,gk5.d,am5.d,String)`，语音预览使用 `o0.a`／`r0.onMMMenuItemSelected`；昵称宽度使用 `b0.p(h0,gk5.d,e9,String)`。二者没有直接修改同一目标或视图属性。预览沿原 `SharedForwardTargets`，昵称宽度沿 `SharedChatNameBindings`，两套受控共享目标、执行顺序及各自关闭责任分别保留。间接共同点是统一 Schema、目录、注册链及资源总上限，故复验这些接入及各自实际安装器，不扩任意共享名单。

| 项目 | 远端 `eeebe22` | 昵称宽度增量 | 整合后 |
| --- | ---: | ---: | ---: |
| 功能定义 | 56 | 1 | 57 |
| 缓存声明 | 693,272,576 B | 65,536 B | 693,338,112 B |
| 缓存准入上限 | 693,305,344 B | 65,536 B | 693,370,880 B |
| 准入余量 | 32,768 B | 0 | 32,768 B |

六分类为 21／12／7／3／4／9，独立插件 1。远端语音的 256 KiB＋24 MiB 与昵称宽度 64 KiB 同时计入，其他功能容量不缩减。均为准入权重，非 RAM 测量；昵称共享物理目标容量仍为 2。

## 当前整合验证

JDK17 下已完成以下合并后检查，最终返回码均为 0。首次移植的 978 输入和远端语音的 983 输入回执仅作历史依据，不冒充合并结果。

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| 项目、Schema／备份、资源准入及源码守卫 | `python3 scripts/check_project.py` | 0；57 项目录、488 修改订阅／1,259 通用句柄声明，693,338,112／693,370,880 B，余 32,768 B。 |
| 昵称共享合约及生命周期 | `python3 scripts/check_chat_name_sharing.py` | 0；2,121 项断言，三方全部安装顺序、逐方关闭、宿主一次及原异常、卸载失败保留计费。 |
| Nice 页面、入口及返回路由 | `python3 scripts/check_group_nickname_width_ui.py` | 0；项目入口也已包含此守卫。 |
| 全生产 SDK/API102/Compose | `python3 scripts/check_home_bar_ui.py --classes-dir /tmp/nice-nicknamewidth-remote-sdk-20261205/classes --report-dir /tmp/nice-nicknamewidth-remote-sdk-20261205/report` | 0；988 个生产输入，Kotlin／javac 均 0，输入变化 0、80 依赖、重复类 0、55 AAR 元数据和 renderer 调用目标通过。 |
| 远端页面及导航保留核查 | 逐文件比较 `VoiceExtensionPage`、`FeaturesPage`、`SharedForwardTargets` 与 `origin/dev`；核查双路由及返回顺序 | 0；语音同页、名单分派、共享菜单保持原样，昵称入口和回群聊与语音返回优先分支并存；版本未改。 |
| 昵称相关实际安装器 | `NICE_REALTAIL_SDK_HEAP_MB=768 NICE_REALTAIL_SDK_CLASSES=/tmp/nice-nicknamewidth-remote-sdk-20261205/classes NICE_REALTAIL_WORK=/tmp/nice-nicknamewidth-remote-20261205/nickname-installation python3 scripts/check_real_name_tail.py --installation` | 0；当前 Java 及相关 Kotlin overlay／检查重新编译，2,743 项断言；相关四 owner 范围、独立启停及失败债保持。复用的是上述本轮完整编译，未重复全图。 |
| 语音专项及转发桥关联 | `python3 scripts/check_voice_extension.py --sdk /tmp/nice-nicknamewidth-remote-sdk-20261205/classes --work /tmp/nice-nicknamewidth-remote-20261205/voice-fixed` | 0；完整 15 套转发关联及语音五组检查通过，包含远端安装器、账户变化、名单、预览禁止发送、容量拒绝、实际退出计费、共享全部消费者和故障回滚。 |

### 关联夹具失败与修正

首次完整语音／转发检查退出 1，停在 `ForwardFavoriteChecks.sending` 的「Async favorite completes; pending=1 downloads=1」；语音专项尚未执行，不计通过。收藏发送和预览的测试看见下载计数就恢复文件并一次性推进 `Handler.expire()`，但该计数在下载 worker 返回前发布，而生产 `FavoriteVoiceSend.runProbe` 在 `finally` 才安排 500 ms 探测。模拟时钟可能先推进，后登记的 delayed callback 不会随墙钟自动执行，于是仅 `Handler.drain()` 的等待停住；此前远端也保留同类等待失败记录。

仅在夹具的下载后发送／预览两处，先调用已有 `Session.await()` 等该轮 worker 实际退出，再恢复文件和推进模拟时钟。原 8 秒界限、正常发送／预览、取消、关闭、预算及零残留断言全部保留，未修改生产业务或调长等待。修正后完整语音与 15 套转发关联退出 0，见[最终关联日志](voice-and-forward.log)；[首次失败](history-voice-and-forward-failure.log)保留。

可复核回执见[验证汇总](results.json)、[全生产编译](sdk-result.json)、[编译输入](sdk-inputs.json)、[项目日志](project.log)、[昵称安装日志](nickname-installation.log)、[共享日志](sharing.log)及[导航核查](source-review.json)。完整编译原始日志留于备份目录；两套行为夹具复用前已比对本轮 988 项生产输入一致。最后只改夹具及文档，夹具已重新编译验证，没有重复全生产编译。

## 验收与 Git 交付边界

实际安装器 JVM 回归分别限定各自相关 owner；不能据此声明所有语音与昵称业务同时安装、全目录同开或设备验收通过。Android/R8、微信 ART、昵称实际显示／触摸和长期内存、GC、帧耗时仍待用户实机验收。远端已登记的语音基本验收保留其原范围，不转记为新版同页 UI 或本次昵称功能实机通过。

完成当前本地复验后按授权统一中文提交并推送 `dev`，以备份目录最终 `git-close.json` 中真实提交、联网远端同 SHA 及干净工作区为凭据。
