# 当前可见媒体配文续修（1.0.137／146）

## 实机输入与范围

用户已确认 APK 来自 `5504da7513a05a7452820f065bdf82cb0c964752`，安装后完整重启微信。图片或视频且有配文的动态在当前页刷新后无提示，滑出屏幕再滑回提示出现，返回“发现”再进入也出现。此前 `dd97c09` 和 `5504da7` 均按动态实机失败登记；本地通过不改写该结论。评论实现继续保留用户已验收版本。

本轮五个子代理分别核查原生通知、媒体行正文门控、经典行绑定、可控回归和资源边界。以下修法针对实际读取的3180可达缺口；当前没有现场进程轨迹证明失败那一刻数据库、live model和控件各自的状态，不将源码复现表述为设备唯一根因。

## 原生证据

| 阶段 | 实际方法体 | 结论 |
| --- | --- | --- |
| 原生内容diff | [lk4.b.g0](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/lk4/b.smali#L172-L278>) | `compareContent` 包括正文；后续还比较身份和 `c2`，不能说diff忽略正文 |
| 通知payload | [zs3.i0.c](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/zs3/i0.smali#L105-L110>)、[z1.q](</storage/emulated/0/Download/wechat8078_decoded/smali_classes10/zs3/z1.smali#L270-L274>) | 普通change payload为null，转交 `notifyItemRangeChanged` |
| 媒体行测量 | [m2.h](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/fk4/m2.smali#L792-L841>) | 先求 `p(item)`，再替换当前 `p0` |
| 同行变化判定 | [m2.p](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/fk4/m2.smali#L4977-L5096>) | 只比较 `Y0` 与创建时间；同一动态只变正文时仍返回false |
| 配文加载 | [m2.h门控](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/fk4/m2.smali#L4584-L4592>)、[s尾部](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/fk4/m2.smali#L8849-L8863>)、[t读取](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/fk4/m2.smali#L9184-L9215>) | p返回false时跳过s→t；t才读取新model的W0并设置ImproveContentView |
| 经典行 | [OldVersionItemView.h](</storage/emulated/0/Download/wechat8078_decoded/smali_classes6/com/tencent/mm/plugin/sns/ui/improve/compatibility/OldVersionItemView.smali#L1030-L1131>) | 身份比较不阻止无条件k→Z0→et绑定，不把m2门控套到经典行 |

即使UPDATE成功换入新model并发出通知，停留在屏幕中的m2行也可能保留旧配文；回收后重新绑定会重新执行内容加载。给 `c2` 写force flag只能促使列表生成差异，不能改变m2.p的条件，因此不采用该方案。

另有两个已读但没有现场命中证据的窗口：adapter处于detached时 `z1.q` 可跳过通知；MvvmList.C可因独立list-version竞争丢弃异步结果。本轮不为其增添attach重放、定时重试或全页刷新。这两个窗口也不能由本轮夹具的通过宣告排除。

## 最小实现

[SnsDetailChecks](../../../../runtime/src/main/java/com/nice/mm/runtime/host/sns/SnsDetailChecks.java) 将原 `jk4.p.i1` 成功观察替换为精确 `fk4.m2.p(lk4.b):boolean` 修改入口。在真实绑定检查时登记标量ID；原生方法恰执行一次，原异常原样传播。仅原返回false、同一非零snsId、受支持普通类型、非广告且两份有界content字节不相等时补为true，继续由微信原有h→s→t加载配文和布局。相同正文及仅attrBuf变化沿用原结果；不改创建时间、稳定行身份、lazy对象或控件文本。

原 `SnsInfo.getTimeLine` 观察继续覆盖经典消费，h2重载后补发继续覆盖已复现的旧快照窗口。原生s是loadBasicInfo，会连同头像等基础信息一起重绑；补丁不手动调用配文setter，后续同一model／相同正文不会再次因本补充条件触发加载。动态详情证据、content-only CAS、账号数据库守卫、评论生产变换及共享适配器保持原实现。高频入口只读已解析的字段和预定位成员，正文比较限256KiB；不读取SQL、不新增任务、不保留View/model。

## 预算与验证

SNS声明由 `FeatureBudget(10,31,2,0,2,128,32768,0,4,0)` 调整为 `FeatureBudget(11,31,2,0,2,128,32768,0,3,0)`：一个after转为modify。物理Hook、31通用句柄、resourceLimit32、两任务槽、64登记／32请求窗口、64发布队列、128缓存项／32768B均不增加。全局修改声明+1，after声明-1；缓存准入上限保持，不代表RAM实测。

本轮结果：

| 检查 | 返回码与结果 | 证明范围 |
| --- | --- | --- |
| 新鲜SDK/API102生产编译 | 编译通过；整条首轮命令退出1 | 全部core/runtime/script Java及runtime Kotlin重新编译，随后旧fixture helper仍调用i1导致 `No owned detail request for 900`；不计为生产caption失败或整套通过 |
| 同输入SDK复用、重新编译fixtures、默认七套SNS | 退出0 | 新photo/type1与video/type15可见配文、精确p安装失败回滚／恢复、14种正文门控边界、原生异常一次执行、旧代关闭、原有评论／共享／CAS／重载全部通过 |
| 精确5504da7旧生产＋同一新fixture | 图片退出1，视频退出1；对照包装命令退出0 | 分别在 `same visible media holder kept the old caption after successful reload/UPDATE` 失败；其前的DB／新model、null通知到h及回收再绑控制均通过 |
| 当前项目检查 | 退出0 | `check_project.py` 的现行规则、真实注册和核心／关联入口；不代表APK或设备检查 |

命令使用 `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH`。新鲜编译与最终复用均运行 `python3 scripts/check_sns_recall.py`，工作目录参数 `NICE_SNS_WORK=/tmp/nice-sns-caption-20261203`；最终一轮另加 `NICE_SNS_SKIP_SDK=1`，脚本严格验证生产／依赖stamp一致。项目命令为 `python3 scripts/check_project.py`。

旧生产对照仅将三份改动的生产类（FeatureDefinitions、SnsAntiRecallFeature、SnsDetailChecks）从精确 `5504da7513a05a7452820f065bdf82cb0c964752` 新编译到 `/tmp/nice-caption-5504-baseline-s6ey5dqi/classes`，其余SDK依赖复用；旧类目录在classpath最前，fixture与当前最终用例相同，分别运行 `SnsImproveChecks caption-photo` 与 `caption-video`。这不是旧APK或全旧SDK构建。

回归把数据库正文、列表model和可见caption拆成独立状态，以同身份换model后的实际caption sink断言判定，避免只用新model可读或posted次数当作显示成功。list仍用简化的同步C／diff；普通null-payload通知后的p/h/s/t与独立View x/y是明确替身，不模拟未核实partial payload、RecyclerView线程调度或Android像素。

之前的Z0登记草案已全部撤回。草案本地通过、以Z0-only helper对dd97c09造出的未登记失败，以及不匹配fixture造成的编译失败，均不能作为这次媒体门控的旧生产红对照。本次只有上述两个5504da7配文断言失败具有对应证明力。

最终七套检查含真实Registry／SnsAntiRecallFeature／RuntimeServices创建worker后的session峰值32/32，27物理Hook不变。第33个对象经测试直接 `ResourceScope.own` 探针拒绝并立即关闭；安装分支按Session.own的拒绝语义抛出错误，真实FeatureController完成回滚；正常关闭与回滚均核对slots、Hook、句柄、owned、cache与after计费清零。不能用 `FeatureContext.own` 的owned分区先行拒绝冒充session容量测试；没有为测试增加生产Hook。可单独运行 `SnsWriteChecks capacity`。

完整最终SNS命令输出见[SNS日志](caption-sns.log)，旧生产两项失败见[对照日志](caption-baseline.log)，命令／编译口径和返回码见[验证记录](caption-validation.json)。项目实际报告50功能、modifying448、handles1212、owned481、observations32、tasks174、cacheEntries22455、cacheBytes659587072/659619840、after242、scoped6、leases60、sessionObjects1490；余32768B，均为准入声明。

没有运行Gradle、构建APK、操作微信或追踪CI。Android/R8、ART、普通好友删除回包、当前页实际显示和至少60分钟同条件性能仍待用户验收。
