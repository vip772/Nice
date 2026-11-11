# 第2项执行现场（进行中，不计完成）
唯一依据 RESUME_THREE_ITEMS.md；当前1/3，第二项尚未核准，禁止提前进入第三项或提交推送。

已核对 /root/Nice、dev、HEAD引用fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1，原Git对象仍不可读，使用既有独立git-dir保留历史差异。已读取AGENTS和统一清单。

本轮新增：ConfigCodec写v2长度前缀UTF-8并兼容读取v1，拒绝非法UTF-8；移除Schema统一4096字符限制，由SettingKey控制。红包规则262144字符、名单65536字符、普通字段4096字符，数值按现有业务常量约束。来源自定义延迟mode=2及全部回复mode=0..9保留。
新增PaymentBackupArchive与PaymentMediaStore，ConfigStore导出改为配置/附件ZIP并兼容旧配置恢复。附件最多64个、单个100MiB、总256MiB；恢复暂存后发布并在配置替换前验证引用。媒体Provider、宿主临时文件归属及UI接线尚未实现；失败后已发布孤立附件回滚、现有文件内容校验和全局存储并发也尚需修复，不能算完整原子恢复。

已实际通过：
- python3 scripts/check_payment_config_codec.py：大Unicode、旧格式、presence、备份排除、校验损坏、标量范围；日志/tmp/nice-step2-codec.log。
- python3 scripts/check_payment_backup_archive.py：真实ZIP配置附件往返与未知entry/路径穿越拒绝；日志/tmp/nice-step2-archive.log。
- python3 scripts/check_project.py：项目静态与core行为；日志/tmp/nice-step2-project.log。
- python3 scripts/check_payment_joint_sdk.py：133真实Java+7Kotlin联合SDK/API102，日志/tmp/nice-step2-media-joint-final.log。此前超时KeyboardInterrupt、一次后台cwd错误及一次编辑脚本SyntaxError不作为通过证据；最终重跑通过。

下一执行顺序：修复附件原子恢复和校验；Provider受限读取与宿主受管临时文件；全量Schema结构校验和旧库支持；Material3全部编辑页与层级；正式安装器、统计更新避免无谓重装、Session总预算；组合回归和最终证据。尚未注册入口，未Gradle/APK，未提交推送，CI/实机留第三项。

## 续作
恢复现在要求附件清单与配置引用一致，导出核对内容摘要。新增仅限 Nice/微信调用且只允许打开已引用附件的只读 Provider；铃声能解析托管附件标识。新增用户设置原子写入与统计清零存储接口、SettingsModel 调用入口。上述 runtime/core SDK 和归档回归日志见 step2/resume-*.log；未执行 Android Provider 行为或 Compose 编译。回复媒体的宿主临时文件、完整编辑界面及正式安装器仍待接线。

## 安装器续作
已新增受版本、进程与配置限制的安装器组装代码；入口尚未注册。统计字段不再参与红包重装判断，归档写入按实际流量限制总量，铃声 URI 构造移回适配层。联合 SDK 与项目日志见 step2/assembly-*.log。页面、回复媒体和正式注册及集成验证仍未完成。

设置保存与恢复入口加入规则集合结构及数量检查；最新联合 SDK 编译通过。FeatureContextChecks 已覆盖统计变化不重装、用户设置变化触发重装。未完成正式注册、Compose 编辑页和回复附件接线。

## 页面与写入续作
新增AutoRedPacketPage初稿及内部四分区路由、返回父级、统计清零确认；尚未注册可用目录，字段标题、枚举选择和规则/媒体可视编辑仍未完成。SettingsModel保存接入现有合并写队列，ConfigStore在锁内从最新状态重算presence，避免旧UI整表覆盖宿主的新群presence。规则集合检查补齐通用updateAll与host transaction入口。最新runtime/core 134 Java+7 Kotlin联合SDK通过；项目静态通过，均见step2/page-*.log。Compose依赖缓存缺material3主体，页面尚未类型编译，不能算页面通过。尝试的临时媒体输入实现因在途资源清理与异步宿主消费尚未闭环已移除，没有接入生产。第二项仍未完成，1/3；未正式注册，无提交推送/Gradle/APK。

## 实际续接更新：规则校验与正式接线（仍未核准）
现已注册 FeatureDefinitions/RuntimeFeatures，默认关闭、微信主进程3180，Session声明96；分类入口已接红包转账，搜索与开启计数从统一目录生成。此前“未注册”描述仅为历史断点。
ConfigStore现校验规则枚举、延迟、免打扰秒数、重复模板/目标、嵌套回复与64步骤边界；生产方法提取回归通过。模板、绑定、独立覆盖规则及模板内普通/群聊多步骤编辑已落盘，最新嵌套编辑Compose编译正在 /tmp/nice-step2-final-page.log，必须读取结果。
媒体导入、步骤引用和发送路径已接线；PaymentMediaFiles提供64文件/256MiB持久输入，异步宿主输入保留到宿主数据清理，关闭不删除成功发布文件；无额外线程/轮询。文件发布测试覆盖摘要、复用、损坏回滚、关闭拒绝、容量。该磁盘生命周期方案仍需最终审查，不能将文件永久保留冒充临时资源已清理。
已通过完整135 Java/7 Kotlin SDK、项目检查、集合校验、归档往返、SQL模型、配置客户端、根生命周期与回复回归；日志见step2/resume-*.log。规则子集编译脚本遗漏配置依赖，已改调用完整真实依赖图，重跑通过。
剩余：正式Session及全路径总预算核准；配置—正式安装器—真实业务组合回归；备份恢复失败/并发/媒体完整性核查；页面全部路由编译和编辑交互/中文字段核查；更新最终证据。未知amount_state继续拒绝保留；不得提前核准第二项。未Gradle/APK、未提交推送，进度1/3。

最新：模板内普通/群聊步骤与绑定独立覆盖编辑已通过页面编译。已扩大脚本编译全部UI/路由，补实际Material icons依赖及依据Gradle标量生成的BuildConfig；最新结果见step2/all-ui-final.log，须核对PASS。Session构造路径计数草案见step2/SESSION_BUDGET_REVIEW.md；未核准媒体输入回收和正式Session组合回归，进度仍1/3。

## 本次续接：媒体完整性与Session边界
已修复PaymentMediaFiles复用文件只检查长度的缺口：工作线程复用前流式SHA-256校验、100MiB读取上限及代际有效性检查；不新增缓存、线程或轮询。媒体回归加入同长度篡改拒绝，未额外访问Provider。
八组续接检查返回0，命令/日志见step2/continuation-results.json；完整135 Java+7 Kotlin SDK/API102编译通过。归档回归新增实际启用配置往返并核对正式FeatureDefinition启用键；实际FeatureController/Session按67资源逐个注入失败验证全部回滚，随后重开及重复关闭通过，见step2/archive-session-boundaries.log。这里使用合成关闭句柄，不等于生产安装器或RuntimeServices全路径回归。git diff --check通过。
仍须完成ConfigStore实际恢复失败和并发恢复回归、正式安装器与RuntimeServices组合及账户恢复证据、持久宿主媒体目录的最终生命周期核准。第二项未验收，1/3；未Gradle/APK、未提交推送。

## 最终核准
第2项本地完成门槛已核对，核准2/3，可推进第3项。以STEP2_ACCEPTED.md为当前结论，以上未完成描述仅保留为历史。新增恢复失败/并发、正式安装入口及归档组合、真实RuntimeServices回归与全部UI编译证据已归档；媒体采用明确有界持久输入语义并已在页面说明。未Gradle/APK、未提交推送、未进入第3项，实机待验收。
