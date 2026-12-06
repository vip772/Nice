# 配置兼容实现及本地交付记录

目标为 `/root/Nice` 的 `dev@f1cc2623b3c3e22e573d0099d09bf25bac7b0081 + 当前未提交工作树`；版本保持 **1.0.139（148）**。只读来源为 `pl/dev@678d1bf887926c077eceacdd17f0989f3bd402dc`。本地交付阶段要求不暂存、不提交、不推送，不自动拉取。用户随后在本地清单4/4后授权统一中文提交推送，最新授权、远端核对及实际Git证据见[提交记录](../publish-20261206/REVIEW.md)。本文中的未提交状态和JSON保留本地检查时点，不作为发布后的当前状态。不运行Gradle、不构建APK、不操作微信、不追踪CI的边界保持；设备结果不计通过。

固定清单：①现场确认、②屏蔽热更新移植、③兼容实现与本地验证已完成；④文档、固定备份及最终 Git 核验以 [closeout.json](closeout.json) 的实际回执为准。该回执只完成本轮本地交付，不表示全项目或实机验收完成。前一阶段的 format 2、1000 输入和兼容阻塞报告保留为历史；当前结果以下述新证据为准。

## 实现范围与版本边界

| 项目 | 历史目标 | 当前工作树 |
| --- | --- | --- |
| 应用版本 | 1.0.139（148），`f1cc2623b3c3e22e573d0099d09bf25bac7b0081` | 同一显示版本，基准提交加未提交修改；以 SDK 输入清单绑定实际源码 |
| 配置格式 | 写 format 2；读取 format 1/2，未知字段拒绝 | 写 format 3；读 1/2/3，只有 3 携带未知字段保留所需元数据 |
| 权威存储 | `nice-config-v2.bin`；支付首次事务后为 SQLite 配置 BLOB | 文件名、SQLite 表和数据库版本 2 保持；BLOB 内配置格式升级 |
| 备份 | 原 ZIP 外壳、`configuration.bin` 与 `media/<id>` | ZIP 外壳不变，内层配置使用 format 3 |
| 宿主通信 | 原 Bundle 接口，内层旧 Codec | Bundle 接口保留；内层 format 3，宿主只投影已知字段 |
| 最低已发布兼容基线 | 未建立 | **仍未建立**；未提交、未构建、未发布，不将候选代码登记为正式基线 |

Format 3 对每条字段记录 ID、备份策略、标量类型和值；保留 SHA-256、1 MiB 总量与 8192 项上限。未知项只能由生产解码器构造包内 `ForwardSetting`，不对业务暴露原始标量；`toString()` 脱敏。旧注册表读取后可以保存这些不透明字段，再由认识它们的版本恢复。原始未知标量、损坏、重复、非法 ID／类型／布尔／UTF-8／策略、已知字段非法值、尾随内容及容量超限仍拒绝。

`ConfigStore` 的普通编辑保留不透明项；reset、raw/ZIP 恢复在同一提交锁内合并当前未知项。严格 retired-legacy 解码防止把当前配置错误误当旧 sample 后清空。文件与 SQLite BLOB 的读取、首次 BLOB 提交、写入失败保留及格式 1 退役 sample 迁移均有本地行为验证；SQLite 和 AtomicFile 的平台实现仍是明确替身。

备份按字段策略仅输出 INCLUDE；未知敏感及临时项同样排除。`hostSnapshot` 和 `paymentSnapshot` 先取已知字段；后者排除所有 EXCLUDE_SENSITIVE。`HostRuntime`／`HostChildRuntime` 也投影已知字段，不执行未知功能。新旧注册表可在同一兼容协议下交互；**未补丁的旧 APK／旧存活进程不具备 format 3 读取能力**，不能据此承诺跨格式直接 IPC。

配置读取失败时，SettingsModel 保留已确认配置并独立读取可用诊断，显示固定脱敏错误；非配置操作原有失败语义保持。Provider 的转账记录存储失败只标记该部分不可用，不丢失整个宿主状态。没有新增轮询、高频日志或业务 Hook／任务／缓存额度。

## 未修改历史 APK 的显式转换

当前仅验证固定目标 `f1cc2623b3c3e22e573d0099d09bf25bac7b0081`。未修改历史解析器直接读取新格式仍会拒绝，见 [direct-read.json](direct-read.json)；这是支持边界，不登记为已修复的自动降级能力。

`scripts/config_compat.py` 是离线工具，需要本仓库 Git 历史及 JDK17，**不读取或修改实时应用存储**：

```sh
python3 scripts/config_compat.py prepare --input /private/new.zip --output /private/old.zip --recovery /private/nice-recovery --backup
# 用户使用历史版本导入 old.zip，修改已有设置后导出 old-edited.zip。
python3 scripts/config_compat.py restore --input /private/old-edited.zip --output /private/new-restored.zip --recovery /private/nice-recovery --backup
```

路径为示例，不是本轮已操作的设备配置。`prepare` 保留新版原件，将历史支持字段交给历史真实 Codec 写 format 2；`restore` 用历史真实 Codec 读取编辑结果，再以当前真实 Codec 将旧版编辑合并到保留原件。新版独有字段由 recovery 恢复，不交给旧版执行。输出排他创建，不覆盖输入或已有输出；recovery 必须在仓库外，CLI 使用 umask 077。原始存储二进制不加 `--backup`；备份二进制和 ZIP 必须加 `--backup`，模式不符拒绝。原始存储 recovery 可能含凭证，须留在受保护的 Linux 私有目录并保留到恢复验证结束。

本轮只新增 Boolean 开关，无新附件、数据库列或业务持久记录。固定历史目标与当前版本共有的附件格式不变，已验证真实历史／当前 ConfigStore 的导入、编辑、导出、再导入及四个关闭状态图标的字节保留。ZIP 仅接受原有配置条目和合法 media 名称，最多 210 件、单件 100 MiB、合计 1360 MiB；工具只搬运附件，不代替生产媒体校验。

**未来新增的附件类型、不同数据库结构、配置 ID／类型／含义变化和任意其他历史提交，不在本次自动兼容承诺内。** 必须先扩展迁移／附件适配并验证，才能登记为兼容版本；不能只套 format 3 后宣称已支持。未知附件不会因不透明字段保留就自动获得导入导出能力，原件保留也不能代替附件恢复验收。

## 本地验证

完整命令、返回码及日志位置见 [checks.json](checks.json)。SDK 编译结果见 [sdk-result.json](sdk-result.json)，1001 个生产源码输入与最终工作树一致，Java／Kotlin 均 0；80 个锁定依赖、合成 classpath 82 项含 SDK／API、重复类 0。没有 Gradle、APK 或 R8 构建。

| 检查 | 返回码及证据范围 |
| --- | --- |
| `check_project.py` | 0；新增 ConfigForwardChecks 88 条断言，保留旧非法值及容量拒绝；核心注册、预算与架构检查通过 |
| `check_payment_restore_runtime.py` | 0；Provider 配置／诊断隔离，ConfigStore 89 条兼容断言，文件／BLOB／迁移／失败保留，以及原支付、气泡、头像、底栏图标恢复专项 |
| 同一恢复脚本的历史存储往返 | 0；真实历史 core＋10 个历史配置／媒体生产类与当前实现分开编译；新功能开／关两组，旧版修改保存、Unicode、四图标内容及关闭配置保留，见 [store-archives.json](store-archives.json) |
| `check_config_compatibility.py` | 0；4 组旧→新与未发布补丁候选往返、6 组显式历史转换往返、13 组拒绝／原件保留及公开 CLI，见 [conversion.json](conversion.json) |
| `check_log_clear_model.py` | 0；配置读取失败时诊断成功／抛错／空／not-ok 及恢复；原日志操作失败语义保持 |
| `check_disable_hot_update.py` | 0；1012 条断言，真实安装器／管理器，20 次启停、11 处安装失败、可选／扫描异常、精确额度／拒绝、清理债、迟到回调、DPI 双向共存及子进程 observer |
| `check_dpi.py` | 0；558 sizing、1188 startup、1401 installer、246 child；保留 DPI 原有范围 |
| 宿主状态、支付联合、余额、插件解释器／服务、支付 Codec、金额 SQL | 全部 0；串行关联链已到 ALL COMPLETE，具体边界见对应日志 |
| 最终输入、Python 语法、diff 和 Git 检查 | 见 [final-static.json](final-static.json)、[git-state.json](git-state.json) 与 [closeout.json](closeout.json) |

补丁候选仅为“历史功能注册表＋当前 Schema／Codec／ForwardSetting”的未发布编译，用于验证合法未知字段不执行但可保存；不是历史已发布 APK。历史存储专项则使用**未修改的历史配置／媒体代码**，通过显式转换访问 format 2。

早期项目检查因“所有未知字段都应拒绝”的旧断言失败；更新为合法不透明字段保留，非法值、presence 与类型检查仍保留。恢复检查曾因缺少夹具依赖、头像旧未知字段断言和 Bundle API 不完整失败；已补齐真实协议类及平台替身后完整通过，未放松生产校验。前阶段支付编译 OOM／137 及本轮中间失败日志均保留到固定备份，不能写作首次即通过。SDK 复用核对成功编译回执及当前完整源码集合／内容；不是重复完成生产编译。

## 交付与待验收

本地交付时所有变更保留在未提交工作树。当时的HEAD、暂存区、变更和删除清单见 [git-state.json](git-state.json)，后续发布以[提交记录](../publish-20261206/REVIEW.md)及仓库外Git回执为准；备份位于 `/storage/emulated/0/1-Nice备份/disable-hot-update-20261206/compatibility-final/`，历史 `compatibility-before/`、`local-final/` 和旧 evidence 不覆盖。接续文件为 `/storage/emulated/0/1修复中/Nice-屏蔽热更新.md`。

Android/R8、ART 原生 Hook、真实微信主／私有进程、单 File 分支实际锚点命中、热更新拦截、真实 PNG／音视频媒体、Binder／SQLite／AtomicFile、保留数据覆盖安装和至少 60 分钟同条件 CPU／GC／内存／帧耗时仍未验收。没有可报告的内存改善或零掉帧结论；本地通过不能代替这些结果。正式最低兼容基线和设备验收继续待建立。