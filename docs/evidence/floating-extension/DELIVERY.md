# Nice 1.0.116 悬浮扩展整合交付

## 授权、基准与范围

用户最新要求为“拉取仓库远端，目前远端比本地工作区多了几个版本，拉取后提交推送”。该要求覆盖原本仅本地保存的悬浮扩展及其验证证据；原 [REVIEW.md](REVIEW.md) 中“不暂存、不提交、不推送”和 1.0.110／fc95f8e 均保留为历史快照。

- 原本地基准：`fc95f8e2cad1676928bd2b51a0c9e1c487bf1521`。
- 同步基准：`origin/dev`、`1aa254482e6de7e92c55ecd25e7daa0940d7d46c`，Nice 1.0.115（124），先保留远端新增的 7 个提交并快进。
- 整合版本：Nice **1.0.116（125）**；版本名和 versionCode 均在远端基础递增。
- 原 113 项本地改动均已备份后恢复，无缺失路径；原 stash `b0239ad420f9ada49e5110195aeb03e9d4f96996` 保留，独立文件备份仍在仓库外。
- 三处冲突分别为 README、版本配置及功能注册。手工保留远端首显说明及莫奈最新 62 会话槽、31 修改／60 通用句柄／26 成功观察预算，再接入两个独立浮窗功能。

远端 23 项改动中，除上述整合及新增说明涉及的 5 个文件外，18 个文件与 `1aa2544` 逐字节一致；包括 `MonetServices.java`、`MonetTrace.java` 和所有远端莫奈首显测试文件。保留 1.0.113～1.0.115 的晚显面板登记、最多 48 个祖先身份与 4096 遍历额度路径，不放宽生产校验。机器核对见 [integration-preservation.json](verification-sync-final-20261125/integration-preservation.json)。

## 整合审查追加修复

只读审查发现并修复了同一列表间距清理链上的两个遗漏。以下是生产实现的定向 JVM 失败对照，不代表已复现某个微信实际页面故障：

1. `FloatingListPadding.set/release` 的 setter 写后抛错原来不更新 `written`，重试会把自己的部分写入误作宿主新基线。统一写入路径在失败时回读，实际值等于目标时仍归属该写入，保留 request 并继续抛出原异常；写前失败保留旧记录。新回归覆盖 16 项 set/release、写前／写后、单 owner／共享 owner、显式重试／直接关闭和原生后写边界。
2. `ChatInputMessageUnderlay.restore` 原来在实际清理前删除 State，导致 padding 失败后无状态可重试。改为 padding 与 clip 恢复成功后才删除；`restoreAll` 逐列表隔离并聚合异常。实际 underlay 与 padding 协调器的 16 项回归覆盖单项／批量、写前／写后、剩余 owner 和原生后写；只注入既有布局 State，不声称覆盖原生布局定位或像素。

| 对照 | 原实现 | 修复后 | 证据 |
| --- | ---: | ---: | --- |
| 列表间距部分写入 | 1 | 0 | [失败](attempts/padding-after-write-before.log)、[通过](attempts/padding-after-write-after.log) |
| 实际沉浸 underlay 重试 | 1 | 0 | [失败](attempts/underlay-padding-retry-before.log)、[通过](attempts/underlay-padding-retry-after.log) |

对应 `.result.json` 保留命令、耗时与两个生产文件的 SHA256。修复后又经只读定向复核，未发现该限定范围的残留阻断；最终允许检查另外重新执行。

首个整合验证批次在 SDK 阶段主动停止，未计为通过；[中断记录](verification-sync-20261125/interrupted.json) 和原始日志保留。整合前的 [6／6 本地验证](verification-release-20261125/summary.json) 仅说明旧基准，不替代本次新输入结果。

## 最终整合验证

2026-11-25 最终六组验证 **6／6 全部退出 0**，**1,239 项输入前后 SHA256 一致**；[汇总](verification-sync-final-20261125/summary.json) 为 `all_passed=true`、`inputs_unchanged=true`。验证脚本、日志、命令、退出码、输入前后 SHA256 和 SDK 依赖指纹均保留在 [verification-sync-final-20261125](verification-sync-final-20261125/)。

| 检查 | 退出码 | 覆盖与日志 |
| --- | ---: | --- |
| SDK/API102＋沉浸联动 | 0 | [完整生产编译与五套联动](verification-sync-final-20261125/sdk-immersive.log)，含新增实际 underlay 重试 |
| 浮窗运行时 | 0 | [共享 Hook、账本、系统栏与间距](verification-sync-final-20261125/floating-runtime.log)，含新增 16 项部分写入回归 |
| 实际安装器 | 0 | [80 次组合启停、68 个安装失败位置、44 个恢复场景](verification-sync-final-20261125/floating-install.log) |
| Compose | 0 | [全部设置 UI 与真实路由编译](verification-sync-final-20261125/compose.log) |
| 原始 DEX 合同 | 0 | [15 个 DEX 的 24 个精确方法](verification-sync-final-20261125/native.log)，[声明及指纹](verification-sync-final-20261125/native-contracts.json) |
| 完整项目 | 0 | [36 套 core、源码边界、宿主、群员头衔与完整莫奈等回归](verification-sync-final-20261125/project-final.log) |

最终批次结束后再次获取远端引用，`HEAD` 与 `origin/dev` 均仍为 `1aa2544`，无新增远端提交需要二次整合；实际提交推送仍经过普通快进保护。

## Git 交付核对与边界

按用户授权将本地功能、定向修复、验证及说明统一中文提交至 `dev`，随后普通推送 `origin/dev`，不强制覆盖远端历史。提交前检查无冲突、无新增凭证或二进制产物，并核对最终生产／验证输入与冻结验证一致；提交后再核对提交树输入、实际远端引用与本地 HEAD 同哈希及干净工作区。最终提交哈希和推送核对结果在交付回复报告，以真实 Git 结果为准。

不运行 Gradle、不构建本地 APK、不操作手机、不追踪或轮询 CI。Android／R8、ART Hook、真实首帧像素／触摸、键盘与面板交互、横竖屏／大字体及至少 60 分钟同条件性能仍待验收；源码与 JVM/SDK 通过不转记为这些项目通过。未拦截的宿主等值后写仍受比较恢复边界限制，不承诺凭回读识别全部后写。
