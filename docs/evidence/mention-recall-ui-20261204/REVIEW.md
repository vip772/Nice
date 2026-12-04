# 艾特扩展与无视撤回设置页审查

## 现场与范围

- 用户授权：修改两页并在全部工作完成后统一中文提交、推送。
- 仓库：`/root/Nice`，`dev`，基准 `e41ce3e6637a2400e6aa80ae80ce8b63c7ec8cd2`。开始时工作区和暂存区干净；远端核查后 `origin/dev` 与基准一致（左右提交数 `0 0`）。
- 目标：条目复用Nice紧凑行；总开关关闭时隐藏下级；子开关各自控制编辑项；隐藏时保留所有设置及原业务。版本保持 `1.0.137（146）`。
- 不触及 runtime、core 生产实现、定义、配置 schema、Hook、线程、任务、缓存及资源申报。

## 变更

- 艾特扩展及无视撤回的开关统一用 `MonitorSwitchRow`，最小高度52dp；两页纵向间隔8dp。
- 艾特总开关关闭只留标题和总开关。艾特全体控制触发指令；高亮、提醒和头像开关控制对应颜色／位置编辑。位置选择改用既有 `PaymentChoiceRow`。
- 无视撤回总开关关闭只留标题和总开关；NOTICE关闭隐藏提示输入及占位符按钮，不改notice／marker现存默认true。
- 艾特页独占启用兼容默认行为的 `GradientEditor(compact = true)`，使用52dp共用操作行。其他色彩编辑器仍用原卡片入口，弹窗编辑、HSV／HEX、透明度、默认恢复与提交取消保持原实现。
- 高亮颜色使用原schema规定的两段；提醒和头像颜色仍为三段。无新增／删除配置，隐藏不触发配置写入。
- 原触发指令显式保存和忙碌禁用保留；撤回文本草稿、光标、外部更新、延迟保存、占位符插入与编辑器卸载flush保持不变。

## 完整链路与隔离

当前任务仅是 `SettingsModel` 驱动的 app Compose 页面调整。设置定义、备份和配置到 `FeatureRegistry`／原生安装器的生产链路没有修改。没有新增或替换Hook、runtime调用、资源适配器或安装策略；因此Hook同目标及跨功能执行顺序不变。艾特扩展与无视撤回依旧各持独立的原设置／配置；源码守卫与生产安装器回归覆盖原关联共享消息绑定和分别关闭，不声称本轮做了新设备兼容性证据。

## 预算审查

运行当前工作树编译后的 `FeatureDefinitions`／`FeatureResourcePlan` 快照；本轮没有生产资源声明变更。51项全局准入数据见 `budget.json`，所有资源类别总额差异均为0：修改目标453、句柄1211、转交475、观察32、任务142、缓存22455项／659456000 B、能力租约59、after242、scoped6。缓存上限659488768 B，余32768 B。Mention Extension与Anti Recall各自申报均沿用16修改、32句柄、32转交、8观察、4任务、64缓存项／1048576 B、4租约、2 scoped；after分别4和3。修改不改变任何预算、真实资源持有或准入容量。这些为准入声明，不是微信进程RAM或同时安装实测。

## 验证

七组工作树检查全部退出0，详见 `validation.json` 与相应日志：

1. `python3 scripts/check_project.py`：项目守卫、core全量编译和既有项目回归。
2. `python3 scripts/check_settings_editor_visibility.py`、`python3 scripts/check_settings_rows.py`：包括上一轮系统时间／改名合同及本轮总／子开关显隐、条目合同。
3. `python3 scripts/check_payment_page_sdk.py`：955项生产输入的Kotlin／Compose、SDK 36/API102定向编译；输入未变。
4. `python3 scripts/check_message_details.py`：艾特／撤回共享绑定及详情的生产安装器、双向开关、关闭顺序、配置重装、240轮重开和失败回滚JVM回归；证据日志明示DX/parser输入边界，均非实机。
5. `python3 scripts/check_group_rename_ui.py --classes-dir /tmp/nice-mention-recall-ui-20261204/sdk --output /tmp/nice-mention-recall-ui-20261204/rename-ui`：共享色彩消费者和Compose helper编译行为。
6. `python3 scripts/check_choice_ui.py`：现有设置下拉及艾特胶囊选择协议回归。
7. `git diff --check`：通过。

新增core检查覆盖艾特七开关全部128种组合及用户设置备份往返、高亮两色与不兼容数量拒绝；撤回四开关16种组合往返，并断言原NOTICE／NOTICE_MARKER默认开启和隐藏时通知模板、时间格式保留。

验证期间1776项相关源码／脚本／构建输入字节一致；SDK脚本自身确认955项编译输入未改变。

## 交付边界

页面源码与本地验证已完成。Compose结构守卫及SDK编译不验证实际dp测量、窄屏／大字体布局、点击命中和Android/R8；WeChat ART显示、配置热更新时机及长期内存／流畅度均待用户实机验收。本轮未运行Gradle、构建APK、操作微信或追踪CI。

已提交并推送：`41956169f8c3dc482d62b969337c3bc725d990a1`（`紧凑艾特与撤回设置条目`）。推送后 fetch 确认 `origin/dev` 同 SHA、左右提交数 0/0、工作区干净，差异检查通过；详情见 `git-close.json`。
