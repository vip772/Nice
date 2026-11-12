# 1.0.42 资料页修复交付核对

版本为Nice1.0.42（51），基准为`dev`、`c73077857709b96e1ebcdc264014d9a9b5a2854b`。用户上一版实机仅微信ID成功，其余四项失败。本轮修复共享头部原生holder绑定、统一联系人与群身份、添加时间有效值回退、默认主题文字颜色，并保留修复前失败及原生依据。详细变更、Hook协作与限制见[REVIEW.md](REVIEW.md)。

源码修复清单①定位／原生核对和②生产修复／行为回归已完成2/3。③最终验证、文档与统一中文提交推送的闭环条件为：三组本地检查全部退出0、683个输入前后及交付前一致、日志哈希匹配、文档链接与差异检查通过、本记录所在中文提交成功推送、远端dev与本地HEAD同哈希、工作区干净。条件全部满足后计源码3/3；推送结果以实际Git记录为准，本文件不预填成功。可用`git log -1 --format='%H %s' -- docs/evidence/profile-extension/repair/DELIVERY.md`定位交付提交。

最终本轮三组检查见[checks.json](checks.json)，分别为资料专项、项目回归和SDK/Compose。683个输入见[inputs-before.json](inputs-before.json)／[inputs-after.json](inputs-after.json)，交付前核对见[precommit.json](precommit.json)。修复前失败见[before-regression.log](before-regression.log)，原始DEX／布局依据见[native-contract.json](native-contract.json)。原来的八组本地通过属于1.0.41，旧文档已加历史与本次故障说明。

本轮没有新增Hook目标、扩大资源额度或改动其他功能业务；pl参考仓库保持只读、HEAD和工作区未改。未运行Gradle或本地APK构建，不追踪CI。新版四项手机复测0/4，Android/R8、ART真实Hook／布局／数据库／网络及长期性能待验收，不能由源码3/3或本地3/3替代。复测步骤见[功能说明](../../../PROFILE_EXTENSION.md#集中实机验收)。
