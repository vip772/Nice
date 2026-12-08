# 朋友圈卡片有界重验与绘制合同复核

## 范围与交付状态

- 仓库 `/root/Nice`，分支 `dev`；基准 `0a4ab19c3a8997aa2c0f067f9664c2c5bebb2ff4`。本轮接续既有未提交代码、测试和证据，未重置或丢弃工作区。
- 版本保持 **1.0.139（148）**。范围仅朋友圈卡片及共享绘制器的直接消费者首页卡片；不改分组业务、原生背景、模型、触摸、Hook 签名、配置或存储。
- 用户要求提交后自行实机验证。本轮源码修正和允许的本地检查已完成；Git 交付以固定备份目录中的 `git-close.txt` 实际提交、推送及远端同 SHA 回执为准。
- **设备端间歇显示尚未唯一归因；深色模式显示不完整的设备根因未定位，新版实机未验收。** 本文不将本地替身通过视作截图问题全部修好。

## 1. 暂态身份后的单次预绘制重验

`SnsCardSource.edges()` 在 holder 位置／数据对象身份不稳定时返回负数；原恢复机制保留行状态，但合并 Handler 重放仍不稳定时，没有布局完成后的专门重验入口。后续绑定、提交或挂接事件未必紧接着发生。

`SnsCardRuntime.replayVisible()` 仅在该次可见行检查返回暂态时，为已归属的 `ListState` 登记一个 `OnPreDrawListener`，在下一次绘制前执行一次重验：

- 每列表至多一个，最多两列表；重复事件合并，不逐行分配回调。
- 回调先注销自身，再重新核查 owner 活跃及列表 attached，使用当时的 adapter／holder／数据身份。
- 仍不稳定不自行重排，不取消原生绘制；后续原生事件负责新的检查。没有轮询、延时重刷或逐帧常驻观察。
- 列表 detach、功能关闭、列表释放时注销；失效回调不得清除新登记的回调或操作新代状态。注销失败保留状态，沿原有失败清理路径报告并重试，不虚报释放。

这是源码可确认的恢复机会补充，不证明设备上所有缺项都命中了该分支，也不保证下一次预绘制时原生身份必已稳定。

## 2. Paint 合同与 Drawable alpha

Android `Paint.setColor(int)` 的输入包含 alpha，并重设先前 `setAlpha()` 的值；`getAlpha()` 等价于 `getColor() >>> 24`。依据：[AOSP Paint.java](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/graphics/java/android/graphics/Paint.java)。原绘制器每帧已有 `setColor(color)` 和 `setColor(0xffffffff)`，因此**不存在此前声称的“内高光 alpha=72 自动泄漏至下一帧外边框”这一证据链**。

本轮修正的是独立的 Drawable 合同：原 `Border.setAlpha()` 只写入 Paint，随后 draw 的 setColor 会覆盖它。现独立保存 Drawable alpha，再按如下语义合成：

- 外边框：颜色自带 alpha × Drawable alpha／255。
- 外侧玻璃高光：Drawable alpha；渐变自身透明度保持。
- 内侧高光：72 × Drawable alpha／255。
- 默认 Drawable alpha=255 时维持原有颜色与高光强度，不强行加亮深色边框。

共享的首页／SNS Paint 替身同步校正颜色与 alpha 联动；新增合同断言及逐 draw-call 透明度记录。没有 GPU 像素模拟。**尚无设备证据说明外部 Drawable alpha 是用户深色不完整的原因；该合同修正不记作深色故障已定位或已修复。**

## 3. 依赖、所有权与预算

- 未新增、删除或替换 Hook，沿用微信 8.0.78／3180 主进程 Improve 主时间线的绑定、回收、成功提交和恢复入口；精确目标及安装链见[原接入审查](../sns-card-20261207/REVIEW.md)。经典 ListView、个人主页、封面及折叠页仍不支持。
- 同目标关联为朋友圈防撤回成功提交观察及共用恢复订阅；共享绘制直接消费者仅首页卡片和朋友圈卡片，各自持有 Border、行状态及 owner，不共享业务开关或模型。相关真实安装器组合、两种启停顺序和独立清理已本地回归。
- 新增平台监听归属现有 `ListState` 及已转交 `SnsCardRuntime`，不是额外的 FeatureContext session。每列表增加至多一个回调和 observer 引用，最多 2 个；计入原固定 8192B 列表／运行时状态余量，不新增线程、队列、业务任务或像素缓存。
- 功能准入权重前后均为 `128 × 4096 + 8192 = 532480B`；66 项定义全局缓存前后均为 `779862016 / 779894784B`，余 `32768B`。未调整 FeatureBudget 或上限。数值由当前生产定义和项目检查日志复核，是准入权重，**不是 RAM 实测**。
- 无配置 ID、类型、默认值、含义、持久化、备份或宿主通信变更，本轮无需新增跨版本配置往返案例。

## 4. 当前工作树验证

以下命令均使用 JDK17，`PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH`。SDK 编译后再次执行 `sdk_validation.load_sdk`，1027 个生产文件与当前工作树一致。具体命令和回执见 [results.json](results.json)。

| 检查 | 结果 | 证据文件 |
| --- | --- | --- |
| `NICE_SDK_OUTPUT=/tmp/nice-sns-card-publish-sdk2-20261208 python3 -u scripts/check_payment_page_sdk.py` | exit 0；1027 个生产输入 SDK/API102/Compose 编译，无输入漂移 | `sdk2.log`、`sdk2.exit` |
| `python3 scripts/check_sns_card.py --sdk-classes /tmp/nice-sns-card-publish-sdk2-20261208 --work /tmp/nice-sns-card-publish-regression-20261208` | exit 0；朋友圈 1619、真实防撤回安装器组合 179 断言 | `sns-current.log`、`sns-current.exit` |
| `python3 scripts/check_home_capsule.py --sdk-classes /tmp/nice-sns-card-publish-sdk2-20261208 --work /tmp/nice-sns-card-publish-home-20261208` | exit 0；共享消费者首页 59600 断言 | `home-current.log`、`home-current.exit` |
| `python3 scripts/check_project.py` | exit 0；项目静态／JVM检查和当前预算复核 | `project-current.log`、`project-current.exit` |
| `git diff --check` | exit 0；提交前工作树差异格式检查 | Git 最终回执 |

证据文件统一位于 `/storage/emulated/0/1-Nice备份/sns-card-followup-publish-20261208/`，不将用户内容或凭证提交仓库。

新增回归覆盖：Paint 颜色／alpha 合同、默认及半透明／全透明／恢复绘制；暂态数据稳定后的单次恢复、重复提交合并、detach／重挂、旧回调迟到、仍暂态不轮询及功能关闭注销。原有失败回滚、清理债、128 行／2 列表边界、第三列表拒绝及关联功能独立启停仍通过。

### 无效旧证据与失败边界

提交前复核撤销了基于错误 Paint 替身的跨帧泄漏归因及旧 alpha 断言，以上校正后的结果取代旧 1602 项记录作为本轮有效证据。纠错前补丁与文档已保留在固定备份中的 `before-review.patch`／`before-review.tar`，未覆盖历史备份。早先新增恢复测试曾因检查错 overlay 层级失败，已修正测试指向行 overlay；未放宽生产行为。

第一次本轮 SDK 编译被终端 120 秒上限中断，`sdk.log` 仅有 KeyboardInterrupt，未产生有效编译回执，不计通过。使用新目录并给予足够命令时间后，第二次完整编译 exit 0；四组有效检查均保留独立返回码，不以 tail／管道状态替代脚本状态。

## 5. 实机待验收

1. 同屏支持条目的卡片一致性，上下滚动／回收复用、重进页面及首次进入。
2. 深浅主题显示完整度和切换；深色截图问题仍未定位，不预先登记成功。
3. 朋友圈卡片／首页卡片／朋友圈防撤回分别单开、同开及单独关闭恢复，原生点赞／评论／图片／全文／长按不受损。
4. 新版 Android/R8、ART Hook、真实显示／触摸及至少 60 分钟同条件帧耗时、CPU、GC 和内存趋势均待验收。本轮未运行 Gradle、未构建 APK、未操作微信、不跟踪 CI。

本轮可交付的是源码和本地证据，不是设备问题已全部修好；无本地必需检查阻塞，设备归因与验收保持上述边界。
