# 1.0.42 资料页故障修复审查

用户对1.0.41的实机反馈为“只有微信ID生效，添加时间、实名尾字、进群时间和邀请人未生效”。这是本轮验收基线。目标为微信8.0.78（3180）`com.tencent.mm`主进程；Nice从`dev`、`c73077857709b96e1ebcdc264014d9a9b5a2854b`及上一轮未提交修复继续，所有历史修改、测试与证据均保留。只读pl参考仍为`678d1bf887926c077eceacdd17f0989f3bd402dc`，恢复现场与最终核对均无pl工作区修改。

修复清单为①定位与原生链路核对、②生产修复与行为回归、③最终证据及统一中文提交推送。①②完成；③以[交付核对](DELIVERY.md)列出的检查、输入哈希、远端同哈希与干净工作区闭环后计源码3/3。新版四项手机复测0/4，不将源码或JVM通过换算为实机成功。

## 原生依据与可复现缺口

原版头部扩展依赖读取`View.mListenerInfo.mOnLongClickListener`且其对象必须等于header。当私有元数据不可用或监听器被包装时，旧代码找不到模板并跳过全部Provider。新增JVM边界使用微信holder和无可用私有监听器：修复前实际失败于“Native holder renders real-name unknown before any data response”，原始失败见[before-regression.log](before-regression.log)。这证明旧实现存在该条件下的共享挂载缺口；没有用户手机日志，不能断言该条件就是用户现场的唯一根因。

已从保留的3180原始DEX核对`NormalProfileHeaderPreference.B(View):void`创建`qy3.ab(this, view)`并放入`View.tag`：头部`K`为已绑定联系人、`M`为群ID，holder的`J/G/I`分别为header、root、触摸监听器，`m/o/l/h`为资料文字行。原生B调用继承链`y3 → contact.s → im.f2`上的`b1():String`读取用户名。`r/p/a2l.xml`证明这些行归属纵向LinearLayout。字段／DEX／布局哈希与继承引用见[native-contract.json](native-contract.json)，原始布局工具输出见[native-layout.txt](native-layout.txt)。后者保留工具对原APK中缺失SVG引用的警告，它是只读布局转储，不是Nice构建日志，也不是用户设备运行记录。

## 最终生产改动

- `ProfileHeader.NativeBinding`在控制worker安装阶段解析并验证上述字段类型；绑定时核对holder类型、owner和root，用原生文字行和触摸监听器挂载，原私有监听器路径保留为回退。模板祖先检查最多16层；既有扫描仍有512节点／16层上限。
- 新增`ProfileIdentity`，优先取微信已绑定联系人／群ID，Intent仅作为有效值回退，跳过空白、裁剪空格、拒绝过长ID，群ID限定普通群或企业群后缀。微信ID、添加时间、实名、进群与邀请人Provider，以及异步刷新统一使用该身份。修复旧代码在空白／过期Intent下查询对象与刷新对象可能不一致的缺口。
- `ProfileDatabase.getContactCreateTime`按表结构最多保留`createTime/talkerAddTime`两列；优先值缺失、零值或不在有效时间范围时继续尝试第二列。只按当前联系人参数查询、每次最多两次日期查询，结果继续受有界缓存控制。
- 默认颜色配置值现在继承微信模板的ColorStateList，主题切换后重新同步；非默认自定义单色／渐变继续按配置渲染。设置页说明同步更新；没有修改设置类型、默认持久值或备份格式。
- 版本递增至Nice1.0.42（51）。生产变动仅涉及资料页功能、宿主边界、颜色说明及版本；原有支付／撤回／插件等业务源码不改动。

## Hook协作、资源与失败处理

已有头部目标仍为宿主Application/Tinker加载器中的`NormalProfileHeaderPreference.B(android.view.View):void`，`context.modify`先`proceed()`一次，只在宿主成功后挂载，原返回／异常传播保持。没有新增或移除物理Hook，没有扩大白名单或FeatureBudget；单项与全开目标数量仍为3／1／2／7／1、全开10，原生补查动态1。NativeBinding校验失败会使当前资料安装失败，由FeatureContext隔离回滚；不会覆盖其他功能资源。

公共配置、数据库租约和原生网络队列的依赖沿用[首次审查](../REVIEW.md)；修改限于资料页私有适配器及Provider，原77目标＋资料10的组合图不变。最终专项使用真实管理器和生产安装器，验证两种启停／关闭顺序、80次重开、10个资料安装失败位置、六项既有功能反向安装失败，保留其native handle及状态。该JVM组合未加载任意用户脚本，不能据此承诺任意可信插件兼容。

反射字段查找在安装worker一次完成；UI绑定仅取已解析字段、有限遍历及缓存，不增加主线程数据库／文件／网络等待。数据库回退仍在受管串行工作通道执行；缓存、任务队列、请求数、弱引用页面及清理责任沿用原预算。关闭取消刷新并移除自有行、清空身份／native字段引用；卸载／清理失败仍保留所有权重试。没有新增常驻线程、轮询或业务日志。真实耗时与长期内存仍缺实机数据。

## 本轮最终本地验证

[checks.json](checks.json)记录三个唯一命令全部返回0，日志哈希已复核：

| 命令 | 结果与覆盖 |
| --- | --- |
| `python3 scripts/check_profile_extension.py` | 原始宿主契约哈希、全部生产SDK/API102定向联编；原生holder且无私有监听器、空白／过期Intent、实名未知行、三项异步回填、默认主题色变化／自定义渐变、添加时间值回退、重复绑定缓存，以及既有生命周期／资源／关联组合回归 |
| `python3 scripts/check_project.py` | core行为、配置／备份迁移、功能资源守卫、资料五开关与十设置及既有项目检查 |
| `python3 scripts/check_payment_page_sdk.py` | 真实SettingsModel、全部设置页／导航的SDK与Compose编译；有既有onCreate参数名warning，退出0 |

683个非Markdown且非证据输入在检查前后SHA256完全一致，见[inputs-before.json](inputs-before.json)及[inputs-after.json](inputs-after.json)。交付前另核对全部输入、最终日志及文档链接，见[precommit.json](precommit.json)。首次交付的八组检查保留在上级目录，它们属于1.0.41历史，不计作本轮新跑的八组。

## 待验收

本轮未运行Gradle、未构建APK、未执行Android/R8或操作用户手机，提交后不轮询CI。仍需用户安装新版后集中复测添加时间、实名尾字、群成员进群时间与邀请人，并复查微信ID及关闭后的原生页面；真实数据缺失时添加／进群时间仍不伪造，实名无返回时应显示未知。ART/API102、Tinker实际加载类、原生布局、beforetransfer／群协议及数据库事务、其他功能真实业务和至少60分钟同条件内存／CPU／GC／帧耗时继续待验收。缺少用户故障日志，不能将本地复现条件描述为现场唯一根因。
