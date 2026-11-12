# Nice API 2 可安装示例

2026-11-12用户先确认Nice 1.0.39（48）/微信3180的群聊分析“测试全部成功”，后针对Hook/Dex补充手动清单确认“除了jni没有测试，其他的都测试成功。”群聊业务、hook_demo三阶段/解除与关闭恢复、code_demo的Dex基本加载/重复加载与独立关闭三组通过，基本手动验收3/4；JNI未测试；匹配arm64-v8a So已生成部署，准备阻塞解除，待用户手动验收。[用户确认范围](../docs/evidence/plugin-platform/device/USER_ACCEPTANCE.md)保留可选AI/发送未单列明细、Hook/Dex未附具体计数和原始日志的边界；完整冲突/异常矩阵及长期性能仍待验收。

将plugins下某个完整目录复制到微信可读的 `Android/media/com.tencent.mm/Nice/脚本插件/`，保持目录ID与info.prop/main.java结构。Nice插件总开关和每个插件均默认关闭；在Nice插件页刷新并选择加载。最多同时4个，三个例子不会自动开启、发消息或加载So。API与限制见[编写指南](../docs/PLUGIN_API.md)。

## group_analysis

依据用户提供的3837行群聊统计/AI附件，用Nice API重写完整业务链；不保留pl旧接口与内部DexKit/线程/UI机制。长按群消息→分析→选择今日/7天/30天/全部→SQL聚合及成员名称→报告→可选AI→PNG分页→确认发回该群。另有当前群列表、类型/小时分布、排行、报告文本文件、模型列表和连接测试。

报告中AI设置依次保存HTTPS API地址（如含/v1的服务根地址）、总结路径、密钥和模型。密钥仅存微信app私有插件properties，不包含在Nice通用备份；此存储未加密，host可信插件和同进程代码有权限读取。默认无地址/密钥，不发送网络请求。总结前确认向配置服务发送聊天样本，发群也有独立确认。HTTP失败不展示服务错误正文/凭证，不自动重试发送。

统计覆盖所选时段非10000系统消息，来源为message表，成员为当前群名单而非历史成员快照。发言身份由isSend和`发送者:\n`识别，无法识别单列；501行上限显示“超过500”，排行显示前10，消息类型前20，小时最多24；AI只用最近120条文本，每条最多600字符，并明确样本边界。不是原附件的全部视觉与语义细节复刻：原自绘仪表板、词云/情绪启发式、低活跃成员详情和全局均匀抽样未移植，使用有界报告与字符图替代；该差异不影响指定的八步业务验收链。

图片为worker离屏绘制报告，按900字符分页、最多24页，每次发送使用唯一文件名，避免微信异步消费被后续报告覆盖，总文件额度64 MiB；超过字号/行数/文件额度会明确失败，不能把部分发送误认为全部成功。已受理页不自动重发。源图片持久保留以供微信异步消费，额度耗尽时明确拒绝，需在确认送达后通过插件文件API清理旧报告；不会按猜测延时删除。本次手动清单已包含确认后核对群内实际送达，业务按用户整体确认登记通过；没有另附各页/文件的送达明细，不据此保证任意后续发送。关闭后清理菜单、Dialog、任务、网络、缓存与解释器；持久配置和报告文件保留在私有目录，不宣称物理删除。

## hook_demo

长按消息→Hook演示→before/after/replace/解除/计数。目标是3180已核实的 `b41.u1.l(String,String):String`，保持参数和结果，replace显式proceed；实际回调次数随微信是否走该名称入口而变化。平台真实三阶段和宿主至多一次验证由HostScriptChecks覆盖，示例只负责可操作的选择/解除。相同目标被其他插件占用会拒绝，关闭本例自动解除。避免用Hook改变其他功能状态。用户已按[补充手动清单](../docs/PLUGIN_HOST_DEVICE_TESTS.md)确认三阶段计数、解除和菜单独立关闭/恢复通过；同目标冲突与完整多功能开关/失败矩阵仍待验收。

## code_demo 与 plugin-helper

code_demo默认仅注册菜单，缺少产物时清楚失败；不会带入未知二进制。辅助源码包含Helper.message与NativeBridge.initialize/value、native/demo.cpp；可在具备Android SDK/NDK的外部环境准备：

```sh
javac --release 8 -d out/classes examples/plugin-helper/src/sample/nice/plugin/*.java
# 使用已安装SDK build-tools的d8，禁止将纯class Jar直接交给Android loader。
d8 --min-api 27 --output out/dex out/classes/sample/nice/plugin/Helper.class out/classes/sample/nice/plugin/NativeBridge.class
# 将out/dex/classes.dex复制为code_demo/code/helper.dex。
# 以下为arm64示例，换成微信实际进程ABI、NDK路径和API等级。
$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android27-clang++ -shared -fPIC examples/plugin-helper/native/demo.cpp -o libnice_plugin_demo.so
# 将so放入code_demo/native/arm64-v8a/libnice_plugin_demo.so。
```

源码交付阶段未执行D8、NDK、Gradle、APK构建或下载构建产物；后续实机准备已单独通过SDK36 D8生成并部署helper.dex，详见[Hook与Dex/JNI手动验证](../docs/PLUGIN_HOST_DEVICE_TESTS.md)，后续用户已确认Dex基本ART加载、重复加载和独立关闭通过。后续JNI准备已使用Ubuntu Clang18/LLD18显式指定aarch64-linux-android27，配合官方NDK r27c Android头文件、启动对象及API27 libc桩生成5520字节arm64-v8a So并部署。该受控交叉编译未使用NDK的x86_64宿主可执行文件，也未链接Linux glibc；完整命令与输入哈希见[JNI准备证据](../docs/evidence/plugin-platform/device/jni-preparation.json)。JNI准备阻塞解除，实际初始化仍待用户手动验收。load也接受含classes.dex的Jar；DEX须为035/037/038/039/040标准单文件格式（含完整header、SHA-1与Adler32），不支持041容器；同代码/native目录在本代缓存，替换需重载，已初始化So需微信重启。NativeBridge必须由返回的DexClassLoader定义，并由其内部System.loadLibrary绑定JNI；ELF/位数/ABI通过只是先决条件，不证明依赖或SELinux可运行。菜单“加载Dex”预期提示Nice Dex helper ready，该基本路径已获用户手动成功确认；“初始化JNI”预期结果42，So现已部署，仍待用户手动验收。其他格式、加载失败与驻留矩阵另待专项验证。

## 本地验证

`python3 scripts/check_plugin_examples.py`：真实BeanShell执行交付脚本，API调用由记录替身接收；捕获脚本实际发出的SQL后在SQLite测试群筛选、自发/接收归属、系统排除、计数与上限。辅助Java定向编译。平台适配器与原生API102另由services/sdk/coexistence检查覆盖。均不代替真实数据库、UI、发送、Dex/JNI或长期性能验收。