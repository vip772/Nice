# Nice 1.0.60（69）首页扩展交付核对

固定源码清单①参考与完整生效链核查、②独立移植与资源管理、③最终允许检查已完成3/4。第④项以包含本文的统一中文提交、实际远端origin/dev等于本地HEAD和tracking、干净工作区、`git show --check`及提交输入核对作为完成证据；满足后源码交付4/4。新版实机0/1，Android/R8和长期性能待验收。

- 基准：Nice/dev `53d7ce5da28a1c163a07bbf64dbac27a8b3ae2db`；参考pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`只读且工作区干净。[参考来源](source-provenance.json)保留22份输入哈希；天气配置仅记录匹配布尔结果。
- 版本：`versionName=1.0.60`、`versionCode=69`。入口为功能→美化功能→首页扩展，默认关闭，真实会话ListView顶部Header及纵向排序；保留日历、联系人、照片视频、天气、音乐并重绘三种日历效果，使用Nice设置主题，不迁入自定义布局。
- 配置与资源：47项持久设置完整备份，五个媒体槽支持真实ZIP导出恢复；串行配置writer、独立有界I/O与搜索、8MiB通用图片缓存、带读取租约的16文件／512MiB宿主附件缓存及失败清理重试已接入。暂停／隐藏／失焦停止经典音乐进度循环，定位注销失败保留原代资源重试。完整Hook、关联消费者、单功能／专用额度及平台边界见[审查](REVIEW.md)。
- 私人天气：已授权配置保存到私有仓库Secret `NICE_WEATHER_CONFIGURATION`，本地Git忽略且权限0600；可信dev/main工作流恢复私密Java资源并在结束清理。凭据值不进入源码、Git、说明或日志。合成配置通过隔离JAR加载回归；实际Android打包／读取和服务连通仍待验收，PR没有Secret时走公开备用。

## 最终允许检查

2026-11-15最终六组命令均退出0，新临时输出执行完整SDK／JVM／Compose检查，没有复用诊断SDK。返回码、时间和日志索引见[results.json](final/results.json)。

| 命令 | 返回码 | 证据与范围 |
| --- | ---: | --- |
| `python3 -u scripts/check_home_extension.py` | 0 | [home.log](final/home.log)：生产core/runtime/script SDK/API102联编，真实文件缓存及生产安装器／资源行为；Android／微信／原生Hook为明确替身 |
| `python3 -u scripts/check_project.py` | 0 | [project.log](final/project.log)：架构／XML／身份、全部core检查、schema及备份迁移、目录、生命周期与配置边界 |
| `python3 -u scripts/check_host_runtime_status.py` | 0 | [status.log](final/status.log)：生产HostRuntime／registry及诊断状态，平台、API与安装器依赖为替身 |
| `python3 -u scripts/check_quick_terminate.py` | 0 | [related.log](final/related.log)：关联既有菜单、游戏及11消费者118目标／80轮重开、失败回滚与预算检查 |
| `python3 -u scripts/check_payment_page_sdk.py` | 0 | [compose.log](final/compose.log)：真实SettingsModel及全部设置UI／路由SDK／Compose编译器 |
| `python3 -u scripts/check_payment_backup_archive.py` | 0 | [archive.log](final/archive.log)：首页启用／联系人／效果／五槽媒体真实ZIP往返，旧字段迁移及非法条目拒绝 |

[inputs.json](final/inputs.json)记录961个非Markdown、非evidence输入；[input-stability.json](final/input-stability.json)显示六组检查运行前后一致，`changed=[]`。暂存审核随后发现三份生产源码的行尾空格／末尾空行，已仅修整空白，并保留[前后哈希和差异说明](delivery/whitespace-normalization.json)；两份历史诊断日志只清除空白行的行尾空格，错误与失败结果保持。原final快照不改写，实际交付输入另存[delivery/inputs.json](delivery/inputs.json)，修整后重新执行完整首页SDK/API102联编与行为回归，见[结果](delivery/result.json)和[日志](delivery/home.log)。这份清单不包含私密输入，也不包含随后补齐的Markdown和证据记录；交付前另核对清单、全部新增文档链接及凭据未被暂存。编译仍有弃用和无必要空值操作等警告，日志保留，不宣称零警告。

首页专项覆盖20轮启停、三共享观察、配置实时更新、顶部Header／observer幂等挂载、convertView隔离且宿主一次、三处安装失败回滚、Header／生命周期／定位失败清理保留与重试、失败持久批次保留、暂停／不可见／失焦不重复采样。真实临时文件系统覆盖80次媒体更换、在用租约、最终回收、摘要／取消／路径／单文件／选中总量／总容量／reader拒绝和关闭后实际退出。

首页与11个关联消费者的正式组合为120物理目标，四种启停顺序、80轮整图重开、两侧安装故障隔离、原句柄身份及零残留通过。动态会话adapter getView在单独Header专项安装检查，这个组合没有真实Header挂载，不能把120当作实机固定总数。资料页与四媒体等未列入此图，未声称全项目实机兼容。天气数据规范化、七日／公开备用、歌词时间／源变化、收藏循环随机与附件引用收集另有本地回归。

## 探索记录与提交核对

最后扩展组合测试的两次诊断问题分别为受检异常回调类型和故障断言在恢复事件之后；修正测试后完整正式命令通过。原日志保留在[attempts](attempts)，仅说明诊断过程，不替代final证据；失败时的清理断言是测试提前退出后的连带结果，不据此虚报生产修复。

提交前`delivery-input-check.json`核对最终961输入、版本、六组返回码、引用链接、参考源码／DEX哈希、私密资源忽略及暂存内容不含凭据。本文不预填自身提交哈希；实际Git结果以包含本文的提交、远端dev和本地同哈希、工作区为空及提交后逐项输入哈希复核为准。

## 待验收边界

本轮未运行Gradle、未构建APK、未操作用户手机，推送后不追踪CI。新版实机0/1；Android/R8、真实ART Hook／Header布局裁剪和触摸、adapter时序、账号数据库变化、媒体解码／权限／播放器／悬浮歌词、天气和音乐服务均待验收。

量化性能缺少同条件实机数据：应比较关闭、首页单开、关联多开、反复启停，覆盖首页滚动／前后台及至少60分钟帧耗时、长帧、CPU、分配／GC、内存与线程队列趋势。源码和本地专项通过不计作实机通过，不承诺零掉帧或长期内存收益。