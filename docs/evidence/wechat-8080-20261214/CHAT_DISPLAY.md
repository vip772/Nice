# 聊天显示适配审查

本页记录8078／8080时间样式、消息气泡、消息文字颜色和共享聊天绑定的本地证据。完整微信进程、ART、Android/R8产物、像素与60分钟同条件性能尚未验收。未运行Gradle、构建或安装APK、操作微信或追踪CI。

## 原生合同与实现

8080按精确声明绑定 `nm5.g.h(qw5.s0,qw5.c,int,int,boolean,List):void`、`com.tencent.mm.ui.chatting.adapter.k.C0(qw5.s0,int):void`、`com.tencent.mm.view.recyclerview.WxRecyclerAdapter.D0(qw5.s0,int,List):void`。itemView是View；模型沿 `qm5.d.d:xn5.a` 和 `xn5.a.b:storage.f9` 取原生消息。f9的msgId、serverId、createTime、type、isSend、content、talker原生字段逐项校验，timeTV从viewitems.h0声明读取。

文字颜色和详情的完整绑定使用k声明的getItem(int)，每次最多调用一次；失败报告并让原有样式／标签恢复，不在8080继续广扫adapter字段。独立微信深色状态为8080 `ok.D()`，8078仍为 `gk.D()`；K不表示当前深色状态。record详情仍绑定原生h0.getView，8080枚举字段改为 `gd5.nr0.I:int`。

SharedChatBindings的8080准入只授已审owner：详情三目标；文字颜色full/payload；气泡、时间和防撤回行显示item。新版mention、swipe_quote和历史发言记录未因同用绑定而获得准入。容量、稳定排序、单次原生调用及失败清理责任保持。

## 当前生产准入回归

以下命令均在仓库根目录执行，依赖SDK目录仅复用依赖与平台；脚本重新编译当前core、共享绑定、合同、生产manifest及三个显示运行时／安装器。它不代表当前全项目SDK重新通过。

```sh
python3 scripts/check_chat_display_8080.py \
  --sdk-classes /tmp/nice-wechat8080-sdk-final \
  --message-fixtures /tmp/nice-wechat8080-voice-v2/fixtures \
  --work /tmp/nice-chat-display-manifest-v1 --manifest
```

退出码0；日志 `/tmp/nice-chat-display-manifest-v1.log`。8078与8080各自time、text、bubble六套全部通过。这里使用生产FeatureDefinitions和HostCapabilityManifest，无pending requirements替换。生产三功能要求DEX及各自独立cap，双profile manifest已授对应cap。

```sh
python3 scripts/check_chat_display_admission.py \
  --sdk-classes /tmp/nice-wechat8080-sdk-final \
  --display-work /tmp/nice-chat-display-manifest-v1 \
  --work /tmp/nice-chat-admission-v2
```

退出码0；日志 `/tmp/nice-chat-admission-v2.log`。12负例为三功能分别缺cap、UNKNOWN即使拥有全部cap、8080仅外来LEGACY_CONTRACTS和DEX、强制绕过registry requirements直达真实安装器缺cap guard。前三种保留生产requirements，第四种仅为测试改成DEX触达guard。均无原生Hook及cache residue。

覆盖包括：时间custom／hidden／original三模式60次启停、128行恢复、详情／行显示共享160次重开；文字四选择、微信独立深色、payload／同消息rebind、128绑定／256view、Neat及扫描上限；气泡14slot、512alias、256行、与真实文字颜色80轮双向启停、失败恢复、配置归档／导入；安装回滚、主线程队列拒绝、清理债重试与迟到回调。Android组件、原生方法体、图像解码和Binder为显式替身。

## 失败记录及发布边界

早期display-v5的8078三套已通过，8080文字测试仍要求旧data广扫fallback而失败；v6修正新版exact-getter合同后time／text通过，但气泡预算拒绝测试遗漏本地pending注册导致失败；v7气泡补注册后通过。最终manifest-v1按生产发布图完整重跑通过，上述失败未抹去或冒充完整成功。

共享绑定或RecallRendering的8080字段迁移不等于anti_recall完整支持，其收包、自撤回保护、记录和内容选择链另需验证。消息详情普通绑定、record和桥早期双版测试通过也不代表卡片容器完整合同或MESSAGE_DETAILS发布准入已完成；详情后续结果单独记录。未扩任何资源上限、Hook容量或配置字段；准入权重不是进程RAM实测。
