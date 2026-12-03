# 当前页刷新交错窗口续修

> 历史交付 `5504da7` 的本地验证记录。该APK随后实机验收失败，不能以h2回调或新model可读代表控件已更新；最新媒体配文门控见[可见配文续修](VISIBLE_CAPTION_CONTINUATION.md)。本文32槽峰值在当轮仅按源码推导，尚非实测，当前实测以最新记录为准。

## 范围

用户在 `dd97c09615267bc2e747df6620a45fd1503bf64d` 实机验收时反馈：停留朋友圈页下拉刷新仍不显示朋友圈防撤回自定义文本，必须离开发现页再进入朋友圈才显示。本续修不把该设备现象唯一归因于单一源码路径；目标是修复已由 3180 反编译链确认的“旧列表快照与后台正文更新交错”缺口，并保留评论即时链路。

## 已确认的原生窗口

普通非空刷新在 `xj4.w → MvvmList.w → zs3.g1 → MvvmList.c` 形成真实列表重载：`lk4.e.c` 先同步取得 T7 数据库模型快照，随后 `zs3.n0` 才把结果填入 staging。若 Nice 的后台正文 CAS 与 `lk4.g.Z7` 落在快照形成后、staging 安装前，Z7 读取到新正文，但 `zs3.l1` 的默认非插入 UPDATE 找不到 staging 行而丢弃；之后旧快照仍可能由真实 `MvvmList.C` 提交，数据库已有提示而当前页没有重新绑定。`MvvmList.C` 还会校验 loadId 与 list version，失败时不会调用 adapter 成功回调。

这解释了为什么评论链不能直接作为动态链的证明：评论生产路径先通过 `SnsInfo.setAttrBuf` 修改当前正在消费的对象；动态提示先写独立 ContentValues／数据库正文，再依赖列表重新取模和 UI 绑定。空首页不触发同一完整重载，NoChange 也不等价于删除，因此本修复不宣称覆盖 count=0、独立 list-version 竞争或未生成提示的现场。

## 修法

在真实 `com.tencent.mm.plugin.sns.ui.improve.component.h2.q(zs3.s1):void` 的成功观察中处理。该回调由 `MvvmList.C` 在通过 loadId／version 门控、写入 live `o`、递增 `n` 后才调用；C 的 stale／异常路径不会到达它。回调只接受：

- receiver 的 `z1.I` 对应真实 `MvvmList`；
- datasource 为 `lk4.e`；
- `s1.d` 含 `RefreshAll` 或 `FirstCreate`，不处理普通 `Update`；
- loadId 与当前列表的原生 `z`／`q` 一致，且账号仍相同。

通过后只取现有 64 项查看登记的标量 ID，交给 `SnsDeletedPosts.retained` 进行已有正文重读和有界 UPDATE 发布。该发布路径只在正文已有当前配置提示时发送，不新增 CAS、不持有宿主 model／adapter、不全页扫描、不延时轮询；由 `tf5.e` 与原生列表已有 Update 路径完成重新绑定。普通 Update 不再触发补发，避免 Z7→UPDATE→回调循环。

## 生产与资源变化

生产改动：

- `runtime/src/main/java/com/nice/mm/runtime/host/sns/SnsDetailChecks.java`：新增精确 h2.q 成功观察与严格数据源／刷新类型／代次门控；复用已有登记环和 retained worker。
- `core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java`：SNS `FeatureBudget` 的 `handles` 由 30→31、`afterTargets` 由 3→4；修改目标、owned、cache、task、全局缓存上限不变。

最坏全开（动态、评论、旧版强制配置及在途 worker）按当前 `ResourceScope` 计为 23 个 modify、4 个 after、2 个业务 owned、2 个 cache owner、1 个 TaskOwner，共 32 个 session slot，仍使用 `resourceLimit=32`，不扩全局容量；这是刚好到限而非增加运行余量。未引入新的常驻状态、任务、队列或缓存。现有项目检查报告的全局声明为 handles=1212、after=243、缓存 659587072/659619840 B，剩余 32768 B；这些是准入声明，不是进程 RAM 测量。

## 定向验证

命令：

```sh
PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH NICE_SNS_WORK=/tmp/nice-sns-current-reload-20261203 python3 scripts/check_sns_recall.py
PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_project.py
```

两条命令均退出 0。SNS 定向编译了当前生产核心／runtime／脚本 SDK/API102 输入，并重新编译 SNS fixtures；测试新增：

- `RefreshAll` 与 `FirstCreate`：刻意使用 `snsId != systemRowid`，复现旧 T7 快照、CAS 后 UPDATE 因空 staging 被丢弃、真实 C 提交后 h2.q 补发；经典 `Z0` 与 Improve `i1` 都收到新正文；恰一次 CAS、无 UPDATE 反馈循环、无详情请求。
- foreign datasource、普通 Update、过期 load/version、原生 C 异常、adapter 异常、关闭旧代等隔离边界。
- 动态开启物理目标计数 23、评论单开 4、两者共存 27；默认七套 SNS suite 全部通过。

本地替身仍不是完整微信 ImproveDataUIC／RecyclerView／ART／像素环境；它只把数据库快照、staging、列表提交和两个 lazy 正文绑定建成可控时序。它证明生产回调和门控合同，而不是设备已验收。

## 未闭合的现场边界

当前没有普通好友删除的原始 l3/q2 回包、模块 Hook 命中、现场 DB／MVVM／绘制轨迹，因此不能证明本次实机唯一命中上述窗口。count=0 不走同一 full reload，独立 list-version 竞争仍不由本次补发覆盖；若提示尚未写库，也需要原有详情状态触发写入。Android/R8、ART、真实当前页像素、普通好友服务器响应和至少 60 分钟长期性能仍待用户验收。
