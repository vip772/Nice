> **2026-12-06 冷启动已有我页补接管**：配置未丢失，冷态未登记adapter；仅前台resume即恢复的同对象证据已保存。安装后在既有合并主线程刷新中单次读取已有Launcher／HomeUI／MainTabUI.o[3]，不创建页面或合成resume；原生q一次与临时隐藏集、关闭恢复和额度保持。旧生产负例成立，当前716断言、SDK及共享管理器检查通过；新版实机未验收，详见[续修审查](evidence/contacts-cold-start-20261206/REVIEW.md)。

# 隐藏条目

入口：功能 → 美化功能 → 隐藏条目。页面采用 Nice 当前 Material3 主题与共享开关行，分类入口最小高度 52dp，开关行沿用 `PaymentSwitchRow` 的 48dp；同页分三组，不增加总开关。

七项设置默认关闭，均包含在统一配置备份中：

| 组 | 设置 | 原生目标 |
| --- | --- | --- |
| 我页面条目 | 收藏 | `settings_mm_favorite` |
| 我页面条目 | 朋友圈 | `settings_my_album` |
| 我页面条目 | 作品 | `settings_my_finder_album`、`settings_my_finder_and_biz` |
| 我页面条目 | 小店与卡包 | `settings_mm_cardpackage`、`settings_mm_cardpackage_new` |
| 我页面条目 | 表情 | `settings_emoji_store` |
| 主页电脑登录 | 电脑登录状态 | 仅电脑／锁定电脑图标 tag 对应的登录栏 |
| 输入框语音图标 | 输入框右侧语音图标 | 真实 `ChatFooter` 内 ID 为 `0x7f0a64c1` 的 `SpeechInputLayout` |

保留左侧语音输入切换、其他页面的语音控件，以及平板／手表登录提示。

## 宿主与业务

移植依据为 pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 中的 `MeEntryVisibilityFeature.kt`、`MeEntryVisibility.kt`、`ExtraEntryVisibility.kt`、`ExtraEntryVisibilityRuntime.kt` 和设置定义。仅适配 Nice 架构、资源归属、配置键和主题；不引入来源界面框架、旧 Hook 桥或额外业务模式。

支持微信 8.0.78（3180）主进程 `com.tencent.mm`，使用宿主 Application 的 ClassLoader 和原生 libxposed API102。目标在控制线程按所选子功能解析，无备用版本猜测。

“我”页在原生偏好列表重建期间临时叠加隐藏键，执行后撤销本功能新增的键，保留微信原本隐藏的条目。电脑栏和右侧语音记录原可见性，原生更新前归还、成功后重新应用；关闭时只在当前仍为本功能写入的 `GONE` 时恢复，保留其他后续可见性写入。电脑关闭另请求原生 BannerHelper 重建共享头部。

保持任一开关开启时，配置更新在同一代刷新已登记页面；语音和电脑各自释放自己的订阅，全关后释放整代。首次捕获页面仍依赖对应原生生命周期；语音开启另有一次最多 4096 节点的当前页面查找，无轮询或延时重刷。

## 生命周期与资源

功能 ID 为 `me_entry_visibility`，路由为 `hidden-entries`，七个 Boolean 键均为 `me_entry_visibility.<名称>` 且采用 `BackupPolicy.INCLUDE`。

十个修改订阅经 `FeatureContext` 持有：六个独占、三个精确生命周期共享、一个现有 Footer attached 共享。生命周期共享保留沉浸／置顶分组的成功观察权限；本功能作为外层修改，最终过滤在现有消费者之后落地。未改变通用冲突规则或其他消费者顺序。

声明为 11 个通用句柄、1 个所有权句柄、1 条／128 KiB 状态缓存、12 个会话资源槽；新增生命周期物理分区 3，Footer 既有分区仍为 3，无新增任务或能力租约。每类弱 owner 最多 32，恢复记录合计最多 128 View。主线程更新合并；关闭先使旧代失效，恢复未完成时保留状态预算并阻止新代。

本轮总申报、全部验证及补充底栏日志修复见 [审查记录](evidence/entry-visibility/REVIEW.md)。128 KiB 是资源准入权重，非实测进程内存。源码／JVM／SDK 检查不代替 Android/R8、ART、实际显示触摸或至少 60 分钟的同条件性能验收。
