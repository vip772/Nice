# 首页文字颜色本地交付（2026-11-26）

## 结论与顺序

固定源码清单①核查、②实现适配、③最终验证与正式记录 **3/3完成**；首页文字颜色本地开发交付闭环，允许开始下一大项“消息气泡”来源核查。**不是实机全部通过**，Android/R8、ART／真实显示和长期性能均待验收。本轮不暂存、不提交、不推送，不运行Gradle／本地APK，不操作手机，不追踪CI。

Nice dev HEAD `0d20f6b49872a2e24d86d4160b72675e6fdbddcf`；pl来源 dev `678d1bf887926c077eceacdd17f0989f3bd402dc`，只读工作区干净。Nice既有未提交代码保留、暂存区为空，最终差异格式通过；实际记录见 delivery-state.json。后续新功能变更不追写成此冻结快照已验证。

## 最终验证

命令均由 `python3 docs/evidence/home-text-color/check_driver.py run <name> ...` 串行登记；每条完整参数、用时、返回码和对应 `checks/final-*.log` 见 [final-checks.json](final-checks.json)。本轮 **12/12返回0**：

|名称|实际检查|返回码|
|---|---|---:|
|project|python3 scripts/check_project.py|0|
|home|python3 scripts/check_home_text_color.py --work /tmp/nice-home-text-color/final-graph；从当前工作树重编消息与文字图|0|
|home-monet|python3 scripts/check_home_text_color_monet.py --message-work /tmp/nice-home-text-color/final-graph --work /tmp/nice-home-text-color/final-monet|0|
|sdk|NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py|0|
|compose|python3 scripts/check_payment_page_sdk.py|0|
|home-extension|python3 scripts/check_home_extension.py|0|
|source|python3 scripts/check_home_text_color_source.py --output docs/evidence/home-text-color/source-diff.json|0|
|monet|python3 scripts/check_monet.py|0|
|immersive|NICE_CHAT_WORK=/tmp/nice-home-text-color/final-immersive python3 scripts/check_immersive_first_chat.py|0|
|sharing|python3 scripts/check_monet_tab_sharing.py --work /tmp/nice-home-text-color/final-immersive|0|
|home-side|python3 scripts/check_home_side.py|0|
|budget|python3 /tmp/nice-home-text-color/budget-report.py；生成器原文保留为budget-report.txt|0|

`freeze`与`verify`均成功，1344项生产／验证／资源输入SHA256一致：[final-input-check.json](final-input-check.json)。随后仅新增Markdown／JSON／txt记录及历史日志归档，未修改已验证源码。文档清单首次固定写错检查总数11导致整理脚本断言失败，实际12项均为0；纠正清单数，无生产／测试断言修改，说明保留于historical/documentation-count-note.txt。

检查采用真实生产管理器、安装器、渲染器及明确Android／宿主／API102 Chain替身。33方法来源等价不代表整类逐字相同；签名验证不代表ART已安装；SDK/Compose不代表Android/R8。共享同行回调替身与真实renderer分别说明于[REVIEW](REVIEW.md)。

## 完成范围、文件与预算

[功能说明](../../HOME_TEXT_COLOR.md)、[完整审查](REVIEW.md)、[修改文件清单](delivery-files.json)、[预算](budget.json)、[来源差异](source-diff.json)。

- 新增配置定义／设置页／安装器、homecolor生产代码与专项夹具；同步定义、运行时绑定、分组页／入口、共享目标顺序、目录检查及check_project。
- GradientEditor新增可选恢复默认回调，旧消费者默认行为不变；分组显示名已改为“文本颜色与气泡”，路由不变，未在此阶段加入气泡。
- 本功能7修改／11通用／2转交／2after、0工作任务／0租约、1条4MiB延迟清理缓存；全局申报102334464→106528768 B，上限98→102 MiB，保留425984 B余量；既有功能额度不削减。准入权重不是RAM实测。
- 历史边界／Monet替身失败及修正后的阶段性通过日志均归档historical，不删除、不当作本轮成功依据。

## 用户统一实机待验收（本轮未操作）

目的：核查原生ART签名／字段访问、真实显示与多功能独立性。操作由用户执行，尚不要求每小项装包测试；可待后续气泡整合后统一测试。风险：新Hook或私有字段在设备可能不支持，失败应显示失败状态并回滚；先备份配置，出现异常关闭该功能，清债未完成时不反复重开。

1. 微信3180冷启动，单开首页文字颜色，确认运行日志安装状态而非仅配置开启；微信／通讯录／发现／我及固定通讯录项标题副标题，排除时间／角标／分区项。
2. 标题与副标题单色、不同双色、相同双色、浅／深主题；编辑器恢复默认、恢复微信原色，启用时改配置即接管既有可见列表。关闭恢复且微信后续原生色不被旧代覆盖。
3. 首页颜色与消息文字、莫奈、首页扩展、四页沉浸分别单开／同开、交换开启和关闭顺序，至少20轮；切前后台、切账号、重进页面不残留，不影响其他功能。导出／导入三字段后设置及真实行为一致。
4. 同设备／宿主版本／刷新率／温度／操作条件，记录关闭、单开、关联同开及反复启停下至少60分钟内存趋势、线程／队列、CPU、分配／GC、滚动／转场帧耗时和长帧；若回退修复复测，不能用本地通过替代此数据。

尚无上述新版实机验收记录，无零掉帧或内存收益结论。