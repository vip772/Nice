# DPI 与小程序桌面背景续修（2026-12-12）

## 当前范围与状态

- 开始基线：`dev@304d33954827c1a37e72944abb6d54a31098092e`，微信 8.0.78／versionCode 3180，设备已安装 XWeb 1560039 的静态内核样本。版本保持 Nice 1.0.139（148）。提交前联网核对 `origin/dev` 仍为同一基线，无远端新提交需要整合。
- 用户明确确认**表情艾特实机验收成功**，本轮不修改其实现；好友直达头像没有新的同等明确确认，不登记为实机成功。历史好友直达完整运行套件的相册准备／回传失败仍未定位，不在本轮两项续修范围内。
- 本轮只修改小程序 DPI 的遗漏路径和桌面背景出现条件；源码、允许的本地检查及交付记录已完成，新版两项实机结果仍为待验收，不能记为已彻底修好。
- 不运行 Gradle、不构建 APK、不操作微信、不追踪 CI。Android/R8、ART Hook、XWeb 实际像素／触控及同条件长期内存和帧耗时均未验收。

## 1. 下拉背景：从“部分露出”改为原生稳定展开

### 已核实证据

旧依据 `com.tencent.mm.plugin.taskbar.ui.b0.k():boolean` 只检查容器底边相对于原生偏移及列表首项位置，试探性下拉也能返回真，不能用作稳定展开条件。`P` 同样不充分：`h0.run()` 设置 `x0=true`、`I=false` 并投递 `g0`；`g0.run()` 先按 `TaskBarContainer.getTop()` 发起 `smoothScrollBy`，再调用 `m(true,false,0,0)`，早于滚动完成。`b0.onScrollStateChanged(AbsListView,int):void` 在原生 idle 时清除 `x0`；关闭入口 `b0.b(int):void` 提前进入关闭状态。相关 DexSQL 查询、JADX 上下文和 Smali 摘录见本目录 `followup-native/`。

### 当前实现

`BackgroundBeautyRuntime.kt` 安装时解析 `k()` 和 `P/x0/I/g` 元数据；绘制时必须同时满足已打开、非动画滚动、非关闭、容器已布局且 top 非负、原生 `k()` 可见，才保留桌面原生对比背景。top 边界来自原生按容器 top 滚动对齐的行为，不是猜测的滚动距离或延时阈值。未满足时沿现有首页壁纸路径处理；元数据缺失或调用失败保留原生绘制，不压掉未知宿主状态的背景。

新增两个成功后观察：原生 idle 后、关闭请求后，只使当前控制器相关渐变／底部 View 失效，不改宿主参数、返回值、标志和滚动行为。无延时重刷、轮询、额外绘制倍率或线程。关闭先使旧代失效，再按既有 UI 清理机制关闭订阅、清空方法／字段元数据和弱引用。

### 目标、所有权与依赖

| 目标（3180，主进程，宿主 ClassLoader，实例方法） | 语义与归属 |
| --- | --- |
| `com.tencent.mm.plugin.taskbar.ui.b0.onScrollStateChanged(android.widget.AbsListView,int):void` | `hookOnce("desktop-idle")` → `ImmersiveHooks.after` → 受管成功观察；只在 state=0 时失效相关 View |
| `com.tencent.mm.plugin.taskbar.ui.b0.b(int):void` | `hookOnce("desktop-close")` → 同一受管成功观察链；不改变关闭行为 |

原生调用一次，原生抛错不通知成功观察；观察异常由现有隔离链上报。当前源码没有其他业务修改这两个精确目标；仍核查同一沉浸适配器及首页侧栏／首页扩展共享目标的双向关闭。未修改通用管理器、共享白名单或其他功能开关。

资源声明仍为修改64、after96、handles160、owned8、租约1，任务／图片缓存不变。完整保留原生声明的安装夹具本轮使用69/96个成功观察，20次启停无残留；包含状态行为替身的另一夹具为56/96个观察、136/160个句柄。两种夹具范围不同，不把56或69当作设备全部动态路径的实测峰值。新目标失败回滚和同配置重试、实际观察数刚好到限／少一拒绝，以及既有共享目标80组双向启停均通过。

## 2. DPI：补齐备用窗口与独立 Pinus 内核密度

### 已核实证据与修正边界

原两条普通／半屏窗口返回值修正没有覆盖全部路径：`af.g` 从 Display 初始化并持有自己的 metrics；Pinus Chromium 内核由独立 ClassLoader 加载，`PhysicalDisplayAndroid` 的物理显示更新读取真实 Display 或窗口 metrics，再通过 `getForcedDIPScale()` 确定渲染密度。只改微信 Resources 或上层窗口 metrics 不能覆盖这些实现。上述是静态确认的遗漏，不是已完成实际像素复现或用户失败页面唯一归因。

`DpiRuntime.java` 新增精确窗口返回值适配，并在 `n76.l.b()` 返回真实内核 loader 后按需安装一个密度返回值 Hook。初始化时只读 `n76.k.a`／`n76.l.c` 接管已取得的 loader，不主动调用获取器、启动或预热 XWeb；不 Hook 全局 ClassLoader。真实内核 `getForcedDIPScale():float` 正常执行后返回目标 `dpi/160f`，不叠加倍率、不直接写缓存字段，避免内核重新初始化自己的缓存后丢失返回值适配。

| 新目标 | 实际加载器／类型与阶段 |
| --- | --- |
| `af.g.getDisplayMetrics():android.util.DisplayMetrics` | 微信宿主 loader，实例修改；原生正常返回后复制并适配 UI metrics |
| `af.g.getVDisplayMetrics(boolean):android.util.DisplayMetrics` | 同上；保留原生视口像素尺寸与折叠分支 |
| `n76.l.b():java.lang.ClassLoader` | 微信宿主 loader，实例修改；原生执行一次、异常原样传播，成功后取得实际内核 loader，不替换返回的 loader |
| `org.chromium.ui.display.PhysicalDisplayAndroid.getForcedDIPScale():float` | 上述独立 Pinus loader，静态修改；原生执行一次，正常返回后适配为目标密度 |

目标以声明类、参数、返回类型及 static/instance 合同校验；字段类型和归属也校验。每一代只接管一个实际内核 loader，多次取得同一 loader 不重复安装；若内核缺失、安装被拒绝、同目标冲突或代内 loader 更换，报告失败并使本代失效／回滚，不静默显示成功、不覆盖已有所有者。所有 Hook 经 `FeatureContext.modify` 申请；关闭及迟到回调服从本代活性，原始内核 getter 与异常语义保留。

当前源码没有其他功能使用这些精确新目标；未改通用冲突规则。DPI 的系统／设备原始密度检测基准保持原路径，不 Hook `Display.getMetrics/getRealMetrics`，不改系统 DPI，不写重启检测的物理缓存。原生窗口、半屏、JS device-info 与 Chromium 渲染间接链已审查；关联源包括原 SVG／资源尺寸、启动判定、11个登记进程、现有防热更新子进程接入与首页底栏注册顺序。DPI 与沉浸无新同目标，保留各自状态和关闭责任；同时开启的真实像素和性能仍待实机验收。

### 预算计算

- DPI 每进程修改目标／句柄／`resourceLimit`：**18 → 22**。
- 原18 + `af.g` 两目标 + loader 获取一目标 = **21个固定目标**；实际取得 Pinus loader 后再增加内核 scale **1个惰性目标**，峰值22。
- 其他 observe/after/scoped、任务、缓存、线程和宿主租约均不增加；全局硬上限不变。声明总额由当前定义与 `FeatureResourcePlan` 计算，不将额度当作预分配对象或设备 RAM。
- `DpiSettingChecks`、真实安装／子进程夹具和22个失败位置断言已同步；覆盖22刚好到限、21拒绝第22项、清理失败保留计费与显式重试、两 owner／两种关闭顺序、关闭后的迟到回调、惰性安装拒绝及已有 Hook 冲突隔离。
- Pinus 专项使用真实安装器和管理器、child-first loader 替身，不证明 Android ART、实际 Chromium 原生重建或页面视觉等比效果。

DPI 开启／修改／关闭仍需完整重启微信及其相关子进程。本次不改变设置、默认值400、范围120–960、11进程范围、配置或备份格式；不承诺网页固定 px、原生自绘或独立渲染进程全部同比缩放。

## 3. 本地验证（当前工作树）

Java/JVM目标17，项目入口及最终沉浸回归使用JDK17；SDK/API102/Compose定向编译3个修改过的生产源，保留依赖编译结果，最终核实1073个生产输入与编译回执成员及内容一致。不称为全量 Android 构建。

| 命令 | 返回码及结果 |
| --- | --- |
| `python3 /tmp/nice-mini-followup-20261212/compile_current.py` | Kotlin 0、Java 0；3源定向编译 |
| `python3 scripts/check_dpi.py --sdk-classes /tmp/nice-mini-followup-20261212/sdk` | 0；原生尺寸558、启动基准1188、安装／共存1605、子进程330、Pinus loader／渲染合同5226断言；Pinus160组冷／热生命周期 |
| `python3 scripts/check_immersive_desktop.py --sdk-classes /tmp/nice-mini-followup-20261212/sdk --work /tmp/nice-mini-followup-20261212/desktop-final4` | 0；桌面2036断言、20次启停；新增两个安装失败、刚好到限／少一拒绝、69/96声明安装、共享目标80组双向启停及动态失败恢复 |
| `export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64; export PATH="$JAVA_HOME/bin:$PATH"; python3 -u scripts/check_project.py` | 最终完整返回0；DPI预算、全局资源计划、真实功能注册等入口检查通过；不代表所有功能实机验收 |
| `python3 -m py_compile scripts/check_dpi.py scripts/check_immersive_desktop.py scripts/dpi_fixtures.py` | 0 |
| `git diff --check` | 0 |

声明生成器的新增状态签名仅在 `--desktop-state` 显式模式启用，其他既有调用者的默认输出不变；与基线生成的183个class逐文件字节比较一致，见 `generator-defaults-followup.json`，未改公共生产适配器。

本轮回执见 [results-followup.json](results-followup.json)，日志在 `logs/followup-*`。项目入口首轮曾因工具180秒时限中断在 `check_group_statistics_data.py`，该次不算通过；保留中断日志，随后采用有独立返回码文件的后台运行得到完整0。

追加验证有两次夹具问题，保留对应日志：首次错误假定 UI 延后清理在单次 drain 后已归还所有句柄，改为验证先失效、经显式生命周期收尾后归零；第二次广泛安装套件误用了行为夹具的 ClassPath，旧64预算失败断言不成立，恢复该套件要求的“原生声明在前”加载顺序并补齐新增声明后通过。未为通过这些检查修改生产行为、放宽预算或删除旧断言。

## 4. 配置、性能与交付边界

- 本轮无配置 ID、类型、默认值、范围、语义、持久结构、备份、附件或宿主通信变化；`FeatureDefinitions` 只变资源声明。配置保留数据降级／再升级读写链未改，不重新主张新的兼容基线；现有 Schema／预算入口检查通过不等于设备覆盖安装验收。
- 高频绘制只读取安装时解析的元数据；新 idle／close 观察只处理当前控制器的有限相关 View。Pinus重复 loader 获取命中同一身份不再解析／安装；无新增定时器、队列、线程或页面强引用。未测同条件60分钟趋势、帧耗时、GC、CPU和长驻内存，不承诺零掉帧或量化内存收益。
- 备份固定目录：`/storage/emulated/0/1-Nice备份/mini-followup-20261212/`；本地编译与逆向结果保留 `/tmp/nice-mini-followup-20261212/`。不提交用户视频、截图、聊天内容、密钥或 APK。
- 授权：两项完成后统一中文提交推送 `dev`。Git提交和远端最终回执在交付说明中给出；本记录为提交前的本地验证快照，不预填未知提交或伪造推送成功。

## 5. 新版统一实机待验收

1. 保持现有壁纸，从首页仅下拉试探并松手回弹，背景不提前整体变色；完整展开且原生滚动停稳后才显示桌面对比背景；关闭、重新展开及其他三页／进入 Nice 返回继续正常。
2. 保存目标DPI，完整重启微信及相关子进程；在此前偏大的同一小程序及普通／半屏窗口比较文字、控件、触控位置、滚动与横竖屏；关闭DPI并完整重启能够恢复。出现失败时按实际页面与日志继续定位，不把本地替身结果当成设备事实。
3. 表情艾特沿用已验收实现；好友直达头像保持单独待确认。Android/R8、真实Hook及长期性能单列，未验收不算通过。
