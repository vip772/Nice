# 好友直达：3180 原生相册适配记录

日期：2026-12-02。版本保持 **1.0.136（145）**；目标为微信 **8.0.78（3180）主进程**。本适配只新增 [FriendDirectNativeAlbum.kt](../../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectNativeAlbum.kt)，不修改微信原生类、当前群处理或原生回调槽。

## 已核实的原生入口

DexSQL 对用户提供的 `微信8078.apk` 精确查询确认 `GalleryEntryUI`、`AlbumPreviewUI` 和 `ImagePreviewUI` 均在 `classes10.dex`；本轮实际使用的是 `GalleryEntryUI → AlbumPreviewUI`，不存在 `PhotoPickerGalleryUI` 的可用声明。入口类为 `com.tencent.mm.plugin.gallery.ui.GalleryEntryUI`。

[GalleryEntryUI.smali](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/com/tencent/mm/plugin/gallery/ui/GalleryEntryUI.smali#L127-L135>) 的 `onResume()` 将非预览请求改为 `AlbumPreviewUI`，调用自己的 `startActivityForResult(intent, 0)`；[onActivityResult](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/com/tencent/mm/plugin/gallery/ui/GalleryEntryUI.smali#L39-L80>) 将成功 Intent 原样 `setResult(-1, intent)` 并结束入口页。入口 Intent 因而必须让自有 nonce 继续透传到 Album 页。

[AlbumPreviewUI.onCreate](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/com/tencent/mm/plugin/gallery/ui/AlbumPreviewUI.smali#L19341-L19494>) 读取以下参数：

- `query_source_type=7`；[Y7()](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/com/tencent/mm/plugin/gallery/ui/AlbumPreviewUI.smali#L5294-L5328>) 精确将 7、8、43、44 视为直接本地路径回传模式；
- `query_media_type=3`；[网格选择分支](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/com/tencent/mm/plugin/gallery/ui/AlbumPreviewUI.smali#L3639-L3735>) 对 query type 1 拒绝视频、对 query type 2 拒绝图片，type 3 不触发这两项拒绝，因此允许图／视频混选；
- `selection_confirm_mode="tap"`，单项点击进入 `H7()`，不走发送按钮路径；
- `max_select_count=1`；
- `key_can_select_video_and_pic=true`。

`FriendDirectNativeAlbum` 不设置 `GalleryUI_FromUser`、`GalleryUI_ToUser`、`album_query_session_id` 或任何群发送参数，也不启动 `SendImgProxyUI`。因此本入口只选择，不会借用当前群的原生发送流程。

## 返回 Intent 与路径合同

[AlbumPreviewUI.H7()](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/com/tencent/mm/plugin/gallery/ui/AlbumPreviewUI.smali#L3639-L3900>) 的直接单选回传为：

- 图片：`CropImage_OutputPath_List`，单元素本地路径列表；同时可能带 `key_select_multi_pic_item` 原生 MediaItem 列表；
- 视频：`is_video=true`、`video_full_path`，以及单元素 `key_select_video_list` 本地路径列表；
- 选择完成后调用 `p8(-1, intent)` 并结束页面。

[p8()](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/com/tencent/mm/plugin/gallery/ui/AlbumPreviewUI.smali#L22265-L22294>) 在没有 `album_query_session_id` 时调用普通 `Activity.setResult(code, intent)`；随后入口页原样透传。适配器只解析单元素列表，视频同时比较 `video_full_path`（若存在）与列表首项，拒绝图／视频同时存在、多个路径和不一致结果。

返回 DTO 固定为：

```kotlin
data class Selection(
    val kind: FriendDirectReplySender.Kind,
    val path: String,
    val mime: String,
)
```

回调固定为 `open(host: Activity, received: (Selection?, Boolean) -> Unit)`：取消为 `(null, false)`，成功解析失败或格式不接受为 `(null, true)`，成功为 `(selection, false)`。主线程只解析 Intent、校验绝对本地路径形状和按扩展名给出 MIME；不在主线程打开文件、读取文件、复制或发送。源文件由用户／微信图库所有，适配器不删除；父 Runtime 唯一受管工作线程使用路径打开并交给现有 `FriendDirectReplySender.prepare()`，由其复制到既有私有输入目录并负责 FD 关闭。`content:`、`file:`、空路径、NUL、超长路径均拒绝；未知扩展名保留 `image/*`／`video/*`，最终媒体格式与大小边界仍由 worker 侧 Sender 校验。

## MMFragmentActivity 结果订阅与代际隔离

3180 的 `MMFragmentActivity` 有 `registerMMOnFragmentActivityResult(com.tencent.mm.ui.yc):void` 与对应 unregister；`yc.mmOnActivityResult(int,int,Intent):void` 是独立列表回调，不改 `onActResult` 原生单槽。适配器由工作线程解析声明方法，主线程注册 Proxy，并在结果回调中只捕获本次 request code。

每次请求生成独立 `long` nonce，并派生独立 request code（`0x6000..0x7FFE` 高区间）；入口和 Album Activity 携带私有 key `com.nice.mm.frienddirect.album_request_id`。`ownsActivity(Activity)` 必须同时满足：请求仍 active、未关闭、包名为 `com.tencent.mm`、类精确为 `GalleryEntryUI` 或 `AlbumPreviewUI`、Activity Intent nonce 等于当前 request nonce。无关同类相册、旧请求和其他工具页面不会被保留为当前宿主。

原生 `yc` 结果回调不直接注销自身：先把 `(resultCode, Intent?)` 放入当前请求，再通过 Runtime 已有受管主队列延后 unregister 和 DTO 交付，避开微信遍历 `onActResults` 时的迭代修改。重复 callback 在 pending 已存在时忽略。`cancel()` 只取消当前请求且可再次 `open()`；`close()` 永久封闭，已排队结果进入 cleanup-only 路径，不再调用 Runtime 回调。关闭时 unregister 失败保留 current 和清理债，`cleanupComplete()` 在实际 unregister 成功后才为 true。A 请求取消后 B 请求开启时，B listener 只接受 B 独立 request code，A 的迟到 code 不会交付给 B。

## 验证与边界

已完成的静态依据：

- DexSQL 精确类定位：`AlbumPreviewUI`／`GalleryEntryUI`／`ImagePreviewUI` → `classes10.dex`，命令退出码 0；
- Album smali 的 `onCreate`、`H7`、`Y7`、`p8` 及 GalleryEntry 的 `onResume`／`onActivityResult` 已按上列行号读取；
- JADX 单类输出虽报告反编译警告退出码 3，但生成的辅助源仅用于定位，关键结论以 smali 为准；
- `git diff --check` 在适配器两项补丁后退出码 0；父代理正在运行最终 SDK37/API102/Compose 组合编译与相册／Runtime 夹具回归。

本记录不宣称 Android/R8、ART、真实图库权限、相册视觉／触摸、横竖屏、大字体、宿主返回时序、真实复制／发送、服务器送达或长期性能已通过。未运行 Gradle／APK、未操作手机或微信、未追踪 CI。真实设备验收需覆盖取消、迟到结果、原 host 与 Album resume 顺序、账号／数据库身份变化、重复打开、关闭 unregister 失败重试及图／视频各一例。
