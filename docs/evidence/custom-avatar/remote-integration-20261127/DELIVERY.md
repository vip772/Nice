# 远端整合：自定义头像与首页悬浮底栏

## 用户授权与现场

用户于2026-11-27明确要求「拉取远端，远端已经更新，适配后提交推送」。此授权覆盖此前仅本地保存的限制；此前 [本地交付](../DELIVERY.md)、[审查](../REVIEW.md) 中不提交、旧HEAD与版本都是当时快照，不改写旧失败/验证记录。

初始分支 `dev`，HEAD `c373e2265fa01b87c26b9d8a24ed7d4e22e6a910`。本轮 fetch `origin dev` 退出0，远端增加三提交：

- `5f11293` 精简首页底栏设置并修正拖动与主题资源回滚；
- `c759ae3` 修复首页悬浮底栏绘制重入并隔离故障窗口；
- `2e3eff4469fbd6c7e9573d01468fdccf720db823` 修正首页悬浮底栏冷启动安装顺序与恢复时机。

同步前显式保存148项未提交文件SHA256、二进制差异和完整tar到 `/tmp/nice-avatar-integration-20261127T1200/`，再显式 `git stash push --include-untracked`、`git -c merge.autostash=false merge --ff-only origin/dev`、`git stash apply`。没有 reset/强制覆盖/隐式stash。apply返回1是两份文档顶部冲突，不是源码丢失；原stash保留不删除。文档按双方历史记录合并，源码自动合并后逐项核验。

## 适配范围

- `RuntimeFeatures` 保留远端底栏先注册/先安装，随后按原目录相对顺序注册其余功能；头像绑定仍存在，目录/搜索未随安装顺序重排。新增独立实际registry trace选择底栏、头像、气泡、首页文字颜色、消息文本颜色，验证20轮安装顺序/无关配置与独立关闭，明确installer主体为trace替身，不是五项实际绘制同开。
- `FeatureDefinitions` 保留远端移除3条底栏Hook后的注释与原预留声明（仍18修改/23句柄/3转交/136MiB），未擅自把预留当实际安装数或直接缩额；头像新增11修改、1成功观察、2任务槽、52MiB不变。没有为兼容放宽共享白名单或修改头像原生目标。
- `check_project.py` 同时保留头像core suite及远端绘制/静态守卫；旧底栏退役设置读入后丢弃的迁移规则完整保留，头像12字段/PNG引用与备份恢复独立。
- 远端的STARTED恢复、无额外attached等待、原生外层绘制守卫、pre-draw采样、故障窗口退役、拖动合并/生命周期、两样式语义配色及原生图标整组回滚源码原样保留。
- 发布源码版本由远端1.0.127（136）递增为 **1.0.128（137）**，没有本地Gradle/APK构建。提交推送不证明R8、ART或实机。

头像生效链、3180真实签名、资源峰值、通知同步透传/冷预热、查询失败清菜单、关闭恢复及来源独立朋友圈通知/虚拟分组缺席限制沿用[完整审查](../REVIEW.md)与[功能说明](../../../CUSTOM_AVATAR.md)。没有把来源不存在于Nice的独立生产者补写成已支持。

## 验证与审查

本轮仅允许的静态、真实SDK/Kotlin/Java/Compose及JVM检查，不Gradle/APK、手机操作或CI追踪。原本地797生产输入通过不能替代新工作树。

- 当前项目/core/架构：`python3 docs/evidence/custom-avatar/remote-integration-20261127/check_local.py` 内依次运行 `python3 scripts/check_project.py`、`python3 scripts/check_payment_restore_runtime.py`，分项退出0；日志 [project.log](project.log)、[restore.log](restore.log)，输入与返回码 [local-result.json](local-result.json)。后者保留原配置/气泡和头像恢复/损坏/容量/回滚与旧字段迁移suite，Android图像/SQLite/AtomicFile是明确替身。
- 当前底栏绘制/拖动/配色：`python3 docs/evidence/custom-avatar/remote-integration-20261127/check_draw_drag.py`，退出0；复用SHA256校验的离线依赖，原checker不改断言，日志 [draw-drag.log](draw-drag.log)。20会话绘制隔离与10000目标合并/20启停及32色类别组合通过，不是ART像素或性能测量。
- 全量SDK/Compose：`PYTHONUNBUFFERED=1 python3 docs/evidence/custom-avatar/remote-integration-20261127/sdk/run_integrated_sdk.py`，wrapper/K2/Compose/javac均0。**801项生产源码**，80锁定依赖、55 AAR要求、0重复类、实际HomeBarContent字节码守卫；1368项生产/脚本/依赖前后无漂移，保留2138个class。见[分项结果](sdk/compile/result.json)、[完整输入核对](sdk/verification.json)、[命令](sdk/commands.json)。
- 真实Compose生命周期：同runner在全量成功后明确传同次SDK/输入/依赖给原 `check_home_bar_compose_mount.py`，退出0，20次重挂、双session、非合作引擎清理计费和原生外层draw守卫通过；见[日志](sdk/compose-mount.log)及[结果](sdk/compose-mount-result.json)。
- 头像/注册/底栏资源：`python3 docs/evidence/custom-avatar/remote-integration-20261127/check_runtime.py`，四分项编译/运行均0，1383项输入无漂移，见[结果](runtime-result.json)。头像真实生产安装器沿本次709项SDK输入复用，80次启停、安装失败/关闭恢复/容量/通知同步/桌面别名/菜单查询故障/迟到隔离均通过，见[头像日志](avatar.log)。新增五功能实际registry trace **20轮**通过，见[顺序日志](registration.log)；只替换installer主体为trace，未冒充五项真实绘制同开。底栏真实资源/owner/中央消费者/冷启动注册与STARTED层级恢复回归通过，见[日志](homebar-runtime.log)。

独立源码保存、远端修复保留、精确Hook及配置/预算隔离和拟提交文本审查见[INTEGRATION_AUDIT.md](INTEGRATION_AUDIT.md)。原36功能申报383352832B + 头像54525952B = 437878784B，上限438304768B（418MiB），余425984B（416KiB）；修改430/通用句柄1075/转交430/任务60/缓存条21795/租约47/after208。共享分区修改491/句柄1376，底栏仍18修改/136MiB预留，9项live设置与头像12项独立；本轮不额外扩额，也不把声明当实时安装数或RAM。

最终交付输入、链接、差异格式见[核对报告](verification.json)。提交树首次 `git diff --cached --check` 返回2，仅指出四份原生Smali摘录与原app审查末尾空行；读取末尾后仅收敛至一个结束换行，原证据正文、行号锚点、源码及测试断言未变，原字节保留在同步前备份。规范后重新核暂存SHA与格式。签名材料/凭据模式与二进制产物扫描见[拟提交扫描](payload-scan.json)，启发式零命中不构成绝对无任何秘密保证。所有旧失败和中断证据保留，不把上一版结果冒认为当前树通过。

## 实机边界

头像的真实PNG/页面与账号/六类表面/长按路由/通知与快捷方式/至少20次启停、两种同开顺序与至少60分钟内存/GC/CPU/线程/帧耗时待用户实机；底栏新增冷首显时延和故障窗口恢复同样待验收。远端记载的用户旧版闪烁修复确认不转记为本版整合成功。通知冷次允许显示原生头像，不延后重发；朋友圈通知偏好当前无独立生产者消费。完整AGP/Lint/R8未运行，不等待或下载CI产物。

## 提交交付

待本轮验证全部收口及输入复核后统一中文提交，普通push `HEAD:dev`；远端如再次变化将先审查，不强推。最终具体提交ID和远端同哈希/干净工作区以实际Git交付回执为准，不在提交前伪填成功。
