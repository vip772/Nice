> **PL 入库观察器（1.0.139／148）**：保留首次失败的异常类型；有新入库回调所有者时可重新申请，不增加轮询。旧报错首次触发仍未确认，详见[本轮审查](evidence/composer-chrome-20261212/REVIEW.md)。

> **当前空间目录（1.0.137／146）**：插件运行、列表、删除和ZIP统一使用微信 `Application.getExternalMediaDirs()[0]` 下的 `Nice/脚本插件`；页面显示真实路径。下方 `/storage/emulated/0/...` 仅为主用户示例，私有空间以页面为准。主媒体目录不可用时明确失败，不回退其他用户或卷；不自动跨空间迁移文件。源码／本地检查及实机边界见[首次注入修复审查](evidence/first-inject-ui-20261204/REVIEW.md)。

> 提交阶段补记：用户最新要求将全部本地修改提交推送；以下“仅本地保存”、旧HEAD及Git状态保留为提交前历史快照，当前交付范围见[提交交付记录](evidence/plugin-management/DELIVERY.md)。JNI优化尚未实施，新版实机、Android/R8和长期性能仍待验收。

> 当前管理页行为以[1.0.40插件管理](PLUGIN_MANAGEMENT.md)为准：开关自动运行，列表和状态自动更新，支持排序、删除和ZIP好友分享；启动选项与加载／刷新按钮已移除。本文下列使用步骤和限制保留1.0.34历史，不能据此寻找新版已删除的按钮。

> 本文描述旧isolated模式；当前api=2/runtime=host完整宿主能力见[API与编写指南](PLUGIN_API.md)。宿主源码512 KiB、目录合计2 Mi字符；isolated每插件64 KiB不变。

# Nice 基础脚本插件

适用于 Nice 1.0.34（43）、微信 8.0.78（versionCode 3180）主进程。当前提供 BeanShell 基础脚本、四个独立隔离进程槽位和 Nice Material 3 插件页；原生 Hook 只使用 libxposed API 102。

## 使用方法

插件总开关、启动加载和插件选择默认全部关闭。在微信入口打开 Nice，进入“插件”，开启总开关后刷新列表。勾选插件会加载，取消勾选会卸载；“加载”“重载”“卸载”和“加载已选”可手动操作。关闭启动加载时，重启微信后保持选择，但需在页面手动加载。运行状态是微信最近一次反馈，点击刷新更新，不进行后台状态轮询。

目录由微信主进程读取：

```text
/storage/emulated/0/Android/media/com.tencent.mm/Nice/脚本插件/
└── demo/
    ├── main.java
    └── info.prop
```

目录 ID 使用英文字母、数字、下划线开头，后续可含点或连字符，最多64字符，不允许连续两个点。`main.java` 必须是 UTF-8 文本；`info.prop` 可省略。示例：

```properties
name=演示插件
version=1.0
author=Nice
description=基础回调示例
process=main
```

`process` 只接受 `main` 或 `com.tencent.mm`；脚本本体始终运行在独立隔离进程。当前没有文件导入/管理页面、在线市场或 Agent。设置备份包含总开关、启动加载和选择 ID；**不包含脚本文件**，恢复时必须另行放回相同目录，文件缺失仍保留已选条目并显示缺失状态，可取消选择；不会绑定解释器。

## 脚本 API 与兼容范围

`main.java` 是解释执行的顶层脚本，不需要外层 Java class。可选回调如下：

```java
int messageCount = 0;

void onLoad() {
    toast("演示插件已加载");
}

void onHandleMsg(event) {
    messageCount++;
    if (event.get("content").equals("hello")) {
        toast("收到 hello");
    }
}

void onHostResume(event) {
    // event.get("activity") 为恢复的 Activity 类名。
}

void onUnload() {
    // 只做轻量脚本内清理，随后隔离进程退出。
}
```

`pluginId` 是目录 ID。`toast(String)` 最多200字符，每次回调最多4次，宿主另按每插件每秒最多1条限速。源码顶层执行后调用 `onLoad()`；单个插件的所有回调串行。没有定义的回调跳过；语法或回调错误会终止该插件。

消息 `event` 是脱离宿主对象的字符串 Map，可修改自己的副本，不能改写微信消息。仅在固定 AddMsg 方法成功返回后派发，包装入口同步委派到直接入口时合并为一次；不保证覆盖微信全部消息来源或离线补全，不承诺恰好一次业务投递。

| 字段 | 含义 |
| --- | --- |
| `talker` | 群 ID 优先，否则为 AddMsg 来源；不是完整账号方向归一化接口 |
| `sender` | 私聊来源；群消息存在 `发送者:\n` 前缀时取前缀 |
| `content` | 原始正文，保留群发送者前缀，最多16384字符；超限消息不派发 |
| `createTime` | 微信 `k4.o` 的无符号秒值字符串 |

页面恢复事件只含 `activity` 类名。消息类型和微信 Java 对象、账号/好友/群成员/媒体对象未开放。未实现旧 pl 的任意 Hook、宿主反射、好友或菜单 API、消息发送、文件和网络 API、Dex/Jar/Aar/So 加载。**旧插件不能据此视为直接兼容**，需按本 API 改写。

Java 调用限制为常用字符串、数字解析、Math、ArrayList、HashMap 和 toast。解释器 Guard 拒绝私有访问、反射、进程、线程、文件、网络和内部解释器入口；动态代码加载适配器拒绝 Class/Dex/Jar/Aar。Guard 是能力收缩机制，不构成经形式化验证的安全沙箱，系统隔离进程才是权限和不可协作循环的终止边界。

### 主进程 PL 兼容入口：消息长按菜单

上面的基础接口说明面向默认 `isolated` 脚本。仅在可信宿主脚本的 `info.prop` 明确使用 `runtime=host`、`api=2`、`process=main`，且 `main.java` **首行**为 `nice.usePlCompatibility();` 时，才有受管 PL 兼容入口。以下范围基于微信 8.0.78（3180）的精确绑定，不表示其他 PL 接口或整份脚本可直接运行。

- 在插件后台（例如 `onLoad()`）注册 `registerMessageMenu(title, callback)`、`(title, front, callback)`、`(title, iconPath, callback)` 或 `(title, iconPath, front, callback)`；省略 `front` 时追加到原生菜单之后。图标从插件自身来源／私有目录读取，在后台限额解码；图标不可读时保留文本条目。
- 回调参数是选中消息的脱离宿主对象的 `t.mma.hooks.items.script.ScriptMessageBean`，不是普通 host 的三字段 Map。读库发生在选中条目后、由所属插件后台完成；确认当前账户和数据库代际后才向主线程回调。过期或超限消息不派发，不代换同一会话的其他消息。引用消息在有界候选中确认发送者，无法确认时使用引用中的有效发送者，否则返回空字符串。
- `removeMenu(handle)` 支持本代加号和长按句柄；也可用句柄的 `remove()`／`unregister()`／`isRegistered()`。每插件最多4条长按菜单，全局最多16条；每插件一次只接受一个长按读库或待回调结果。关闭插件先使句柄与待回调失效，不卸载其他长按功能的共享订阅。

源码和本地回归不等于已发布。Android/R8、微信 ART、真实 WCDB／菜单和长期性能需另行验收。

## 资源与失败处理

| 资源 | 上限 / 处理 |
| --- | --- |
| 目录项目 | 128；全目录计数，超限拒绝本次扫描，保留上次列表 |
| 源码 / 元数据 | 每插件64 KiB / 8 KiB，UTF-8；目录源码合计524288字符 |
| 同时运行 | 4个，单插件独立 UID/进程和串行解释器；超额显示容量不足 |
| 微信端邮箱 | 32个待处理操作，单一排空任务，经 FeatureContext 共享工作池执行；拒绝明确反馈或报告 |
| 隔离解释器 | 每进程1线程、16个排队任务；积压拒绝并终止该插件 |
| 时间 | 绑定/握手5秒，脚本顶层或单回调2秒，卸载1秒；主循环 watchdog 请求结束自身进程 |
| UI | 状态请求最多1个，5秒超时；页面退出停止自动刷新，宿主断开清空快照 |
| 原生 Hook | 单独启用为2个消息目标及1个 Activity.onResume；与相关功能同开共享已有物理 Hook |
| 预算声明 | 修改2、通用句柄8、转交4、任务2、after2；缓存/宿主租约/observe/scoped均0 |

绑定和脚本启动采用 `WORKER → host linkToDeath → READY → LOAD` 握手。每次加载有独立 token，旧回执不能覆盖新加载。关闭先使代际失效、停止事件，等 Broker 清空和已登记脚本 Binder 死亡后才释放该代资源；代理异常退出时仍保留未死亡的插件进程计费。清理未结束时重新开启不能绕过旧代额度；由下一次控制/显式操作重试，不做常驻轮询。脚本死循环只能通过进程退出停止，线程 interrupt 不是退出证明。

未扫描或没有选择且启动加载关闭时不创建插件目录、不绑定 Broker、不启动解释器。扫描、源码读取和 Binder 发送在后台；高频 Hook 只做常量门控、已解析字段读取和受限快照，不同步等待脚本。关闭功能卸载本功能订阅，不清除其他功能的资源。脚本状态/错误不写正文、源码或异常消息。

## 接入、兼容与验收

完整链路为统一 Schema/ConfigStore → 宿主会话通知与刷新 → FeatureRegistry → ScriptPluginFeature → 微信端受管理 Hook → HostPluginRuntime → Nice Broker → isolated service → BeanShell。页面操作经现有 ResultReceiver 会话命令22，先刷新宿主配置，再交给插件邮箱。

同目标直接关联自动红包、自动收款；Activity.onResume 另关联艾特扩展、防撤回。余额没有同目标，但完整组合检查覆盖新增声明与现有全图预算。SharedPaymentMessages 只增加 `script_plugins` 在既有两条3180精确签名上的受审订阅，不扩展任意目标，不赋予脚本选择 Hook 的能力。订阅顺序沿实际注册顺序嵌套，红包/收款前置逻辑保持原有语义，脚本复制快照并在宿主成功后通知；宿主至多执行一次，异常原样传播，模块异常隔离。三所有者关闭按真实订阅数组移除，最后一个订阅负责物理卸载，失败保留额度并重试。

本地仅做 SDK/API102/Compose 定向编译、JVM 真实解释器和生产逻辑回归。Android Binder/UID/SELinux、实际隔离进程退出、manifest 合并、R8、微信消息及UI交互、至少60分钟同条件帧耗时/CPU/GC/长期内存均须另行验收；本地检查通过不代表这些结果。具体命令、输入快照与交付状态见[本次证据](evidence/script-plugins/REVIEW.md)。
