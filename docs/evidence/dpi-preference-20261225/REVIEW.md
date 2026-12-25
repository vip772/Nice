# Dpi调节：标准列表条目混用两种密度

基线 `dev` / `5e14a79a`，初始工作区干净。截图能确认「我」页同屏图标、标题、缩进和行高不一致；没有故障手机的进程记录、微信构建及调节值，不能从截图反推实际 DPI 或唯一时序。下面是原包与 Nice 源码证实的缺口。

## 原包依据

按 DexSQL 查方法、字段、调用者和资源 → JADX 阅读上下文 → DEX Smali 核对分支，另用 `aapt dump xmltree` 核对 `r/b/b5.xml` 和 `r/p/byv.xml`。输入为矩阵中的无覆盖微信 8.0.78/3180（280614450 B）及 8.0.80/3220（286320088 B）。仅分析界面尺寸，不操作微信。

| 合同 | 8.0.78 | 8.0.80 |
|---|---|---|
| `com.tencent.mm.ui.base.preference.g0.getView(int, View, ViewGroup)` 内调用的 `Preference` 公开实例方法 | `t(View, ViewGroup): View` | `q(View, ViewGroup): View` |
| 首参数空时创建 / 随后绑定 | `C(ViewGroup)` / `B(View)` | `y(ViewGroup)` / `x(View)` |
| 布局 F / 根 id | `0x7f0e15ac` / `0x7f0a5ba2` | `0x7f0e1594` / `0x7f0a5a77` |
| `Preference.I` 对应内容 id / `IconPreference` 内层 id | `0x7f0a1633` / `0x7f0a49b5` | `0x7f0a164d` / `0x7f0a48fe` |
| 图标行构造高度 / 显式覆盖字段 | `X1` / `W1` | `Y1` / `X1` |
| 构造 `dimen/ho` / 倍率方法 | `0x7f070257` / `ke5.a.A(Context)` | `0x7f070266` / `af5.a.A(Context)` |

1. 服务、收藏、朋友圈、作品、卡包、表情和设置的 XML 条目涉及多种 `IconPreference` 子类，服务、表情与设置甚至使用相同类。不能按名称或子类决定谁该缩放。两版标准行根 `minHeight` 均为 `dimen/b1` (`0x7f0700b3`)，与 `ho` 一同引用 `dimen/dj` (`0x7f070154`，56dp)。按当前资源求像素，不把 56 写作固定像素。
2. `le5.j` / `bf5.j.getDisplayMetrics()` 可取密度管理器 `f.e()`。Nice 将该结果转换为副本；`DpiRuntime.resource()` 看到返回值已匹配就返回，而实际 XML 使用的 `ResourcesImpl` 未必已更新。安装末尾只主动触达 Application；`Preference` 用自己的 `d:Context` 创建根和图标内容。新代码在对应布局绑定前触达 `d` 的配置，复用已有受管更新链。不在全局 metrics 高频读取中额外刷新。
3. 两版 `t/q` 均有 `if-nez`，传入非空行就跳过创建，仅绑定内容。仅当布局与根 id 均匹配且根最小高度与当前 XML 值不符，令本次复用参数为空，由微信自行创建整行，避免手改字体、图标、缩进。正常复用不重建。
4. 两版构造时保存的像素 `I` 和图标行默认高度会在绑定中回写到两个子容器，单换根行仍不足。仅当构造值过期且当前值吻合原生写入时修正这两个最小高度。两版 `A` 仅返回 `0x3f800000` 或 `0x3f8ccccd`，乘积经 `float-to-int`，故保留 1 或 1.1 倍的截断结果。图标行覆盖字段不为 -1 时不改。正常构造值不查子节点，不写宿主 final 字段。

## 接入、独立性和预算

`dpi_adjust` 默认关闭，配置、备份、重启锁存、显示设备基准及原有 11 个进程域不变。仅主进程 `RuntimeFeatures` → `DpiFeature.install` → `DpiRuntime` 使用 `Application.getClassLoader()` 按档案解析上述 `Preference` 方法和字段，签名不符不猜测。子进程 `HostChildRuntime` → `installChild` 不加载此 UI 合同。新增 `FeatureContext.modify` 独占目标一个，前置决定复用，宿主一次，成功后再检查代际。宿主异常原样传播，失败安装、注销重试与迟到回调沿原管理器。

检索 runtime 注册器与共享目标，没有另一个 `t/q(View,ViewGroup)` 持有者。首页文字颜色与沉浸在外层 `g0.getView` 接收最终行；群成员记录与资料页使用 Preference 字段及增删接口，并非新目标。不修改共享名单、入口显隐、配色或宿主全局缓存；静态调用关系不替代同开实机测试。

69 个定义。主进程 21 个通用固定目标 + 1 个条目绑定 + 1 个延迟内核目标，独占/句柄峰值各 22 → 23，声明与资源槽同步。各子进程实际峰值仍各 22。`FeatureResourcePlan` 总声明独占 528 → 529 / 4096，句柄 1373 → 1374 / 8192，缓存 944907400 / 944940168 B 不变；未加任务、线程、缓存、页面引用或定时重刷。声明不是 RAM 测量。

## 验证与剩余边界

JDK 17，`SDK` 为本轮新目录，`WORK` 为独立双档案输出。以下最终命令均退出 0。首次项目检查在 `check_group_statistics_data.py` 被前台 180 秒限制中断，保留记录，后续完整重跑及最终工作树检查均退出 0。

- `NICE_SDK_OUTPUT=$SDK python3 -B scripts/check_payment_page_sdk.py`：SDK 37 / API102 / Compose，Kotlin、Java 均成功，1162 个生产输入无漂移。
- `python3 -B scripts/check_project.py`：项目守卫、真实注册顺序、资源计划及 DPI 配置／备份／重启锁存 302 断言等通过。
- `python3 -B scripts/check_dpi_8080.py --sdk $SDK --work $WORK --manifest`：8078 / 8080 生产安装与管理器 1823 / 1824 断言；两版分别含尺寸 558、启动 1188、内核 5226、子进程 1132 断言。覆盖主进程 23 个安装位置失败、限额 22 拒绝、释放失败计费重试、迟到回调、20 轮启停、80 轮双所有者顺序及双向冲突拒绝。`python3 -B scripts/check_dpi.py --sdk-classes $SDK` 旧入口亦通过。
- `python3 -B scripts/check_disable_hot_update.py --sdk-classes $SDK`：关联主／子进程检查，1648 / 1262 断言，后者为 8080 热更新独立路径，非全功能同开验收。
- 对照：双版夹具与管理器相同，仅将基线的 `host/dpi` 与 `features/dpi` 重编后置于类路径首位，单独运行 `DpiRuntimeChecks.preferenceRows`。两版基线均在新行 XML 高度断言失败（退出 1）；当前工作树两版通过（退出 0）。覆盖代理返回 320 而实际资源仍 480、首建与复用、旧 168px → 112px、较小快照和 1.1 倍截断、显式高度覆盖、正确行连续复用 100 次、宿主异常不重放与关闭隔离。见[结果摘录](results.txt)。

这是生产回调和平台替身的行为验证，不是该手机的实际执行轨迹。未安装前已显示且之后不再绑定的行、非标准 XML、自绘和其他预加载路径不在新增处理范围内。没有操作微信、运行 Gradle、构建 APK 或跟踪 CI。Android/R8、ART、真实 XML 绘制、同条件流畅度及 60 分钟内存趋势待验收。请在原故障手机保持原 DPI 和字体，完整重启微信后对比首次进入「我」、切换标签返回、设置返回以及滚动复用；同时检查首页文字颜色、沉浸与条目显隐，关闭 DPI 后完整重启验证恢复。
