# 第③项：独立语音面板本地验证（2026-12-20）

基准 `main@cfb853b9c3fb2897869470007e0b62e3782381c9`，接续已有语音面板工作树，保留历史文件。对应 Nice 1.0.139（148）。[功能、完整签名、所有者与资源计算](../../VOICE_PANEL.md) · [配置回执](config.json)

## 范围和结果

- SDK/API 102/Compose 生产编译：1,128 个输入，Kotlin 与 Java 均返回 0，无重复类；提交前 `load_sdk` 复核输入集合和每项内容。复用该结果的 JVM 检查不是多次独立的生产编译。
- 3180 与 3220 分别执行生产面板安装器、工作流、文件库及发送适配器；Android、菜单、账号、系统调度、原生编解码与网络使用替身，文件使用测试临时目录。覆盖同菜单重复创建、非语音、原监听回退、收藏时来源变化清理并重试、六行数据可达、切组和重命名、旧修订与重复点击、精确收件人、关预览后面板独立发送、超限和空文件、解码中途取消、换聊、账号改变和提交前来源销毁回滚。界面五行上限为布局源码约束，不是实机滚动结论。
- 20 轮面板/预览双向启停，四个安装点失败、缓存多占 1 B 拒绝、关闭失败保留计费/阻止重开/重试释放、后装监听保留。文件库含 64 组和 512 行到限与超限，不覆盖重名，拒绝过期行和目录替换。九个底栏挂载所有者及菜单创建八方/点击七方采用生产共享管理器和替身回调，分别验证剩余订阅、宿主一次与释放；不是同时运行全部业务或 ART 证明。
- 首轮菜单网格仍按七方/六方统计，加入面板后更新了期望与资源断言。接续时修正 AMR 样本换行。共存脚本的支付测试图缺 `storage.y3`、`PackageInfo.versionName`，复用同套测试中已有的两项声明；配置恢复脚本补入真实 `HostBuildProfiles` 和版本证据依赖。均未为消除失败而跳过测试或修改生产准入。

## 配置与版本

唯一新增项 `voice_panel.enabled`，布尔、默认关闭、INCLUDE。旧版不执行未知功能；旧配置升级时补关闭，已支持的 format 3 旧读写保留未知值。媒体是用户目录文件，不是备份附件，不新增数据库或附件迁移。

1. 前版 `cfb853b9` 与工作树均为 1.0.139（148），格式 3。用 `TargetCodecTool` 对两版独立编译的生产 Codec 进行本地与备份、开与关四组直连往返，返回 0。`store3` 中 `NICE_VOICE_PANEL_COMPAT_REPORT` 选择该提交，运行两版真实 ConfigStore 和归档读写：旧存储/备份升级、新存储保留数据降级后编辑再升级、新备份经旧版导入编辑再导出后恢复，开关两态共八例。
2. 历史 `f1cc2623`（1.0.139／148，format 2）使用项目既有的**离线转换**和恢复文件，另测开关两态，不能据此声明旧版能直接读取新格式。旧版已有字段和四个测试图标附件保留；附件不是面板音频。检查还覆盖损坏输入、归档校验、提交失败回滚、诊断读取和恢复。AtomicFile、SQLite、图片与 IPC 为替身。没有已发布 APK 的最低兼容基线或覆盖安装验收。

## 命令与返回码

`$SDK` 是独立的生产编译输出路径，`$OUT` 是测试输出目录；两者不在仓库中。下表为最终采用的运行记录，非仓库全部脚本清单。

| 日志 | 命令或核对项 | rc |
| --- | --- | ---: |
| `sdk2.log` | `NICE_SDK_OUTPUT=$SDK python3 scripts/check_payment_page_sdk.py` | 0 |
| `identity.log` | `scripts/sdk_validation.py: load_sdk($SDK)` | 0 |
| `projectFinal.log` | `python3 scripts/check_project.py` | 0 |
| `admit.log` | `python3 scripts/check_host_admission.py --rows` | 0 |
| `matrix.log` | `对照 check_host_admission.py --rows 与矩阵 §4.1 的 ID 顺序、必需集合及两档案结果` | 0 |
| `quote.log` | `python3 scripts/check_quote_xiaowei_admission.py --work $OUT/quote` | 0 |
| `voice4.log` | `python3 scripts/check_voice_8080.py --sdk $SDK` | 0 |
| `extended.log` | `python3 scripts/check_voice_extension.py --sdk $SDK/runtime --work $OUT/extended` | 0 |
| `choice.log` | `python3 scripts/check_choice_ui.py` | 0 |
| `joint.log` | `env NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py --sdk-classes $SDK` | 0 |
| `balance3.log` | `python3 scripts/check_balance_coexistence.py --sdk-classes $SDK` | 0 |
| `status.log` | `python3 scripts/check_host_runtime_status.py` | 0 |
| `script.log` | `python3 scripts/check_plugin_script.py` | 0 |
| `services.log` | `python3 scripts/check_plugin_services.py` | 0 |
| `connection.log` | `python3 scripts/check_config_connection.py` | 0 |
| `store3.log` | `env NICE_CONFIG_COMPAT_FEATURE=voice_panel.enabled NICE_CONFIG_STORE_COMPAT_REPORT=$OUT/legacy.json NICE_VOICE_PANEL_COMPAT_REPORT=$OUT/panel.json python3 scripts/check_payment_restore_runtime.py` | 0 |

关键日志摘录（合并重复行、移除临时路径）：

```text
PASS complete production SDK/API102/Compose check
PASS retained SDK input identity: 1128 current production files; reused compilation, not a fresh build
PLAN features=68, exclusiveModifying=547, handles=1388, owned=521, tasks=152, cacheEntries=23098, cacheBytes=941761672/941794440, after=254, leases=71, sessionObjects=1693; declarations, not measured RAM
PASS message-menu-grid sharing: 6184 assertions; eight create/seven click owners, 80 combined cycles per profile, both orders, admission and retry; consumer/native doubles
V8078_3180: 70 capabilities; 67 ALLOW / 1 BLOCK
V8080_3220: 70 capabilities; 68 ALLOW / 0 BLOCK
UNKNOWN: 0 capabilities; 0 ALLOW / 68 BLOCK
PASS all 68 definitions/requirements and both admissions in declared order, 33 directory users; voice panel link
PASS voice panel menu, original listener, failed publish/retry, folders/rename, panel-only send, stale and duplicate actions, recipient, rollback, 20 generations, nine footer owners, file sizes, decoder cancellation, library bounds, cleanup retry, capacity and four install failures; JVM boundaries
PASS voice 3180 published manifest; JVM doubles, no host or native codec execution
PASS voice 3220 published manifest; JVM doubles, no host or native codec execution
PASS 2 actual historical/current ConfigStore import/edit/export/re-upgrade roundtrips; new feature on/off, old edits + Unicode preserved, 4 disabled icons byte-identical; explicit platform/SQLite/PNG doubles, not device acceptance
PASS direct previous/current retained storage and backup: 8 cases, 4 attachments each; no conversion required
```

仅限源码与本地验证。未执行 Gradle、APK、Android/R8 构建，未操作微信；CI、真实宿主交互与收发、覆盖安装、至少 60 分钟同条件内存与流畅度均待验收。
