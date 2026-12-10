> **当前空间目录（1.0.137／146）**：插件运行、列表、删除和ZIP统一使用微信 `Application.getExternalMediaDirs()[0]` 下的 `Nice/脚本插件`；页面显示真实路径。下方 `/storage/emulated/0/...` 仅为主用户示例，私有空间以页面为准。主媒体目录不可用时明确失败，不回退其他用户或卷；不自动跨空间迁移文件。源码／本地检查及实机边界见[首次注入修复审查](evidence/first-inject-ui-20261204/REVIEW.md)。

> 提交阶段补记：用户最新要求将全部本地修改提交推送；以下“仅本地保存”、旧HEAD及Git状态保留为提交前历史快照，当前交付范围见[提交交付记录](evidence/plugin-management/DELIVERY.md)。JNI优化尚未实施，新版实机、Android/R8和长期性能仍待验收。

> 插件页在1.0.40（49）改为开关自动运行和事件刷新，新增显示排序、删除及完整目录ZIP微信好友分享。设置备份含开关、选择和顺序，旧启动选项退役。完整行为、资源和新版待验收范围见[插件管理](PLUGIN_MANAGEMENT.md)。

# Nice 宿主插件 API 2

适用于 Nice 1.0.40（49）、微信8.0.78（3180）主进程。默认关闭；`info.prop` 必须同时包含 `runtime=host`、`api=2`、`process=main`。未声明的插件保持原isolated接口，见[基础接口](SCRIPT_PLUGINS.md)。host插件与微信同进程，仅运行可信源码；这不是权限沙箱。旧pl脚本需按本API适配。

## 文件和入口

```text
/storage/emulated/0/Android/media/com.tencent.mm/Nice/脚本插件/my_plugin/
  info.prop
  main.java
  code/helper.dex          # 可选，也可用含classes.dex的jar
  native/arm64-v8a/*.so    # 可选，匹配微信进程ABI
```

```properties
name=我的插件
version=1.0
process=main
runtime=host
api=2
```

源码为UTF-8顶层BeanShell，无外层class；host源码≤512 KiB、isolated≤64 KiB、元数据≤8 KiB、扫描总源码≤2 Mi字符、目录≤128项，同时运行≤4。宿主读取本地源码，不经Binder搬运大源码或宿主对象。`pluginId` 是目录ID，`nice` 是 `PluginApi`。

可选 `void onLoad()`、`void onUnload()`、`void onHandleMsg(event)`、`void onHostResume(event)`。后两者仍使用原有有界字符串Map：消息含talker/sender/content/createTime，页面含activity类名。普通事件在每插件单工作线程串行执行；未定义回调跳过。脚本错误报告脱敏异常类型并关闭该插件。

## pl 源码兼容入口（开发中，尚未全量移植）

仅可信主进程宿主脚本（`info.prop` 中 `runtime=host`、`api=2`）可在 `main.java` 第一行精确声明 `nice.usePlCompatibility();`。首行支持 LF／CRLF；不带指令的 Nice 脚本不注入兼容全局函数，默认 `isolated` 不改变。该行不是 `nice.*` 方法，前一版宿主遇到此行会停止当前脚本，不会继续执行后续代码。

- 若写了精确首行声明，但未同时满足 `runtime=host`、`api=2` 和主进程准入，该条目会明确显示不支持，不运行、不占启动槽，也不阻止同目录其他插件加载。不自动回落或提升到另一模式；没有声明的脚本仍沿原 `host`／`isolated` 规则。
- 列表刷新只更新目录快照，不切换同一运行代的执行模式。已等待隔离连接的启动使用本代获准的源码；若要应用 `info.prop` 的模式变化，须显式重载（或取消再选择）。已经交给隔离进程的旧代等实际 Binder 退出后才允许切换；旧回执不改写新宿主代。

- 本地候选已接六组全局 `get`／`put`：`String`、`StringSet`、`Boolean`、`Int`、`Float`、`Long`，共 12 个签名。兼容配置沿用每插件私有 `config.properties`（读写仅在 worker、每文件 ≤64 KiB／128 项、键和值各 ≤8192 字符）。兼容键不是文件路径，读写不影响原 `nice.files()` 的键校验。保留 PL 的布尔别名、数字缺省与集合顺序；集合按换行保存。不会自动导入 pl 的 `config.prop`，脚本源码 ZIP 仍不包含 Nice 的私有配置。
- 支持 `toast(Object)`，显示文本带插件名，合计不超过 Nice 原短提示的 200 字符，仍经当前插件的 UI 队列。关闭后未执行的提示不会显示。
- `showModuleDialog(title, message)`／`showModuleDialog(title, message, position)` 在当前微信页面显示仅含文字和「确定」的提示。`position` 支持顶部／居中，默认底部；空标题或正文按空串处理。限标题 120 字符、正文 65536 字符，和 `nice.ui()` 共用每代 16 个待执行 UI 操作和 4 个对话框。不新增窗口类型、悬浮层或回调。返回 `true` 仅表示进入主线程队列；没有可用页面、队列满或投递被拒绝返回 `false`。派发前页面切换或旧代停用不显示，显示失败沿既有清理链释放。实际 Android 外观和定位待实机验收。
- `showModuleConfirmDialog`、`showModuleInputDialog`、`showModuleChoiceDialog`、`showModuleMultiChoiceDialog` 各有默认位置和显式位置重载，沿同一队列与四窗上限。确认回传 `Boolean`（取消或正常关闭为 `false`）；输入确认回传去首尾空白的 `String`（最多 4000 字符，允许空）；单选回传从 0 开始的 `Integer`；多选确认回传独立的只读 `Set<Integer>`（可为空）。输入、单选、多选取消不回传；选项最多 128 项、每项 256 字符。只接受当前解释器内定义的 `Consumer` 或能解析到本脚本 `accept` 的 `this`，也可传 `null`；不保留外部 Java 回调。回执最多一次，窗口关闭后在主线程沿既有 8ms 合作预算执行，页面或代际变化、显示失败不回传；解释器正忙时不阻塞、不重试，沿现有脱敏错误记录。
- 支持 `useOnLoad(methodName)`、`useOnUnload(methodName)` 和 `useCallback(callbackName, methodName)` 中的 `onLoad`／`onUnload`。仅当前活跃插件的脚本 worker 可以注册；目标是最多 64 字符的普通函数名，不能指向回调自身。沿同一个解释器和已有生命周期调用，不新建 worker／监听器。可以先注册再声明目标；已注册的目标无法调用时按 Nice 的回调失败处理。`onUnload` 在本代已停用之后执行，不能在其中重新申请资源或继续注册。其它未经接入的 pl 事件仍不接受注册。
- `void openSettings()`、`useOpenSettings(methodName)` 和 `useCallback("openSettings", methodName)` 共享同一个无参设置入口。Nice 仅对当前已运行的兼容脚本显示「插件设置」；点击后返回微信，入口在下一次主进程页面恢复时由同一代解释器调用（最多一个等待请求，5 秒有效）。回复成功仅表示已接收；微信未恢复、旧代已停用或解释器正忙时不会执行。设置回调与其它同步 UI 回调同用 8 毫秒合作预算，文件／网络等操作须另在脚本 worker 完成。
- `delay(long, Runnable)` 当前支持经典匿名类 `new Runnable() { ... }`，以及能解析到本解释器 `run()` 的脚本 `this`；不接收 Java 实例、其它解释器回调、Lambda 或方法引用。保留主进程主线程派发和每插件 128 个等待名额，负延迟视为 0、`null` 忽略。任务等本代初始化完成后派发；解释器忙时等实际释放，不阻塞主线程、轮询或提前重试。回调沿现有同步 UI 执行预算，不在其中做 worker 专属的文件／网络 I/O。容量超限丢弃新任务（每代至多每 10 秒报告一次）；系统队列拒绝不保留闭包。四个运行位（含实际退出前的清理代）最多等待 512 项，主线程最多另持有一个已启动的延迟回调。停用取消未开始任务，执行失败按单任务报告。原 `nice.later` 单代 16 项、worker 派发及名额保持独立。
- `reloadPlugin()` 异步重载调用者自身。顶层或 `onLoad` 请求等初始化完成后再交给现有插件管理队列，同代重复请求合并；重新读取脚本前必须等旧代真正退出。满队列拒绝并走现有日志，不新建线程或文件监听器；新代不是旧代的权限延续。
- `loadJava(path)` 在兼容脚本自己的 worker 和当前解释器中载入 UTF-8 辅助源码，共享当前命名空间和执行预算。可用插件源码目录内的相对路径或绝对路径；拒绝目录外路径、符号链接、循环及超过 8 层的包含，当前包含链的原始字节合计最多 512 KiB。不额外启动线程、不缓存源码，不可从同步设置／Hook 回调调用。成功载入可补充设置及消息回调，状态按外层包含合并通知；载入不是事务，不回滚此前已执行的脚本语句。普通 `nice.*` host 和 `isolated` 不提供此全局函数。实际 Android 运行待验收。
- `pluginDir` 是当前兼容插件源码目录的绝对路径字符串，可构造 `loadJava` 的目录内路径；即使系统媒体目录有路径别名，也不扩大授权边界。不是私有数据目录，仍不提供 `pluginDirFile`、全局 `scriptDir` 或其 `File` 对象；其它脚本模式不注入该变量。
- `registerPlusMenu(title, [iconPath], [front], Consumer)` 有四个 PL 重载，省略 `front` 时为 `false`；仅兼容主进程脚本的当前 worker 能注册。`front=true` 按注册顺序放在原生和 Nice 既有条目前，其他放在后面。点击先关闭菜单，由当前脚本的短时、非阻塞主线程调用门执行；传入匹配的前台 `Activity`，否则为 `null`。解释器忙、回调异常、脚本停用时，不让旧点击穿透到其他条目。
- 加号菜单每插件最多 4 条、全局 16 条，标题最多 128 字符。图标读取本插件的源码目录／私有数据目录，支持 PNG/JPEG/WebP（输入≤64 KiB，源最长边≤512，解码最长边≤64），超限或无效时仍显示文字，不在菜单渲染中解码。仅同一插件代能移除返回的句柄；支持 `isRegistered()`、`remove()`、`unregister()` 和 `removeMenu(Object)`。当前 `removeMenu` 只支持加号句柄；PL 消息长按 API 尚未接入，普通宿主脚本的菜单接口仍独立。
- `getFavoriteList(limit)`／`getFavorite(localId)` 仅在明确准入的 PL 主进程脚本 worker 中读取当前账号的收藏。列表取最近 1–200 行，单项按本地 ID；返回 `localId`、`id`（同为本地 ID）、`type`、`typeLabel`、`title`、`summary`、`rawTitle`、`rawSummary`、`totalSizeBytes`、`updateTimeMillis`、`tags`，不返回原生对象或附件路径。保留来源标题、语音时长、来源昵称、更新时间、容量及标签顺序。在微信 3180 两种存储后端上，收藏与标签查询使用同一账号收藏库，不从聊天库取收藏。
- 收藏原始文本及协议负载每条最多 128 KiB、单次最多 512 KiB，超出时整次拒绝，不截断收藏内容。每次标签 ID 至多 4096 次、每批 500 个 ID／行、每个标签名最多 2048 原始字节；输出按 1 MiB 逻辑权重限制。未就绪、身份更换或超限时返回空列表／`null`；没有发送、编辑或通用 SQL 入口。上述为本地回归后的合同，原生数据库、渲染与性能仍须实机核验。
- `findClass(String)` 按**已知二进制类名**查找，沿 `nice.findClass()` 使用当前微信 Application 的 ClassLoader，不初始化类；查找失败保留 `ClassNotFoundException`。不增加磁盘扫描、DexKit 句柄或 Hook；`findClassList`／`findMemberList` 的字符串定位尚未接入。
- `getFileType(String)`／`getAudioInfo(String)` 仅在当前插件实际执行的 worker 上读取本插件私有目录内的普通文件（相对路径或 `nice.files().path()` 返回的绝对路径，≤32 MiB，拒绝越界和符号链接）。前者复用 Nice 的 SILK 类型探测，未知返回 `0`；后者返回 `sampleRate`／`channelCount` 两个整数，已接纳的文件无可读音轨时沿来源保留 `44100`／`1`。路径未通过检查或后端不能创建时返回 `0`／空 Map。无文件写入、转码、上传或新线程；停用后不发布在途探测结果。
- `getDuration(String)`／`getDurationLimited(String)` 使用同一私有输入限制，分别返回毫秒 `long` 和最高 `60000` 毫秒；无法探测时返回 `0`。`getErrorMessage(int)` 返回兼容错误文案，不访问文件。
- `decodeAacFile`、`aacToPcm`、`m4aToPcm`、`decodeM4aFile` 使用同一受管 AAC/M4A → 单声道 PCM 后端，只在当前插件 worker 上执行。输入和输出均限本插件私有根内；输出目录须已存在，拒绝同路径和私有配置文件。成功返回 `0`；`-801` 为不可用输入，`-12` 为输出路径／空间／写入拒绝，其他由解码器给出。输出与旧文件及临时文件合计遵守原有 32 MiB 单文件、64 MiB／256 节点上限，成功才原子替换，取消与失败不交付部分文件。不新建线程、不操作微信文件；真实解码与性能待实机。
- `encodePcmToAac(input, output, sampleRate, channels)`／`pcmToAac(...)` 将本插件私有目录内的 16 位小端 PCM 写为 AAC-LC ADTS（非 M4A），默认 44100 Hz／单声道。采样率必须能用 ADTS 表示，声道数为 1–6 或 8，实际编码能力由设备决定。沿现有私有目录峰值和原子替换，失败保留旧文件；逐帧写入前检查字节额度。缺有效输入为 `-901`，缺输出分别为 `-11`／`-901`；编码、容量、目标或平台失败为 `-902`。每代从现有 64 个资源位预留一个 encoder 槽，不建模块线程；2 秒无进展或 30 秒合作截止，停止后不提交输出，已进入的不合作平台调用不强杀。释放失败继续占用旧槽，下一次有效编码或显式关闭重试，不同时启动第二个 encoder。真实 Android 编码待实机。
- `encodePcmToM4a(input, output, sampleRate, channels)`／`pcmToM4a(...)` 写单轨 AAC-LC 的 MPEG-4 容器，不是 ADTS 改后缀。默认 44100 Hz／单声道，输入为 16 位小端 PCM；按受支持的 AAC 采样率和 1–8 声道尝试编码。两入口都从当前插件后台执行，缺有效输入或空输出名返回 `-911`，编码、容量、目标或平台失败返回 `-912`。同 AAC 共用每代一个编码槽和既有私有目录配额；最多 20480 个样本，按样本预留容器空间，完成后再核实际文件长度。成功才原子替换旧文件；若原生封装器释放失败，临时文件仍占私有配额，后台恢复时再删除。`audio`／`audioBridge` 上同名调用也可用。Android 实际编码、容器播放和性能仍待验收。
- `mp4ToAac`、`mp4ToM4a`、`m4aToAac`、`m4aToM4a` 在插件后台取首个音轨（最多检查前 64 项），下混为 16 位单声道，按解码器实际采样率重新编码；兼容参数 `hz` 不强改采样率。输入和输出仍限本插件私有根，输入不得是输出。PCM 和编码临时件、旧目标共同受同一峰值配额约束。解码器和提取器完全释放后才启动编码；释放失败则返回失败并保留槽及待清理临时件。缺有效输入 `-801`，空输出名为 `-901`／`-911`，解码错误按来源减 `2000`，编码返回 `-902`／`-912`，事务或路径失败为 `-1051`／`-1061`。已有四个直接 PCM 解码入口也使用同一受管释放路径；其他格式转换未因此开放。
- `audio`／`audioBridge` 在显式兼容脚本内指向同一个受管媒体对象，上述 11 个已接媒体方法也可通过它调用，和全局入口共用同一个 owner 与限额。暂不提供来源的 `ScriptAudioBridge` 类、任意路径或其余转码/`startTransform`；这是部分门面适配。
- `useOnHandleMsg(methodName)` 和 `useCallback("onHandleMsg", methodName)` 可选择当前兼容脚本的单参数消息处理函数；未设置别名时调用 `onHandleMsg`。别名只影响该脚本的宿主派发，可以替换。事件在入队时固定已就绪的插件代；停用或重载的旧代事件不补发给新代。单次脚本回调异常只报告脱敏错误，不关闭其它脚本；普通 Nice host 及 isolated 的消息格式和错误处理不变。
- 兼容消息参数是现有四字段的只读视图：Map 键为 `talker`、`sender`、`content`、`createTime`，时间键仍是字符串；也可通过字段或 getter 读取 `talker`／`talkerId`、`sender`、`content`／`text` 和 `long createTime`，`getCreateTimeSeconds()` 转换毫秒时间。没有增加采集范围、字段或跨进程通路，也不提供原生对象。依赖完整 pl `ScriptMessageBean` 类型、消息 ID 或 XML 的脚本仍不兼容。
- `getLoginWxid()` 仅在该插件实际执行的 worker 上沿 `nice.data().account()` 的账号与数据库身份检查读取已有自账号 ID。一次调用只读取一次，去首尾空白；首次绑定前未就绪返回空字符串，不重试或增加账号缓存。绑定后未就绪、账号或数据库变化、容量错误、停用及非 worker 调用仍报错。`getLoginAlias()` 在同一条只读查询中取当前账号 ID 与独立的自定义微信号，确认同代账号和数据库后才返回；非空白别名保留原文，确认为空才回退去首尾空白的账号 ID。首次账号未就绪仍返回空，不读取其它联系人字段。
- `getFriendNickName(id)`、`getFriendRemarkName(id)` 和 `getGroupRemarkName(id)` 读取单个联系人的独立字段，不返回合并显示名。单参 `getFriendName(id)` 按备注、昵称、自定义微信号、ID 顺序取第一个非空值，保留原字段文字。使用已有账号和数据库身份检查，单字段最多 4096 字符。不查询头像/资料 Blob 或聚合联系人列表。
- `getGroupName(id)`／`getChatroomName(id)` 是同一只读入口；对 `@chatroom`／`@im.chatroom` 使用原生独立昵称，不拿备注替代，空昵称回退 ID。非群 ID 沿来源规则读取备注和昵称组合（不取自定义微信号）；账号、数据代际及单字段限额同上。`getGroupMemberCount(id)` 单独按来源主链读取有界 `memberlist`，统计非空片段，不去重；非群、空数据或缺行返回 0。它不是 `getGroupMemberList(id)` 三路并集的长度。
- `getFriendList()` 与 `getFriendListInfo()` 沿来源筛选好友（包含符合条件的自账号）；`getOfficialList()` 沿 `gh_` 前缀或非零认证标志筛选公众号。`getFriendList()` 返回 `me.hd.wauxv.data.bean.info.FriendInfo`，公众号返回 `t.mma.hooks.api.model.WeChatContact`，均为脱离宿主的值对象。`getFriendListInfo()` 返回 `wxid/nickname/remarkName/displayName/customWxId/gender/province/city/region/avatarUrl/avatarBackupUrl/type` 12 键映射，不含加密联系人标识。两个头像字段各保留原列值，不套单头像接口的回退，不获取图片。
- `getGroupList()` 返回 `me.hd.wauxv.data.bean.info.GroupInfo`；`getGroupListInfo()` 返回 `roomId/name/nickname/remarkName/displayName/owner/memberCount/memberList/rawDisplayNames`。群联系人没有对应群档时保留名称/备注回退，群主和成员为空。此处 `memberList` 来自原始 `memberlist`，保留非空片段、顺序和重复，不等于 `getGroupMemberList(id)` 的多来源并集。
- `getGroupMemberListInfo(group)` 返回 13 键：`wxid/displayName/groupNick/groupNickName/rawGroupNickName/nickname/remarkName/customWxId/gender/province/city/region/avatarUrl`。同一账号和数据库代际内，名单为空时至多查询 5 次、间隔 250 ms；可取消。每批成员资料至多 64 个，不把留存历史中的离群成员追加到当前名单。
- `getGroupNickName(group, member)`、`getGroupMemberName(group, member)`、`getFriendDisplayName(id, room)`、双参 `getFriendName(id, room)` 保留各自的群称呼和联系人回退。原始群昵称的显式空值与未命中不同：前者可抑制详情和 `getGroupNickName` 的历史回退，但 `getGroupMemberName` 仍能查历史。同一群内的显示回退可返回「备注 (昵称)」；空群参数的双参 `getFriendName` 走备注→昵称→ID，`getFriendDisplayName` 走昵称→自定义号→ID，和单参 `getFriendName` 不同。
- 显式 PL 脚本共用一份当前账号／读写数据库代的有界内存历史：启动预读、成功提交的 `chatroom.memberlist` 变更，及既有 `Bb` 成功插入观察可识别的群入群系统消息。不接仅 `roomdata` 更新、任意 SQL 或离群回调。新代不继承旧历史；同群变更太快而无法完整重读时，只保留后续实际观察到的名字，缺失的旧历史不伪造。历史未就绪、容量达到上限或来源连续性丢失时，依赖历史的查询可能拒绝；不影响已有普通宿主接口。历史上限 512 群／8 MiB 权重，64 群待刷新；原生和实机仍待验收。
- 上述列表仅限明确选择 PL 主进程兼容的脚本 worker；每次固定查询并关闭游标，前后校验账号与数据库。好友/公众号最多 2048 行、群最多 512 行；每次结果逻辑权重上限 2 MiB，单行资料原始输入最多 256 KiB、每次最多 4 MiB。超限拒绝整次结果，不悄悄截断；列表结果不缓存，不发网络请求、不提供宿主对象，不改变普通 `nice.*` 和 `isolated`。
- `get(url, headers, [timeout,] callback)`、`post(url, params, headers, [timeout,] callback)`、`download(url, path, headers, [timeout,] callback)` 各有 `Consumer` 和 PL 类型回调两种形式，共 12 个 `void` 重载。`HttpCallback.onSuccess(200, body)` 的 `200` 是来源固定值，不是网络状态；有正文的非 2xx 仍保留正文。错误回传 `null` 或 `onError(Exception)`，普通下载可返回非 2xx 的正文文件；`DownloadCallback.onProgress` 保留声明但这些全局入口不触发。仅接受当前解释器的脚本回调，网络和后续回调在原 owner worker 串行执行，不阻塞发起调用的同步 UI；16 个待执行任务和每代 1.25 MiB 待执行／执行中请求文本权重，不增线程。满额拒绝新任务；停用清除排队任务、尝试断开正在执行的连接，并屏蔽旧代回调。网络失败不把 URL、头或正文写入平台日志。
- PL 网络连接／读超时默认 30 秒，输入限制 1–300 秒；不自动重定向，`HttpURLConnection` 无独立写入超时，不能强制中断不合作的系统网络栈。POST 同源处理字符串 Map、JSON 和 `Uri.encode` 形式表单，编码后请求及文本响应分别限 1 MiB，头最多 32 项／累计 32768 字符，参数最多 128 项／累计 524288 字符。下载可传相对路径或本插件私有根内的绝对路径；目录猜名、空文件保留。单文件 32 MiB、64 MiB／256 节点是计入旧文件和临时文件的峰值，成功才原子替换，拒绝配置目标、越界和符号链接。与 pl 的共享外部目录及重定向策略不同，也不改变普通 `nice.http()` 的状态与超时合同。
- `downloadImage`／`downloadImages` 的 4 个 URL 重载使用同一受管传输，保存到本插件私有 `Image/`。保留扩展名推断、文件名清理和批量编号；图片仅认 2xx，单个失败回传 `null`，批量按顺序只返回成功文件。批量最多 32 个输入，每次任务 300 秒合作截止；在提交时复制有界输入，停用不继续下一项。这里不接收微信 CDN 密钥、消息或视频号宿主对象。
- `notify(title, text)` 提交高重要度系统通知，不是 Toast；点击使用不可变凭证打开微信首页，不关联联系人。仅兼容脚本可用，标题最多 256、正文最多 4096 字符，每代最多保留 8 个凭证，到限先撤最早一条。发布走现有脚本 worker；停用仅取消自己的通知及凭证，取消失败继续占用原代并由显式清理重试。独立退役任务共用一个有界工作线程，无新 Hook 或通知权限，不改变既有通知功能。系统频道保留用户设置，实际系统通知权限、显示和跳转待实机。
- `sendText(talker, content)`／`sendText(talker, content, callback)` 为两条仅 PL 模式可见的 `void` 入口。单聊保留原文字；两类群聊解析 `[AtWx=成员ID]`，按群昵称、联系人昵称、自定义号、ID 回退，并保留 `notify@all` 与顺序去重。异步 `Long(0)` 只表示原生队列受理；已进入本地队列但未能确认原生受理时回 `null`（不表示肯定未提交），本地队列满或代关闭可无回执。主线程调用只交给本代 worker，运行中未退出前保留所有权；不重试、不会合成消息事件。当前仅文本提交路径完成本地替身验证：来源文本装饰和写库驱动的完整消息回调尚未接入，真实发送／显示尚待设备。
- 保留既有 `pluginId`，另提供 `pluginName`、`pluginAuthor`、`pluginVersion`、`pluginUpdateTime`、`processName`、`pluginProcess`、`isMainProcess`、`isAppBrandProcess`、`hostVerName`、`hostVerCode`、`startedAt`。`updateTime` 来自 `info.prop`，限 128 字符；非法值只阻止当前插件启动。仍仅支持主进程。`moduleVer` 为实际安装的 Nice 模块版本名称，不是微信版本；只在兼容启动时从本模块包元数据读取一次，无法确认时为空字符串。`hostVerClient` 从既有受限客户端版本读取链获得，无法确认时返回空字符串，不拿包版本代替。

以上不是 pl 全 API 兼容声明：桥接门面、返回对象、其他重载和实际行为仍需逐项验证。宿主模式仍然不适合未知来源的脚本。

## 线程、任务与状态

- `nice.background(String callback,Object data)`：将自定义一参数回调排入同一工作线程，返回任务token。没有额外线程池。
- `nice.later(String callback,Object data,long delayMillis)`：0至86400000毫秒，返回token；到期后排入普通事件队列。无任务时无轮询。
- `nice.cancel(String token)`：取消排队/运行中的后台任务或延迟任务；返回是否找到并提出取消。interrupt不等于实际退出，不合作调用继续占用原线程/槽位。
- `nice.status()`：返回state/active/queued/running/delayed/resources/cleanupComplete。关闭先拒绝新调用，再提出任务/网络取消、Hook和Dialog清理，并在worker调用onUnload与清空解释器；主线程Dialog释放可能稍后完成，所有清理均完成才归还槽位。未完成清理继续占用槽位；明确操作触发重试，不轮询。Broker绑定失败或死亡仅停用该会话的isolated插件，host插件保持原状态和事件；isolated旧worker仍计费到真实Binder死亡，不因重连绕过。

每插件一个worker，排队16、后台登记16、延迟16、受管资源64；空闲15秒允许worker退出。解释器每次普通回调2秒合作预算、200000检查步、递归64层；同步Hook与UI回调8毫秒。平台HTTP等待暂停解释器墙钟预算，HTTP自身保留超时和取消。已进入的任意反射Java/JNI阻塞调用无法被强杀；违规直接创建的线程/资源不在自动接管范围。onUnload只清理脚本内状态，不能重新申请能力。

## Hook和反射

```java
void onLoad() {
    Class type = nice.findClass("某个已核实的微信类");
    java.lang.reflect.Method m = nice.method(type, "method", new Class[] { String.class });
    token = nice.hook(m, "after", "onAfter");
}
void onAfter(call) {
    if (call.error() == null) { /* 只做已准备好的轻量处理 */ }
}
```

`nice.findClass(name)`、`nice.method(type,name,Class[])`必须在worker查找。`nice.field(targetOrClass,name)`支持继承字段读取；`nice.invoke(Method,target,Object[])`保留宿主原异常。反射不自动管理对象或副作用，插件不得在UI/Hook执行耗时方法。

`nice.hook(method,phase,callback)` 支持before/after/replace，返回token；`nice.unhook(token)`释放。每插件8目标、四插件合计32。原生通过API102和FeatureContext独占入口安装，同一物理Executable与其他插件、observe/after/scoped/modify所有者冲突明确拒绝，不覆盖已有功能。不自动加入支付共享Hook。

Call提供 `receiver()`、`size()`、`argument(i)`、`argument(i,value)`、`proceed()`、`result()`、`error()`、`result(value)`、`error(Throwable)`。before可改参数或提前设置结果；after在宿主成功或异常后执行；replace必须proceed或显式给结果/异常。宿主最多一次，插件在proceed后出错复用已有宿主结果/异常。Call仅在当前线程和当前同步调用有效，返回后禁止保存使用；其他脚本回调忙时不等待，Hook回退保留宿主行为。同步Hook禁止I/O、扫描、等待和界面创建。

## 数据与账号 `nice.data()`

所有调用worker-only，首次绑定当前账号和DB弱身份；账号/DB变化拒绝旧代操作，重新加载后重新绑定。游标在平台内try-with-resources关闭，不返回DB/Cursor，不关闭微信数据库。

| 方法 | 结果 |
| --- | --- |
| `account()` | 当前微信账号ID |
| `name(id)` | 联系人备注/昵称或ID |
| `groups()` | 当前有界群ID列表，最多512 |
| `members(group)` | 群成员ID，依据当前数据库 |
| `memberName(group,member)` | 群内名称→持久群名→联系人名称 |
| `friends(after)` | ContactPage：ids()/names()/avatars()/more()/next()；每页最多128，传空字符串开始 |
| `query(sql,String[] args,int maxRows)` | `List<Map<String,Object>>`，支持null/long/double/String；不返回BLOB |
| `write(expectedAccount,sql,Object[] args)` | 明确的写入口，无自动重试 |

查询只接受单条SELECT，参数化传值，SQL≤8192字符、参数≤128/每项16384字符；结果≤1000行、32列、单格16384字符、合计1 MiB。超过任一限制抛错，需SQL `LIMIT`和keyset分页，不能把截断当完整统计。写入仅接受INSERT/UPDATE/DELETE，禁止多语句、DDL、事务、ATTACH、PRAGMA和文件/扩展函数；参数限常见标量及有界byte[]，须传预期账号。写后身份变化会报告结果含糊，禁止直接重试；数据库写入可能触发现有观察器，不承诺任意SQL副作用隔离。群聊示例只读。

## 私有文件/配置/缓存 `nice.files()`

数据根为微信app私有 `files/nice-plugins/<pluginId>`，与外部插件源码目录分离。`path(relative)`只返回该根内路径；`read(relative)`/`write(relative,byte[])`、`text(relative)`/`text(relative,String)`、`delete(relative)`均worker-only。拒绝绝对路径、穿越、冒号、反斜线和符号链接；深度≤8、节点≤256、总文件64 MiB、单文件32 MiB。写入临时文件后原子替换，失败保留原文件。

`get(key,fallback)`/`put(key,value)`为独立properties配置：128键、键64字符、值8192字符、总64 KiB。`cacheGet(key)`/`cachePut(key,byte[])`复制数据，LRU≤64项/1 MiB，关闭清空。私有持久文件和配置关闭不删除。Nice统一备份仅含平台开关/选择/显示顺序；脚本、私有数据、API凭证不在通用备份，需用户单独迁移。不记录正文或凭证到日志。

## 网络 `nice.http()`

worker-only `request(url,method,Map<String,String> headers,String body)`返回Map：status整数、body字符串、contentType字符串；支持http/https、GET/POST/PUT/DELETE，不自动重定向，凭证放header，不放URL。URL≤4096，headers≤32，单头名128/值8192字符，禁止换行；请求体≤1 MiB、响应≤1 MiB，连接10秒、读取30秒。非2xx保留状态和有界错误体，脚本必须检查status。响应不进日志。

`download(url,headers,relative)`只接受2xx，≤32 MiB，写入私有文件并返回路径。关闭/取消会尝试disconnect，finally归还句柄。系统网络栈/JNI不合作时仍等待真实退出，不能把取消返回值当退出证明。

## 菜单、界面与用户操作

`nice.messageMenu(title,callback)`登记消息长按菜单并返回token；`nice.removeMenu(token)`释放。每插件4项、全局16；只有存在菜单时安装2个3180精确目标。callback在worker收到Map：talker/messageId/content，正文≤16384字符。View.tag仅在菜单打开时有界解析，不查询数据库。未知条目继续微信处理，插件条目派发一次；宿主菜单异常保留原异常。最后条目卸载两个物理Hook；失败句柄保留可重试。

`nice.ui()`：

- `toast(text)`：异步短提示，≤200字符。
- `report(title,body,String[] actions,callback,context)`：有界可滚动报告，≤8操作；点击后worker回调收到context副本及action。
- `input(title,initial,secret,callback,context)`：≤8192字符输入，确定后worker收到value；secret使用密码输入。
- `choices(title,String[] choices,callback,context)`：≤128项；回调含index/value。
- `run(callback,data)`：主线程轻量回调UiEvent，`activity()`仅当前UI线程访问有效Activity，`data()`读输入。
- `activity()`：只能在UI回调内取得当前弱引用Activity；无页面/销毁时报错。
- `attach(Dialog)`：在UI回调中把自建Dialog交给owner，随后show；关闭自动dismiss，重复清理不会重复堆积同一Dialog释放任务；派发拒绝或dismiss异常保留未完成状态，显式重试。最多4 Dialog，不得覆盖平台设置的dismiss监听。
- `image(relative,title,body)`：worker离屏生成PNG报告，不读取屏幕，Bitmap最终recycle。标题120、正文24000字符、最多96行/宽1080；超过限制需拆页。

UI排队16、报告正文65536、context16键，回调只有有界数据。Activity不由平台全局强持有；插件不得自行保存Activity/View。关闭使迟到UI操作失效，dismiss完成前仍计清理未完成。

## 消息发送 `nice.messages()`

worker-only `text(talker,text)`、`image(talker,privateRelativePath)`、`file(talker,privateRelativePath)` 返回boolean；文本≤32768字符，媒体≤32 MiB且非空，调用前复核账号。使用3180核实的原生队列/图片服务/文件逻辑，无新增发送Hook，不使用红包/收款队列、去重或支付状态。true仅表示原生入口受理，不证明送达；不自动重试，用户确认目标后调用。失败抛错或false，文件交接前失败或复制被取消时清理已创建副本；CREATE_NEW避免覆盖/删除已有目标，复制期间检查关闭/interrupt/32 MiB增长上限；交接成功后归微信所有。

## Dex/Jar/So `nice.code()`

worker-only `load(sourceRelative,nativeDirectoryOrNull)`返回ClassLoader。源码包路径相对外部插件目录；Dex≤16 MiB或Jar必须含有界classes.dex，拒绝纯JVM class Jar；SHA256命名复制到私有只读文件，Android14在写入前设置只读，用DexClassLoader和私有优化目录。标准单文件DEX仅接受035/037/038/039/040，检查112字节header、file_size、little-endian、SHA-1与Adler32；拒绝041容器和损坏的Jar内classes.dex。该检查不是ART指令/引用验证，Android版本不支持的指令仍由ART拒绝。最多4加载器；同一代码/native目录在本代复用，不支持原地热替换。父加载器先模块API，再微信loader。加载器强引用关闭清空，类静态资源不保证即时卸载。

So目录由插件明确指定ABI子目录，≤8库/每库16 MiB，校验ELF、进程位数、little-endian及ARM/ARM64/x86/x86_64机器类型。库复制到私有只读目录并作为DexClassLoader原生查找路径。`initializeJni(loader,className,method)`要求无参static void初始化器确由该loader定义；初始化器从自己的类调用System.loadLibrary。ELF通过不代表依赖库、导出符号、JNI_OnLoad或SELinux通过；失败反馈且不自动重试。So/JNI和静态资源可能一直驻留到微信重启，关闭不能宣称卸载。

## 验证边界

生产代码SDK/API102/Compose定向联编、真实解释器和平台替身专项见[交付索引](PLUGIN_PLATFORM_DELIVERY.md)与[证据](evidence/plugin-platform/REVIEW.md)。编写、pl脚本适配与集中验收步骤见交付索引。2026-11-12用户先确认群聊分析、Hook及Dex成功，后在JNI清单后反馈“出现42了，算全部成功。完成后不提交推送。”据此群聊业务、宿主Hook、Dex、JNI四组基本手动验收4/4，见[确认范围](evidence/plugin-platform/device/USER_ACCEPTANCE.md)。未单独提供可选AI/发送明细、Hook具体计数或原始日志；JNI明确报告42并整体确认，未另附重复调用及关闭逐项记录。[JNI准备证据](evidence/plugin-platform/device/jni-preparation.json)保留准备时快照，[手动步骤](PLUGIN_HOST_DEVICE_TESTS.md)供复测参考。上述1.0.39验收登记仅本地同步文档，不暂存、不提交、不推送；1.0.40源码管理项另见文首。Android/R8、同目标冲突及完整多功能开关矩阵、数据库并发与页面生命周期/异常矩阵、其他Dex/Jar格式与动态代码失败路径、JNI/SELinux异常和原生驻留语义、至少60分钟同条件性能内存仍待独立验收。