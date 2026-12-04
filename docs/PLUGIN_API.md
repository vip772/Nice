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