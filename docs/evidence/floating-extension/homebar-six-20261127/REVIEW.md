# 首页底栏六项反馈：源码修正与验证边界

## 任务现场

- 仓库 `/root/Nice`，分支 `dev`；本轮接续基线 `c373e2265fa01b87c26b9d8a24ed7d4e22e6a910`。
- 保留了中断时全部未提交差异及历史测试，没有 reset、clean 或覆盖其他功能。接续备份位于用户固定备份目录 `homebar-six-20261127/`；最终备份同时收录新增文件，不只保存 tracked diff。
- 用户最新指令：持续执行、只报阶段进度，本轮工作统一中文提交推送。没有运行 Gradle、本地 APK、安装或操作微信；不追踪 CI。
- 当前源码版本 `1.0.125`，versionCode `134`。
- **完成边界：第1–5项完成本轮源码处理和适用本地检查；第6项根因未确认，未闭环。本轮新版实机验收0/6，不能将本报告或推送视为六项全部修好。**

## 固定反馈清单

| 编号 | 用户反馈 | 当前源码处理与证据 | 状态 |
| --- | --- | --- | --- |
| 1 | 删除动态重力高光 | 删除设置、参数、传感器实现及调用；旧Boolean字段校验后丢弃 | 源码／本地检查；真实设置页待验收 |
| 2 | 删除页面切换动画功能 | 删除设置及三个强制动画Hook；删除两个无消费者的pager反射定位、ThreadLocal及无用helper；点击使用宿主原有行为 | 源码／本地检查；原生触摸待验收 |
| 3 | 按住左右拖动卡顿 | 修正旧尝试只首次发送目标、按下时立刻取消消费者两处真实源码缺陷；每手势一个容量1的合并通道，每帧取最新目标；move不再新建位置／速度动画job | 生产消费者回归及集成断言通过；实机帧耗时未测 |
| 4 | 关闭使用悬浮底栏后Monet不生效 | 普通NavigationBar使用共享容器／前景决策；原生位图显式按类别tint，不再忽略传入tint | 生产颜色策略及真实SDK编译；实际像素待验收 |
| 5 | 关闭液态玻璃后Monet不生效 | 无玻璃悬浮底栏与普通底栏共用颜色策略；关闭surfaces／accents／text保留对应回退，原生图标分类开关独立 | 同上；实际像素待验收 |
| 6 | 通讯录／发现滚动底栏闪烁 | 撤回没有真实语义依据的24px阈值和行高位移换算；确认现有会话滚动Hook只在会话页生效，增加非会话页隔离回归；没有证据证明截图中的闪烁由这些回调引发 | **未定位、未闭环，不能标记修复成功** |

## 完整生效链与独立性

宿主限定微信8.0.78（3180）主进程、真实宿主ClassLoader与libxposed API102。配置定义／统一持久化及备份 → 配置通知 → HostRuntime.refresh → FeatureRegistry.apply → FloatingHomeBarFeature → HomeBarOwner → 原生成功事件 → HomeBarUi → app ComposeHomeBar。默认独立关闭，runtime不依赖设置UI或Compose。

退役 `floating_home_bar.animate_page_change`、`floating_home_bar.gravity_highlight`；有效字段11→9。旧本地／备份合法字段校验后丢弃，错误类型仍拒绝，不重新启用旧功能。保留四个固定原生分页、角标、双击主页、长按发现及松手／取消回弹。两个退役动画配置不再影响安装必要条件。

移除的是TabsAdapter.onTabClick及两个pager setter的强制动画修改，不是MainTabUI.a(int)的成功观察。与沉浸共用的MainTabUI.a(int)、TabsAdapter.onPageSelected和磨砂getter／setter仍经既有共享适配器；会话滚动与置顶分组的共享入口未改语义。未增加同目标修改、扩大冲突白名单或改动公共Monet运行时。宿主至多执行一次，异常传播保留。

Monet改变的是模块自有Compose底栏和位图显示，不写宿主原生Bitmap。原生图标主题变化时重新快照，并按对应类别决定是否对模块Image应用ColorFilter；关闭类别不强制覆盖该类别的原图颜色。32组日夜／图标／类别组合测试执行生产颜色函数；两条Compose消费路径只做源码集成断言和SDK类型检查，**不是UI像素测试**。

## 拖动生命周期与成本

`DragTargetUpdates`每次手势建立一个CONFLATED通道及一个消费者；接收后等待帧，再取最新待处理目标。无目标时挂起，不轮询、不空闲唤醒、不建线程池。`updateValue`只改可观察目标并offer；targetValue改为Compose状态，避免预览目标不触发观察。位置与速度只在消费者中snap，速度使用单调时间。

按下先beginDrag／press，再设置初始目标；press不再取消消费者。松手、取消、程序化切换先停止并丢弃旧手势通道，再恢复动画。关闭取消消费者、长按及动画job；pointerInput取消也走取消回调。回归覆盖10,000目标合并、反向、手动帧边界、空闲、20次取消／重开、销毁后不更新，以及apply挂起时取消。真实Android输入、手势命中、回弹像素、CPU／GC与掉帧数据没有测量，不能承诺量化收益。

## 图标构建与预算审查

发现此前只处理单张Bitmap失败，不能保证后续tab失败时回滚已完成tab；早期图标可能在整组构建失败后留在RenderResources账本。本轮以生产 `NativeIconBitmaps` 对整组构建统一持有，含内联swatch；只有整组成功才commit给composition disposal。失败逐项回收，回收失败仍由RenderResources持有并计费，等待真实清理重试；不吞异常、不清零outstanding。

这修复了可从源码证明的异常回滚缺口，**未证明它是本次闪烁或单行close异常的根因**。fixture使用生产整组owner、生产RenderResources与生产中央账本；Android Bitmap/View方法体明确为JVM替身，不模拟真实像素。

| 类别 | 修改前→后申报 | 实际持有／峰值与结论 |
| --- | --- | --- |
| 直接修改目标／通用句柄／转交句柄 | 18／23／3 → 不变 | 移除3个订阅；实际17订阅+owner+2能力租约=20句柄，未借此扩容 |
| 图形条数 | 34→34 | 双窗图形2+旧图标16+新图标16；swatch在filled前归还，不额外同时占用 |
| 图形字节 | 136MiB→136MiB | 视口／blur／折射等保守权重加实际Bitmap尺寸；不是预分配或RAM实测 |
| 能力租约 | 2→2 | DEX及图形中央能力，关闭由既有生命周期管理 |
| 后台任务槽／新增线程池 | 0→0 | 手势消费者归属composition scope；通道容量1，停止后清理 |
| 全局声明及上限 | 未调整 | 当前精确汇总见 `budget.json`；不得沿用旧文档某次历史余额 |

未改变全局FeatureResourcePlan、缓存分区或清理失败保留计费语义。刚好到限、35th拒绝、字节拒绝、部分构建回滚、旧新图标交叠、双窗准入拒绝、清理失败重试及迟到回调由runtime全套覆盖。共享沉浸两种启闭顺序、80轮组件回归和20轮底栏启停属于本地明确替身边界，不是实机独立性验收。

## 验证证据

最终命令、实际返回码和耗时以 `results.json` 为准；每组完整标准输出单独保留。`compile-result.json`及编译输入／依赖锁记录真实Android37.0／API102／Compose输入；`inputs-before.json`与`inputs-after.json`必须相同，检查对象是工作树而非HEAD。

- `check_home_bar_ui.py`：全量生产SDK／Compose类型检查、AAR元数据和实际字节码Content调用目标。
- `check_home_bar_runtime.py --suite all`：生产owner／中央预算／分配器及共享适配器；Android／宿主方法体为显式替身。
- `check_home_bar_compose_mount.py`：真实Compose Recomposer及生产close，平台窗口体为替身。
- `check_project.py`：完整项目、配置迁移与资源守卫。
- `check_home_bar_drag.py`：生产通道消费者与生产颜色函数；手动frame及两条UI路径静态断言。
- `check_monet.py --module-theme`：主题snapshot／类别／传输，非Compose实机像素。
- `check_home_bar_native.py`：本地宿主APK／DEX／smali合同，只读，不运行微信；不等于ART派发。
- `budget.json`：从最终编译的生产FeatureDefinitions／FeatureResourcePlan汇总。
- `git diff --check`及最后非文档输入哈希复核。

历史失败保留：旧会话卡在git pager；退出pager后恢复，不把工具超时当项目检查失败。一次终端Python转义错误未写入目标文件，改为独立脚本后执行；最后验证采用subprocess真实返回码，不依赖外层shell的0。前期策略测试不证明像素；无依据阈值没有为保留旧fixture结果而留在生产。

## 未闭环与验收边界

1. 第6项只有截图、单行清理异常和有限mapping信息，没有能区分捕获空帧、图形覆盖、组合重建及资源清理竞态的故障进程内记录。不能宣称已锁定唯一根因，也不能把图标异常回滚修正当作闪烁验收。
2. 不增加延时重刷、轮询、无依据滚动阈值或放大绘制额度。没有为了补证而操作微信、采集聊天内容／联系人／截图或启动默认开启探针。
3. Android/R8构建、真实ART、普通／无玻璃Monet像素、拖动和点击／长按、通讯录／发现滚动及至少60分钟同条件内存／GC／帧耗时均待用户集中实机验收。当前六项不能宣布整体完成。
4. Git提交与远端回读凭据保存在固定备份／接续目录；本审查与对应源码统一提交，提交本身不改变以上未验收状态。
