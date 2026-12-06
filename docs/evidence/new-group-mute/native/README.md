# 微信3180静态合同片段

- 来自用户授权的微信8.0.78（3180）APK，只读分析。采用 DexSQL 查询目标与调用者 → JADX 阅读上下文 → Smali 核对关键分支。
- 这里只保留本功能所需的方法及调用者合同；没有APK、完整反编译树、联系人、聊天内容或设备运行采集。
- `.smali` 在仓库中仅规范化文件末尾多余空行，方法体不改；原始输出保留在任务临时目录和固定最终备份的 `native-original/`。
- `contact-sync`：联系人同步的初始化／GetContact、成员与入群字段；`create-members` 和 `created-members-callers`：普通及OpenIM建群／加人调用关系。
- `member-read` 与 `member-read-contract`：u1.m委派的成员串读取及split／LinkedList分配，用于否定初稿32KiB预算。
- `server-clock-read`：原生秒时钟及本地回退；`native-contact-copy`：联系人clone。
- `sdk-backend`、`openim-mute`、`notify-setter` 和 `contact-mute-state`：普通／OpenIM原生免打扰与联系人字段。
- 静态合同不是ART Hook执行或服务端送达证据；本地夹具使用这些签名，但不能替代实机验收。详见上级审查记录。
