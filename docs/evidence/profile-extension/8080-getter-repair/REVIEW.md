# 微信 8.0.80 资料页头部绑定修复

## 现场与根因

设备日志中的 `profile_extension: NoSuchMethodException @ ProfileHeader$NativeBinding.<init>:48` 来自 8.0.80（3220）资料页安装失败。用户提供的 APK `/sdcard/1A-Nice修复日志/微信8080.apk` 为 286,320,088 B，SHA-256：`024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152`。

直接对该 APK 查询并解码得到：

- `NormalProfileHeaderPreference.K` 的类型是 `com.tencent.mm.storage.z3`；头部绑定方法为 `x(android.view.View):void`，位于 `classes11.dex`（DexSQL file_id 2）。
- 继承链是 `storage.z3 → contact.s → lm.f2 → gg5.f0 → Object`。用户名 getter 只在 `lm.f2` 声明为 `a1():String`，方法体返回 `field_username`；`NormalProfileHeaderPreference.x(View)` 对 `K` 调用 `lm.f2.a1():String`。该链中没有 `b1()`。
- `ProfileHeader.NativeBinding` 原来对 3180 和 3220 都查 `contact.type.b1()`。`HostReflection.findMethod` 沿父类查找后仍找不到 3220 的 `b1()`，因此在安装期抛出该异常。

证据来自对上述 APK 执行的 DexSQL 类／字段／方法／调用者查询与精确方法解码、JADX 单类反编译，以及对 `classes11.dex` 的 Baksmali 解码；相互印证了字段类型、继承链、`x(View)` 的 getter 调用和 getter 方法体。

## 失败范围

`NativeBinding` 在控制 worker 上构造，并且早于 `context.modify` 注册头部 Hook。构造失败后，`FeatureController` 将整个 `profile_extension` 代际标记失败并回滚其已取得资源，因此该功能下已开启的微信 ID、添加时间、实名尾字、进群时间和邀请人子项都会停用；注册器继续处理其他功能。恢复路径会在后续宿主刷新时重新尝试安装，同一签名错误可重复写入日志。日志没有记录每次尝试的触发事件，不能把每条记录等同于一次资料页绑定。

## 修复

只按已识别的宿主档案选择 getter：3180 保持 `b1()`，3220 使用 `a1()`。头部 Hook 签名、`proceed()` 次数、成功后绑定时序、身份解析、失败回滚、资源预算及其他功能均未改变。

同时修正 3220 JVM 宿主夹具：先前它把 3180 的 `y3.b1()` 机械改名为 `z3.b1()`，与错误生产查找一致，造成测试假通过。现在夹具按 APK 建模为 `z3 → contact.s → lm.f2`，只在 `lm.f2` 提供 `a1()` 并返回 `field_username`，不提供 `b1()`；现有真实安装器的新版边界场景因而会经过实际 getter 解析。

## 验证与边界

- 8.0.80 APK 的 DexSQL 查询／方法解码、JADX 和 Baksmali 检查均退出 0；APK 及原始反编译文件不入库。
- `NICE_GROUP_SDK=/tmp/nice-wechat8080-sdk-final/runtime python3 -B scripts/check_profile_extension_8080.py --manifest` 退出 0。脚本分别以 3180、3220 正式能力清单环境编译当前资料页生产安装器并运行 JVM 边界；两版均覆盖五项独立安装、头部身份／行刷新和关闭、资料数据路径、资源容量与失败清理。3220 测试夹具只在 `lm.f2` 提供 `a1()`，没有 `b1()`。这是明确宿主／Android／原生Hook替身，不是微信设备验收。
- 定向编译首次暴露新版夹具的服务接口转换仍匹配旧 `Object` 返回声明；按共用夹具真实的 `lp0.a` 声明修正后，3180 与 3220 最终均退出 0。`python3 -B -m py_compile scripts/check_profile_extension_8080.py` 与 `git diff --check` 均退出 0。
- `python3 -B scripts/check_project.py` 退出 0（JDK 17），项目源码守卫、宿主版本／能力与核心配置／生命周期回归通过。
- 用户随后反馈：微信 8.0.80（3220）资料页扩展实机验证成功。本记录登记该用户验收结果；设备型号、逐项开关组合和场景覆盖未提供，不作扩展推断。
- 本轮未运行完整 Nice SDK/API102/Compose 重编译、Gradle、Android/R8 或构建 APK；也没有至少 60 分钟的同条件性能数据。
- 源码根因和目标合同已核实，实机成功以用户反馈为依据；未提供的其它功能、设备、构建和长期性能范围仍按各自证据状态记录。
