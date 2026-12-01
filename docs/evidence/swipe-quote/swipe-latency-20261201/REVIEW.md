# 左划引用抬起路径优化（2026-12-01）

本记录只覆盖用户第二项要求：保留原引用业务和手势规则，减少左划抬起至原生引用之间的重复反射与无关消息读取。其他并行需求由主代理整合。

## 已确认的调用链和缺口

[SwipeQuoteRuntime.kt](../../../../runtime/src/main/java/com/nice/mm/runtime/host/swipe/SwipeQuoteRuntime.kt) 的 `ACTION_UP → showNativeQuote → invokeQuoteInfoMethod` 先尝试旧式 `setLastQuoteMsgInfo`，然后才调用现行原生 `V1(String,long,p95.i)`。旧实现为寻找旧式 setter，无条件先枚举消息自身及全部祖先的引用字段，对字段值调用消息 ID 读取，并对各候选重新扫描 footer 方法。原生消息已经在绑定时提供，这些工作却发生在触摸抬起回调中。

[3180 原生清单](../host-3180-inventory.json) 及同摘要保留 DEX 确认：当前受支持的微信 8.0.78（3180）`ChatFooter` 声明了 `V1`，没有 `setLastQuoteMsgInfo` 和 `setLastQuoteMsgId`。因此正常支持路径此前会为根本不存在的 setter 展开消息元数据，且缺失结果没有缓存。原基础 footer 夹具虚构了这两个 setter，掩盖了这条分支；此次基础夹具按真实声明移除它们，旧式兼容场景改用独立 `LegacyQuoteFooter`。

源码和旧生产对照证明这里有可达的多余工作；没有设备帧采样，不能据此宣称它是用户全部“迟滞”现象的唯一原因，也没有毫秒或帧率改善数值。

## 最小生产改动

- 安装 worker 预解析已定位 footer 类的可选旧式 setter 元数据，并在既有每代、每类缓存中保存空结果。支持的 3180 在抬起时直接跳过缺失 setter，不再展开消息字段。
- 真有旧式 setter 时，先用绑定到的原始消息直接调用；直接类型不匹配或调用失败，才按原消息 ID 展开包装字段候选。
- 包装回退仍排除不匹配消息 ID；失败的原始对象不再进入候选列表而被重复调用。调用失败不会丢弃仍然有效的方法元数据。
- 原生 setter／`V1`、可见性、输入框与键盘仍沿原主线程路径。6dp 接管、52dp 左划触发、32dp 纵向逃逸、132dp 最大位移、96ms 复位均保持。

生产仅改上述运行时；验证改动在 [SwipeQuoteChecks.java](../../../../scripts/fixtures/swipe/SwipeQuoteChecks.java)、[swipe_quote_fixtures.py](../../../../scripts/swipe_quote_fixtures.py)，新增 [check_swipe_latency.py](../../../../scripts/check_swipe_latency.py) 支持只重新编译当前 swipe 源码以及同夹具旧源码对照。

## 验证命令和结果

本轮按主代理要求，当前 swipe 全部 Kotlin 源码覆盖编译在既有真实 SDK/API102 类目录 `/tmp/nice-menu-inline-homebar-sdk-20261201-02` 之上；相关生产依赖复用该目录。本轮未在其他功能并行落盘期间编译整个当前工作树。Android/微信原生方法体、触摸几何、动画和 Binder 仍是显式 JVM 夹具边界。

旧源码控制：

```sh
python3 scripts/check_swipe_latency.py \
  --sdk /tmp/nice-menu-inline-homebar-sdk-20261201-02 \
  --work /tmp/nice-swipe-latency-20261201-old-02 \
  --baseline-ref d8b8def94397cf693d521b52c7bcaff3864f949b
```

生产 Kotlin 和 Java 夹具编译均退出 0；运行退出 1，准确失败于 `3180 V1 quote must not inspect unrelated message metadata for an absent legacy setter`。旧原生引用已执行，然后断言发现无关字段 ID getter 被调用。见 [old-control-r2.log](old-control-r2.log) 及 [退出码](old-control-r2.exit)。这不是时间阈值测试。

当前版本：

```sh
python3 scripts/check_swipe_latency.py \
  --sdk /tmp/nice-menu-inline-homebar-sdk-20261201-02 \
  --work /tmp/nice-swipe-latency-20261201-current-01 \
  --full
```

当前生产 Kotlin、Java 夹具和四组运行全部退出 0，见 [current-full.log](current-full.log) 及 [退出码](current-full.exit)。

| 检查 | 本次结果及覆盖 |
| --- | --- |
| `ModificationBudgetChecks` | 0；精确共享分区、单 owner 超限隔离、安装／卸载失败保留与重试 |
| `ChatBindingChecks` | 0；精确 item/full、双向启闭、160 次重开、六种 swipe/details/mention 顺序及消息文本颜色消费者 |
| `MessageDetailsChecks` | 0；真实安装器共存、240 次消息重开、五点失败回滚、嵌套绑定和既有 worker/Binder 边界 |
| `SwipeQuoteChecks` | 0；八点安装失败、相关 owner 双向启闭及 20 次重开、原手势门槛／复位／去重；3180 缺 setter 时无关消息元数据读取为 0；旧式直接调用、20 次重复、同 ID 包装和直接调用失败回退；既有文字／图片／视频／语音／右划复读及清理 |

首次旧源码控制在准备保留 DEX 输入时退出 1，尚未编译或执行业务断言：缺少 `/tmp/wechat8078_dex/classes7.dex`。已从 `/tmp/nice-edit134-transfer-native/classes7.dex` 恢复同一输入，SHA256 为 `760ccf4e551627250b048a87fb808f1be0c1af4dda92c2180177a08bf5802879`，与现有原生清单完全一致。首次失败保留在 [old-control.log](old-control.log) 和 [退出码](old-control.exit)，修复输入后使用全新工作目录重跑，未放宽原始断言。

## 资源、共存和交付边界

- 沿用同一 `SwipeMemberMap`：每代最多 128 个类条目，值由单个方法改为该类匹配 setter 的元数据列表，包含空列表；支持的 3180 footer 列表为空。未持有消息对象或 View，关闭仍由原 `close()` 清空。
- 未新增 Hook、独占／共享订阅、任务、主线程回调槽、缓存账本、图片资源或轮询；未改资源声明或提高准入上限。现有所有权、恢复责任和其他消费者接口保持。这里记录的是静态资源影响，不是 RAM 实测。
- `git diff --check` 退出 0。最终工作区包含主代理／其他子任务的并行修改，未将这些文件改动归入本子任务，也未据历史干净状态声称当前工作区干净。
- 本子任务未改设置、配置、版本或共享功能目录；未暂存／提交／推送、运行 Gradle／构建 APK、操作手机／微信或追踪 CI。
- 主代理整合后仍需基于最终全量当前源码完成 SDK/API102/Compose 与总体项目检查。本定向覆盖不冒充该完整编译结果。
- 新版本真实触摸手感、原生引用内容及键盘、首次／重复左划时延、ART/R8 和长期性能仍待设备验收；不能把 JVM 通过写成设备卡顿已全部修好。
