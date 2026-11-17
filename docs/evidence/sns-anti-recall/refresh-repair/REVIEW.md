# Nice 1.0.72（81）刷新提示与同页文案修复

基准：dev `74f40bef64589c5934d9392321eb7cab5fd83dfe`，开始工作区干净、远端同哈希。用户实机反馈：小号发朋友圈再删除，装Nice的号刷新，缓存动态没有提示；同时要求两段提示文案直接在当前设置页修改。该反馈登记为1.0.71动态提示专项失败，旧本地检查不转记本轮实机成功。pl保持只读。

## 根因与实现

旧版动态标注只由 `f3.R` 同步动作11成功触发，没有覆盖普通好友时间线刷新缺失的核验路径。原生 `w5.h` 的普通刷新对不在返回列表中的缓存调用 `removeSourceFlag`，但该来源清位同样可能由权限／分页范围变化产生，不能直接加“已删除”；而 `w5.h` 对空返回列表直接退出，连清位入口也不会触发。

本版增加两个候选入口：①成功执行 `w5.h` 的同步作用域内捕获 `SnsInfo.removeSourceFlag` 对应ID；②成功的 `l3` 首页刷新后，将返回ID与近期实际读到的64条缓存普通动态ID比较，覆盖空列表。候选只送原生单条详情核验，不靠缺项或sourceType给删除判定。

原生 `q2(long,false,false)` 请求 `/cgi-bin/micromsg-bin/mmsnsobjectdetail`，参数不增加浏览计数；在主线程构造／经 `gp0.j1.e().h(scene,0)` 提交，主线程取消。仅模块所有的请求身份被响应处理，其余原生调用完全透传。

结果规则：成功且响应动态ID匹配、明确DeleteFlag=1时使用现有自定义删除文案；成功空详情／零ID，或服务器带明确CanNotSeeReason的不可访问回包，仅显示 `[已不可见，缓存保留]`，不把权限限制冒称删除；再次可访问时撤掉中性前缀。失败网络、未知错误、外来ID、非本模块请求、切号／关闭后的迟到回调均不写提示。DeleteFlag字段及请求响应结构可由DEX核验，但真实服务器对好友删除是否下发该字段没有本轮抓包，仍待实机。不能宣称本地虚拟墓碑回包证明所有好友删除一定显示自定义文案。

正文写回继续仅更新content列并比较旧字节，后台完成，不覆盖并发刷新后的正文或评论／点赞／来源等字段。保留原同步动作11与评论动作9／操作4／墓碑路径。

页面移除两个文字子页和跳转卡片，在当前动态／评论分组内显示各自输入框，沿用SettingsModel的400ms合并自动保存和离页flush，64字符上限、运行时空白默认。旧文字子页路由仍显示完整设置页；配置键与七项备份不变。

## 原生目标、独立性与资源

仅微信8.0.78／3180、主进程、Application实际加载器。官方APK仍为SHA256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`；17DEX完整声明见[native-contracts.txt](native-contracts.txt)。精确新增Hook：

| 目标 | 阶段与行为 |
| --- | --- |
| static w5.h(String,int,LinkedList,String):void | 修改链包围同步刷新作用域，成功退出才提交缺失ID，异常原样传播 |
| SnsInfo.removeSourceFlag(int):void | 修改链仅在上述作用域取ID，原清位一次 |
| SnsInfo.getTimeLine():TimeLineObject | 成功只读观察，普通非广告且已有正文才记录ID；不保存宿主对象 |
| l3.onGYNetEnd(int,int,int,String,y0,byte[]):void | 成功只读观察，errType/code均0、e=true首页，I():ni6.f返回列表为候选范围；不改响应 |
| q2.onGYNetEnd(int,int,int,String,y0,byte[]):void | 修改链读取模块拥有请求的响应标量，原生一次，finally释放超时与请求身份，再按本代账户应用结果 |

字段 `q2.d:o → o.b:n → n.a:protobuf → gh6.d:SnsObject`，`gh6.e:int` 为原生日志名CanNotSeeReason；`SnsObject.Id:long/DeleteFlag:int`。核对了完整方法、实例／静态、字段类型。未扩公共Hook共享合同或覆盖现有所有者。

间接依赖：既有SNS数据库与查询共享保持；N转发调用getTimeLine，因此新增观察必须不改其返回对象和参数；资料页／付款等共用原生队列，取消仅限本所有者场景对象，不全局取消／清队列。原生网络回调保持宿主一次、错误身份与其他观察语义，模块失败不重复执行宿主。

功能声明：独占修改9、通用句柄28、转交2、任务2、缓存128条／32KiB、after2，其余0；session资源上限32。最大全开含旧版：直接9、共享查询10＋更新3、after2、转交2＝26通用句柄；两个缓存、任务owner另按框架各自计费。新增物理目标五个（3modify＋2after），均经FeatureContext管理。

详情最多2个在途、32个待办、32个ID／60秒、同ID60秒冷却，每个15秒deadline；recent/viewed两缓存各按256字节条目权重计费，viewed最多64条。无常驻轮询、私有线程或额外磁盘索引；主线程不等网络、不做SQL。关闭先失效，清主线程派发与deadline，按原生线程取消在途场景；DeferredCleanup在取消真正完成前保留所有权，失败明确重试。切号依靠账户及SNS存储身份双重守卫，迟到回调不写旧代。

## 验证与交付

最终六组命令、退出码和耗时见[validation.json](validation.json)，冻结生产／验证输入见[input-sha256.json](input-sha256.json)，汇总见[verification-complete.json](verification-complete.json)。暂存格式检查后仅删除新增核验类末尾一行空行，其他1058项输入未变；该最终源码重新定向Java编译与生产刷新行为回归通过，见[交付复核](delivery-recheck.json)，提交树按[最终交付输入](delivery-input-sha256.json)核对。SDK/API102和完整Compose编译使用真实生产源码。行为回归保留真实FeatureRegistry／FeatureContext／RuntimeServices／SNS安装器／核验器，Android、原生方法和protobuf transport为明确JVM替身，不能当ART／网络实机。

新版回归覆盖：不发动作11、仅缓存读取→成功空首页刷新→原生详情→后台正文比较更新；自定义文字、普通可访问不误标、权限空回包中性提示及恢复、网络失败、错误ID、非本模块场景、同ID去重、两请求并发上限、超时、取消失败保留与重试、切号及旧代回包、20轮带在途请求完整启停。保留原评论及动态同步路径、三模式20启停、共享三后端两顺序、额度／安装失败／卸载失败重试。

旧 `74f40be` 实际SNS安装器用同一最终夹具运行新刷新断言，预期失败 `No owned detail request for 420`；见[old-baseline.log](old-baseline.log)，不是编译失败或缺夹具。新专项通过后才计修复源码验证。资料页既有回归原自动包含全部新增功能、但switch只有七个安装器，已改为显式对应七项名单；没有放宽其行为断言，完整80轮／失败矩阵通过。中间编译与夹具失败见工作日志，不改写旧1.0.71交付历史。

①根因／宿主核查②实现③最终本地验证按汇总完成3/4；④以本轮统一中文提交、origin/dev同哈希、工作区干净及提交树输入核对完成源码4/4。未本地Gradle/APK、不操作手机、不追踪CI。新版两项实机0/2；Android/R8、ART、服务器实际删除回包、微信像素提示、时延和至少60分钟性能／内存仍待验收。
