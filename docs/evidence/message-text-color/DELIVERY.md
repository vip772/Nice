# 消息文本颜色：整合与交付

## 授权与范围

按用户最新要求，完成移植后安全同步远端、适配并统一中文提交推送。此前“不提交推送”仅为历史阶段约束。本次不运行 Gradle／本地 APK，不操作手机，不查询 CI。

本次版本 **Nice 1.0.120（129）**。入口：功能区 → 聊天功能 → 文本颜色 → 消息文本颜色。分类没有总开关，消息颜色独立默认关闭；五项配置纳入统一备份。

## 同步及恢复证据

- 原开发基准 `f24d2791738c30014ac36538f7479c5803cd3941`。
- fetch 获取远端 `45aa8200357ab6a23fa3d103b9c230b64e6286ad`，包含输入框参数恢复、圆角阴影与首色修复。
- 固定备份 `/storage/emulated/0/1-Nice备份/message-text-color-final/remote-integration/`，91个修改／新增文件逐文件SHA-256校验。
- 前次stash在保存后、清理工作区前被终端超时打断。本次先验证归档及stash全部91文件均匹配，才对16个精确已备份的tracked路径完成清理；未删除用户数据，未丢弃stash。
- `merge --ff-only origin/dev` 后 `stash apply b7f5ed7271ca5810d8352a5f7d0024c8591f9ed6` 退出0。仅 FeatureDefinitions、MonetServices、check_monet 三文件因远端自动合并而哈希改变，其余保存文件全部匹配；无未解决冲突。
- 远端输入框16会话槽／16通用／3转交保留，原有palette和恢复逻辑未回退；本地变更相对远端的Monet差异仅前景交接两个方法。
- 详情见 `integration.json`／`integration.log`，stash和外部归档均保留。

## 最终验证

本轮唯一有效的最终批次为 `integrated/results.json` 及对应日志、`inputs-before.json`、`inputs-after.json`。单实例文件锁防止并行覆盖，路径已存在即拒绝重跑；不覆盖历史失败。

最终本地验证已完成：10组主批次＋3组远端消费者回归全部退出0，1312项非文档输入在两批前后相同；交付前逐项再次核对仍一致。完整命令、用时、退出码及文件清单见 `final-audit.json`、`FILES.txt`。已再次fetch确认origin/dev仍为45aa820；审查快照为提交前4/5；本记录随唯一中文功能提交统一交付，推送与远端同哈希凭据另保存在固定备份目录 delivery/git-receipt.json，避免文档写入自身提交哈希。

| 检查 | 退出码 |
| --- | ---: |
| project | 0 |
| runtime-sdk | 0 |
| page-sdk | 0 |
| messages | 0 |
| textcolor | 0 |
| monet | 0 |
| host-status | 0 |
| coexistence | 0 |
| plugin-script | 0 |
| plugin-services | 0 |
| floating-runtime | 0 |
| floating-install | 0 |
| recovery-signals | 0 |

前一轮 `pre-integration` 在host-status缺夹具失败后被误重复启动，造成中断和记录覆盖；其目录不能作为完整同树最终批次。旧六组通过和 `preflight-extra` 四项通过仅是各自时点证据。缺失的两项既有服务接口只补到测试边界，未修改HostRuntime生产逻辑；原失败保存在 `host-status-missing-fixtures.log`。本次最终批次重新验证所有10组，不复用旧退出码。

## 资源与业务边界

新增缓存权重2MiB；声明总量102334464字节，全局防误配上限96→98MiB（102760448），余额425984。远端变更未增加缓存字节，最终以 `integrated/budget-report.txt` 为准。未缩减现有功能能力，没有新增独占修改目标或线程。资源布局估算与原始shader／ClassLoader共享图的非实测边界见 [REVIEW](REVIEW.md)。

原模型仅包名不同，触发仍为 full-bind 成功回调。当前talker备用来自Activity，而非复制旧项目共享currentTalker；嵌入会话同时缺消息talker的场景未证明完全等价。扫描／状态超限明确拒绝本次写色，不驱逐恢复义务。不能宣称任意微信变体逐像素完全等价。

莫奈端点与颜色renderer分别使用真实生产逻辑做本地回归；并非完整跨图联合ART／像素验收，不将本轮移植当作历史Monet掉色问题的新实机修复证明。

## 实机与构建待验收

- Android／R8、ART目标安装、实际文字／span／Neat显示及关闭恢复。
- 搜索、浮窗、普通／群聊、语音／引用／笔记／通话／聊天记录；与莫奈、消息详情、艾特、快捷引用双向启停。
- 设置及备份导入后的宿主实际行为，横竖屏／大字体和会话／账户变化。
- 同设备／版本／刷新率，关闭／单开／关联同开和反复启停，至少60分钟内存／GC、帧耗时与滚动转场流畅度。

没有实测就不承诺零掉帧、长期内存收益或全部实机验收完成。提交推送凭据以本节最终Git核对为准。