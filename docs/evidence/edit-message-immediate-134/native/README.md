# 3180 修改聊天记录：原生写入与通知证据

本目录为**只读原生静态核查**，不读取真实聊天库、不启动微信、不调用原生业务、不联网，不运行 Gradle 或构建 APK。源码/JVM 回归与实机 ART、消息行绘制必须另行报告。

## 可重复执行

从仓库根目录运行：

```sh
python3 scripts/check_edit_message_native.py \
  --apk /sdcard/Download/微信8078.apk \
  --jadx /root/workspace/.apk-tools/jadx-1.5.6-o61rrh02 \
  --report-dir docs/evidence/edit-message-immediate-134/native
```

`--jadx`也接受其`lib`目录或fat jar。工具直接使用本机JADX打包的迁移命名空间`com.android.tools.smali.dexlib2`，不是不存在的`/tmp/smali-tools`或旧`org.jf`包；只在唯一临时目录提取17个DEX并编译Java枚举器，完成后退出。未把APK、DEX、全类反编译或数万行Smali提交到仓库。

- [结果及来源哈希](result.json)：APK、17个DEX、JADX fat jar、检查脚本及内嵌Java工具源的SHA256；8个目标类的DEX/父类对应；10项断言结果；APK前后未变化核对。
- [合同列表](native-contracts.tsv)：类位置与逐项结果。
- [原始检查日志](native-check.log)：`javac`、Java检查器真实退出码，成功均为0。
- [必要方法片段](method-fragments.txt)：从真实DEX指令直接导出，保留code-unit偏移、绝对寄存器、引用及分支目的地址；仅已标明省略的位置不是完整方法。

本轮原APK大小280,614,450字节，SHA256为`41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。初始外部保留目录只有15个DEX，缺5/7；本检查直接读取原APK全部17个，不依赖缺失目录，也不修改它。临时只读核查还确认15个已有DEX与原APK同名entry全部哈希一致；正式可重复结果以本目录记录的原APK与17个entry哈希为准。

## 精确合同与已核实条件

以下均为3180实际声明，完整描述符见[指令证据](method-fragments.txt)。

1. **继承关系**：`storage.e9 → dx0.p3 → im.c8 → qf5.f0`；前三级在`classes11.dex`、末级在`classes6.dex`。`storage.f9 → qf5.s0`位于`classes11.dex`；通知队列`qf5.v0`位于`classes12.dex`。
2. **正文setter**：`e9.b1(String):void`最终`invoke-super im.c8.b1(String):void`。父setter明确`field_content = 参数`后写`o = true`。
3. **dirty门控**：`e9.convertTo():ContentValues`委托`im.c8.convertTo()`；后者读取`o`后，`if-eqz`直接跳过`put("content",field_content)`。直接反射设置正文不设置dirty，不能把后续storage返回非零等同于正文已持久化。
4. **fresh完整解码**：`e9.<init>():void`经父构造初始化dirty为false。`e9.convertFrom(Cursor):void`先调用真实父全列解码器，再处理`systemRowid`及合理msgId；父解码器直接读取列并`parseBuff()`。它不是“复用旧UI对象并重置全部缓存”的API，必须每次新建对象、查询完整行，而不是仅七字段投影。
5. **解码容量条件**：`e9.convertFrom(Cursor)`存在正文超过2Mi字符的原生降级/异步维护分支，故调用者须在调用前实施更小的512Ki字符上限；本检查只核字节码，不执行该分支。
6. **原生保存与通知**：`f9.Ic(long,e9):int`完整方法仅调用`Qc(long,e9,true)`。`Qc`两个DB后端均调用`convertTo()`；更新结果非零且notify为true才依次执行`qf5.s0.doNotify()`、构造`vn3.l0(talker,"update",message,0)`、`f9.Z0(l0)`。
7. **无额外写入前置的通知发布**：`doNotify():void`入队默认通配通知；`Z0(vn3.l0):void`只在事件新入队后flush，未要求先调用`Ic`的内部标记。`vn3.l0(String,String,e9,int)`将完整消息放入`c:ArrayList`并携带消息sequence。
8. **原生锁和线程边界**：`qf5.v0.c():void`在原生通知锁未释放时按原协议延后；不能强行解锁。原生分发会先在调用线程执行会话维护，再按监听Looper/队列通知；不得在主线程读库，也不能承诺当前调用栈同步完成像素。

其中dirty门控、结果/notify双条件、分支跳转目的、调用顺序均由检查器逐指令断言，**不是只检查签名存在**。该检查器不声称证明任意宿主版本、并发时序或手机真实显示。

## 本轮最小安全决策

主代理采用：在同一账户/数据库代际下，按确认的同一source表读取完整行；每次`new e9 + SELECT * + convertFrom`，并先检查正文容量。只对正确身份执行内容CAS，CAS返回0不回退到无条件写入；成功后使用完整消息依原生顺序发布`doNotify → Z0(update)`，不再调用`Ic`进行第二次无CAS写入。

这样既避免修改UI持有对象，又保留内容CAS，覆盖旧备用写库不通知当前聊天的缺口。`Z0`也会进入原生会话维护，因此模块自己的摘要更新不得覆盖更新后的原生结果。通知错误不可伪报已提交内容回滚，更不能重放写库。

原生setter/保存/通知链未发现必须另调的“清全局parser缓存”步骤；本目录不为其猜测签名或加入全局clear。转账XML解析与当前行缓存由对应专项证据核查，不以本目录的storage合同替代。未将静态验证写成ART/像素/即时显示已通过；新版实机仍待用户使用非重要测试记录验收。

## 本次检查过程中的失败记录

- 原生检查首次执行及加强构造链后的执行均10项通过、退出0。
- 未跟踪新文件的`git diff --no-index --check /dev/null <file>`正常有差异时返回1；第一次串行命令因`set -e`遇到该返回提前结束，不是原生合同失败。随后显式核验退出码和输出，发现指令文本中3处空字符串被渲染为空操作数，造成真实行尾空格（修正前第24、65、200行）；该次检查按失败保留。
- 修正检查脚本的字符串引用渲染：输出带引号且转义的字符串，空字符串明确写作`""`，未删指令或放宽断言。后续格式复核另发现日志第15行多一个EOF空行；生成器改为去掉多余末尾空行后保留一个换行。上述均为证据生成格式修正，原生10项断言始终未失败。重新运行脚本产生最终结果，并逐文件重新检查格式。
