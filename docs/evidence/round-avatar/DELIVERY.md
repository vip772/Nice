> 历史本地移植快照（9430470、提交授权前）。用户最新已授权远端适配后全部提交推送；当前为 Nice 1.0.130（139），已整合7b1a9a5，最新验证与Git交付条件见 [整合交付](remote-integration-20261127/DELIVERY.md)。下方旧HEAD/空索引/不提交推送均保留为历史，不代表当前状态。

# 圆形头像本地交付记录

## 状态

- 清单：**4/4（源码与本地交付）**；同步/来源核查、Nice 接入、允许的本地验证及最终工作树/交付核对完成。实机验收不计入此清单，仍待验收。
- 当前 HEAD：`9430470f9de4a3c8a4ae6a79c9ad7ff95263e08d`，分支 `dev`，远端基线未改变。
- 工作区：保留本功能全部修改和新增文件；暂存区为空；`git diff --check` 通过；不暂存、不提交、不推送。
- 实机/Android/R8/Gradle/APK/CI：均未执行，不能宣称实机完成。

## 完成范围

1. 从 pl/dev 读取并核对圆角头像来源三份源码、3180 DEX/JADX/Smali静态证据；保留半径、mask、BitmapShader/drawRoundRect、通知 Bitmap/Icon 逻辑。
2. Nice 新增独立“圆形头像”设置、配置/备份、头像扩展入口、路由、Nice Material3 页面和真实 RuntimeFeatures 安装器。
3. 使用 FeatureContext、共享头像适配器、形状租约、代际图片账本和明确容量边界接入；与自定义头像共存，不跨功能读取设置。
4. 保留失败回滚、容量拒绝、旧代债务、关闭释放/重试、迟到回调及通知 alias 保护。
5. 新增 `docs/ROUND_AVATAR.md`、本审查、预算快照和全部本地验证证据；保留修复前失败日志。

## 验证命令与返回码

| 命令/证据 | 返回码 | 结论 |
|---|---:|---|
| `python3 scripts/check_round_avatar.py --work /tmp/nice-round-avatar-final` | 0 | 当前生产 core/runtime/script SDK/API102 + 圆形/自定义真实安装器 JVM 回归 |
| `python3 scripts/check_round_avatar.py --work /tmp/nice-round-avatar-final --reuse-sdk` | 0 | 交付前真实安装器/配置转换回归，复用 hash 匹配 SDK |
| `python3 scripts/check_project.py` | 0 | 项目和功能 guardrail |
| `python3 docs/evidence/round-avatar/check_ui_sdk.py --tag final` | 0 | 当前 app/runtime SDK/Compose/Javac、AAR metadata、重复类检查 |
| `python3 scripts/check_game_emoji.py` | 0 | 共享消费者及修复后的 `SnsFakeSharedChecks` |
| `python3 scripts/check_pinned_groups.py` | 0 | 分组关联安装器/共享资源 |
| `python3 scripts/check_home_extension.py` | 0 | 首页关联消费者/共享资源 |
| `python3 scripts/check_sns_recall.py` | 0 | SNS关联生产检查；SNS fixture主线程派发修复后通过 |
| 来源/DEX provenance 脚本 | PASS | pl来源hash、APK SHA、classes 6/11/12 与保留文件一致 |
| `git diff --check` | 0 | 差异格式正常 |
| 最终输入核对 | PASS | UI SDK前快照1386项，changedInputs为空 |

修复前失败证据：`shared-consumers.rc=1` 为漏载 `im.t6`；`sns-final.rc=1` 为夹具 `Looper.onMain` 未设置主线程标志。两项修复均只改测试输入/边界，不改对应生产业务逻辑；修复后分别见 `shared-consumers-final.rc=0`、`sns-final-second.rc=0`。

## 预算变化

真实编译的 `budget-current.json`：

- 功能 37 → 38；
- modifyingTargets 430 → 437（+7）；
- handles 1075 → 1086（+11）；
- ownedHandles 430 → 433（+3）；
- capabilityLeases 47 → 48（+1）；
- cache entries 21795 → 21796（+1）；
- cache bytes 437878784 → 472481792（+34603008）；
- 全局缓存准入上限 418 → 451 MiB（+33 MiB）；
- 不增加 observations、taskSlots、afterTargets、scopedTargets；共享头像适配器容量5。

这组数字是准入权重/声明，不是进程 RAM。32 MiB输出、256个存活发布对象和1 MiB弱状态账本在超限、失败清理和跨代路径中都有本地边界回归；真实 GC、ART和长期内存仍待实机。

## 待验收边界

- Android/R8、真实微信 ART Hook、真实头像/通知像素和系统通知投递；
- Nice二/三级页面真实触摸、滑块保存、日夜/横竖屏/大字体；
- 圆形头像/自定义头像单开、同开、两种关闭顺序、至少20次实机启停和配置/账号变化；
- 同设备至少60分钟 CPU、GC、帧耗时、线程和长期内存趋势。

本地检查通过不等于上述项目通过。用户后续应使用构建产物和微信实机验收；本轮不操作设备。

## 交付约束

本轮按用户要求保留工作区，未暂存、未提交、未推送。来源仓库 `/root/pl` 未修改。