# Nice 1.0.71（80）朋友圈防撤回审查与交付

基准：Nice/dev `bc35c9fdf12c27606a31d25a76bafb4ca079a3d7`，工作区干净；pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 全程只读。用户授权移植、修复误标、Nice主题适配，完成后统一中文提交推送，再由用户实机验证。

源码清单：①参考行为／真实宿主／误标根因核查，②独立运行时、Nice二三级页面和完整备份，③允许的本地验证，④统一提交、远程同哈希、干净工作区及输入清单核对。前三项按最终验证记录完成3/4；第④项以真实Git输出闭环后计源码4/4，不在提交前虚构哈希。Android/R8、ART与新版实机和长期性能待验收。

## 根因与修复依据

原版动态 `sourceType=0` 不等于远端删除。官方3180 `w5.h` 的列表范围刷新会清除缺失记录来源位，经 `removeSourceFlag → f2.Y4 → im.ua.convertTo` 写出0。原版所有0都添加删除前缀，造成普通可见范围变化被误标。Nice保留查询放宽和缓存来源保护，另以 `f3.R` 明确的同步删除动作11成功为标记依据；保留原生SnsComment通知表处理，仅从Improve延迟删除列表移除本次已确认ID，后台只给本机缓存正文加标记。

原版评论用新旧列表差分直接标记，并在h/m/j/n等多个混淆字段中猜身份。Nice使用3180的准确 `uf6.d/h/g/i/m/s` 字段；新快照缺失、数量下降、分页和ID确认变化只恢复缓存，不构成删除证据。`f3.L` 动作9、`r2.onGYNetEnd` 成功操作4及节点 `s=1` 才标记。删除作用域按动态ID＋评论ID，在finally恢复嵌套前值，不残留在线程；不根据动态DeleteFlag推断普通帖子删除。旧项目伪评论保留的负数ID不参与恢复及标记。

官方APK来源：腾讯 `weixin8078android3180_0x28004e32_arm64.apk`，SHA256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`，与既有Nice证据一致；classes6 SHA256 `e9a547606fdc471cb73dc2e33697e6be20488a677af99e8a3dfe7a3f1bb988bf`。本轮重新下载并定向读取，没有操作手机。精确声明见[native-inventory.json](native-inventory.json)、方法体见[native-bodies.txt](native-bodies.txt)，字段/调用链结论见[NATIVE_REVIEW.md](NATIVE_REVIEW.md)。未提交APK／DEX。

## 目标与协作

所有目标仅微信3180、com.tencent.mm主进程、宿主Application实际ClassLoader。安装时完整签名／返回类型／静态属性与字段类型逐一校验；缺失或不匹配使本功能失败回滚，不装候选模糊Hook。

| 目标 | 阶段和语义 | 归属与直接关联 |
| --- | --- | --- |
| f3.L(bf6,af6,long,long,String,q3):boolean | 同步修改链，动作9时设置删除作用域，原调用一次 | 独占sns；原生setAttrBuf嵌套消费者 |
| r2.onGYNetEnd(int,int,int,String,y0,byte[]):void | errType/code均0且操作4，设置评论删除作用域，原调用一次 | 独占sns；保留网络成功／失败回执 |
| SnsInfo.setAttrBuf(byte[]):void | 先解析独立新旧对象、恢复评论、必要标记；成功准备后替换入参 | 独占sns；不改原byte[]／宿主节点 |
| f3.R(bf6,af6,long,long,String,q3):boolean | 原生成功后确认动作11，仅清本ID延迟移除，提交有界后台标记 | 独占sns；保留原生通知表 |
| im.ua.convertTo():ContentValues | 原调用一次，SnsInfo实例＋内容类型校验后只复制并移除0来源字段 | 独占sns；不改宿主原对象 |
| hi4.b.c():boolean | 动态＋强制旧版开关时返回false | 独占sns；pl相同开关依赖 |
| 三SQLiteDatabase.updateWithOnConflict(String,ContentValues,String,String[],int):int | SnsInfo表限定、来源保护 | SharedDatabaseWrites，聊天防撤回→sns→红包→分组成功只读观察 |
| 十条rawQuery／rawQueryWithFactory完整签名 | SNS仅原生SnsInfo SELECT改写；pinned仍受原首页同步作用域限制 | 专用database_query_sharing，pinned外层→sns内层；其他入口／所有者拒绝 |

WCDB旧后端4查询、compat后端2查询，参数为Object[]；Android后端4查询，参数为String[]；各自取消信号与factory类型必须匹配，不按“任意对象”准入。查询共享只允许pinned_groups／sns_anti_recall，使用既有受验证的SharedChatBindings注册、异常恢复和失败卸载隔离；新增物理目标分区12，十条合同之外原有分组独占路径保持。写共享仅新增sns的update，未放行insert/delete。

单开动态15物理目标（R、convertTo、10查询、3更新；启用旧版再加1），评论3，全部开启含旧版19；此处按完整官方三后端合同计数，候选缺失后端不算安装。功能直接修改额度6，通用句柄24，转交1，任务2，缓存0，能力租约0，observe/after/scoped均0。完整三后端／旧版／评论同开实际直接6、共享订阅13、owner1＝20句柄；数据库共享的物理分区另计，不挤占其他业务分区。额外任务只有明确删除时的后台合并，无常驻定时或空闲唤醒。

间接依赖：聊天防撤回/红包/分组为相同数据库写目标消费者，分组为相同查询目标消费者；N转发读取SNS内容，保留协议未知字段及时间线原字段，仅修改已确认动态的ContentDesc。动态写回仅 `p2.q` 的content单列＋原字节比较，失败比较保留微信刚刷新的正文，不将旧评论、点赞、sourceType等整行回写。SNS存储弱身份更换触发旧代失效，任务进入／写前／应用前均检查。评论只使用当前SnsInfo内存attrBuf，不新增同步SQL回查。

资源上限：每份协议256KiB、4096顶层字段、512评论、每个作者512字符；后台待办最多64ID、一次只提交一个合并worker，共用2线程且功能任务额度2（交接窗口允许旧worker实际退出前另一个已提交）。无全局缓存或页面引用。关闭清待办和弱存储，框架取消任务但运行中的真实退出前仍计费，迟到Hook按context失效放行。原生卸载失败的配额和物理目标保持隔离，重试后释放。

## 配置、页面与验证

七设置全部统一INCLUDE备份，默认关闭的两个激活开关OR；页面、搜索、已开启目录及返回路径统一名称／分类。旧版主页仅动态开关启用时生效，自定义文字三级页面按Nice主题、空白默认、64字符上限。原项目配置库名、品牌、Miuix/Xposed82/DexInstallScheduler均不迁入。

最终命令、退出码和耗时见[validation.json](validation.json)，生产／测试冻结输入见[input-sha256.json](input-sha256.json)，汇总见[verification-complete.json](verification-complete.json)。仅按汇总全部exit0且输入一致记最终通过。SDK/Compose使用真实生产源码；JVM运行使用明确的Android、宿主原生方法和SnsObject序列化替身，保留真实安装器、框架、API102管理器与业务codec。原生protobuf映射另由官方DEX核查，JVM替身不是ART验证。

专项包含：普通评论快照缺项／数量下降／ID变化不误标；真实删除、墓碑、嵌套／异常作用域；输入数组／节点／ContentValues隔离；两计数、默认关闭、三模式各20启停、第四Hook安装失败回滚、关闭后旧回调；动态action11成功与非删除／失败、后台标注、正文比较更新并发胜出、旧存储身份／关闭隔离。共享覆盖三后端、两开启／关闭顺序各20轮、原生一次、短路、宿主异常身份、模块参数恢复、额度拒绝、安装失败、卸载失败计费保留和重试；十查询各两顺序20轮。另运行现有分组实际安装器及数据库720轮／触摸关联、SQL78条、支付/插件共享直接消费者回归。

## 新版待验收

没有运行Gradle/APK、没有跟踪CI或操作手机。需用户验证正常动态／评论不再误标、真正删除后仍保留并正确标记、仅动态／仅评论／同时开、旧版主页、自定义文案、重启／前后台、备份恢复及相关功能同开。原版pl的成功不转记Nice本版。Android/R8、ART真实Hook／数据库／UI表现与至少60分钟同条件帧耗时、CPU、GC及内存趋势待验收，不能从本地通过承诺零回退。

未缓存内容不能重建；只得到不完整快照且没有删除强信号时保留但不猜标记；本人主动删除整条动态的物理删除链未额外拦截，保持原参考范围。正文CAS遇并发刷新时本次不覆盖，标记可暂缺但不会因普通刷新制造假删除。
