> 后续用户明确确认 Nice 1.0.51 四项基本实机验收成功，当前4/4，见[确认范围](USER_ACCEPTANCE.md)。下文0/4为原交付时点；Android/R8、ART跟踪和量化长期性能未补填。

# Nice 1.0.51（60）N转发修复审查

基准为 `dev / e8a1dd7517f6ce84460d484c6ab61a18de98d2e1`，实施前工作区干净、diff检查通过；pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 只读。用户要求开始修复、代码规范清晰、完成后统一中文提交推送。上一版1.0.50的五项修复已由用户确认实机通过，此确认不转记为1.0.51验收。

## 四项修复

1. 语音：原生 `v61.o(String,int)` 构造 `e4(d4,boolean)`，该定时器依赖当前消息循环。保留工作线程上的原文件检查／转换、语音登记、文件复制和finish；仅通过既有ForwardHandler在主线程构造上传请求，后台最多等待3秒，再回worker调用PaymentNetwork。FutureTask在拒绝、超时或中断时取消；迟到构造回调不能入网、复制或引用临时文件。发送失败仍使用已有16项回滚owner，账号改变不得清除新账号记录。新增 `wb0.b.Dj(e9,String,boolean):String` 精确只读调用，经 `rn3.u0` 服务解析原消息新版存储路径；不存在可读文件时回退旧文件名路径。
2. 背景：移除ForwardActivity根容器主动绘制的0.4 alpha scrim；原透明主题、卡片、外部点击关闭保留。此项本地核对源码／主题与Compose编译，未做像素或窗口验收。
3. 打开稳定性：联系人读取成功直接在主线程交付，不再等待被Nice弹窗覆盖的宿主decor下一帧。显式DialogHandle.transition只替换本次loading连接，在同一Activity内更新页面版本；完成早于首次握手时通过REPLACE重同步，旧版本分页／选择不能应用新模型。旧handle关闭不能释放新页；已释放连接收到迟到首握手立即关闭旧Activity。release主动清空连接中的目录、回调和页面引用。实际用户偶发故障与本地竞态的完整因果仍需新版实机复核。
4. 紧凑界面和头像：搜索框最小44dp、条目padding 12/8dp与16dp圆角、36dp圆形头像、单行姓名／账号、筛选三等分。首批数据到达即显示，后续页追加到SnapshotStateList，避免每页复制完整已加载列表。头像URL按128身份参数查询，缺表／查询失败只影响图片；http地址升级为https，仅通过已有ContactAvatarDecoder访问HTTPS、不跟随重定向、1MiB响应／128px采样解码边界。加载器窗口持有回调和2MiB缓存，进程级2线程／32等待队列跨窗口生效，10秒空闲退出；离开条目取消、关闭窗口清空队列任务／回调／缓存，未实际退出的取消任务仍占worker。

256保留为单次勾选上限，由ForwardPickerProtocol统一定义并明确文案；不是目录总数。目录仍最多20,000条、原有2Mi字符预算加独立512Ki字符头像URL预算，头像超预算保留文字与占位图。单页最多64条且含16KiB余量不超过128KiB，长URL自动减少条数并使用实际offset继续请求。发送MAX_ITEMS=256、MAX_TARGETS=4096、MAX_DELIVERIES=65,536保持原预算；本轮未增加大规模自动群发或拆批行为。

## 安装、依赖和兼容

ID、四默认关闭开关、备份、3180主进程及Application ClassLoader条件不变，继续经FeatureContext、ForwardHandler、ForwardDisk及PaymentNetwork。没有新增／替换／移除Hook、扩大所有者白名单或业务资源额度。`Dj`为新增直接调用合同，不是Hook。21个物理目标（18修改＋3after）不变；三条SharedForwardTargets仍仅允许原来的message_forward、script_plugins、swipe_quote精确组合。

直接审查语音调用者SelectedMessageSnapshot／SelectedMessageModuleSender、ForwardMedia及favorite转发，原生官方群发payload和share路径保持；ForwardUi的聊天、收藏、SNS、标签、加载／发送进度消费者均随生产安装器回归。公共图片解码器ContactAvatarDecoder未修改，设置联系人目录的cache、worker、配置不变。新头像队列单独命名、缓存归页；宿主只追加按需读取img_flag，不写联系人、消息或标签字段。旧pl保持干净。九功能关联范围沿用真实聊天绑定、菜单、转发完成及worker／Hook管理依赖，包括脚本插件与快捷引用；未把任意可信脚本副作用计为已验证。

## 本地验证与平台边界

最终命令、返回码、日志和输入SHA256见 [final/results.json](final/results.json)。最终检查包含生产SDK/API102＋JVM安装器／发送／生命周期、Compose所有页面、项目静态／配置／资源、Provider、SQLite联系人／头像SQL、头像队列生命周期及3180 DEX合同。首轮头像map缺少显式类型导致定向编译失败，补充Map<String,String>后复核通过；development目录保留第一轮退出状态和后续日志，不能与最终快照混用。

新增回归执行生产ForwardVoices、ForwardUi、ForwardContacts和ForwardAvatarLoader，平台Handler／Binder／Bitmap、宿主数据库／语音timer／网络体和图片解码器为明确替身。覆盖握手前后完成、长URL字节分页、256／257边界、20次旧窗口交错回调、主线程构造／后台网络、1/60000/60001ms及460000字节CDN边界、finish／入网／派发拒绝与中断回滚、原消息路径和旧路径回退、取消／20次重开／不合作解码／迟到UI回调清理。相关生产安装器九功能107目标、双向启停、80次整图重开与故障回滚结果见forward.log。

源码四项已实现；只有最终检查全通过、提交前输入不变、统一中文提交、实际origin/dev同哈希和工作区干净同时满足时，源码交付计4/4。新版实机0/4；Android/R8、ART、真实微信语音发送、联系人／头像URL、Binder／透明窗口布局及至少60分钟同条件内存／帧耗时待验收。未运行Gradle、未构建APK、未操作用户手机；推送后不追踪CI。
