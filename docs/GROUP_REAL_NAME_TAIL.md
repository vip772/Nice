# 群聊实名尾字

> **用户实机验收更新（2026-12-02）：** 用户在 `9a6fe1998fe71b3d233f631b14337c94f79030e0` 推送后明确反馈“实机验收成功”，实名尾字基本功能记为已验收。未附量化性能或 Android/R8 结果，这些项目保持未验证；以下本地检查与原待验收说明保留为提交时快照。

> **提交时状态：源码适配与本地验证完成，实机待验收。** 当前全新 SDK/API102 注册依赖图 486 Java + 312 Kotlin 编译通过，smoke 7 项、真实 installer／Pat 与共存矩阵 2,252 项通过；七类生命周期故障 59 项、18 项统一备份恢复 69 项亦通过。最终全量 Android SDK/API102/Compose 编译通过，900 项输入无漂移、80 个依赖、0 重复类；共享聊天昵称／转账查询适配器回归 1,975 项通过。项目聚合检查退出 0（实名核心 3,929 项；缓存声明 577,798,144／577,830,912 B，余 32 KiB）。资料页共存仅执行安装器持有的固定 native query 回退；provider／header UI、DEX 成功定位、Android/R8、ART／真实数据库网络与像素／触摸和长期性能未验证。

“实名尾字”是群聊昵称行的独立功能：仅在群聊成员资料查询得到有效实名后，将实名尾字及可选的性别、地区显示在昵称后。群聊功能使用独立 ID `real_name_tail` 和 route `group-real-name-tail`；与「黑科技 → 资料页扩展 → 显示实名尾字」的开关、查询状态、缓存和生命周期分别归属。

## 设置

| 设置 | 默认值 | 说明 |
|---|---:|---|
| 启用 | 关 | 独立功能激活开关 |
| 消息触发查询 | 开 | 收到非自己发送的群聊消息时允许补查 |
| 可见成员查询 | 开 | 聊天中可见且尚无缓存的群成员允许补查 |
| 使用全局前缀 | 关 | 开启后以配置前缀和实名最后一个 UTF-16 单位组成显示尾字；空前缀仍使用原尾字 |
| 显示性别 | 关 | 有实名尾字时追加自定义性别文案；空文案不显示 |
| 显示地区 | 关 | 有实名尾字时追加联系人地区；没有地区则省略 |
| 全局前缀 | 空，最多 8 字符 | 草稿，随“保存设置”写入 |
| 男／女／未知性别文案 | “男”／“女”／空，各最多 12 字符 | 草稿；未知文案留空时不显示 |
| 尾字／括号／性别／地区颜色 | 空 | 空值表示沿用昵称原色；支持至多双色渐变 |
| 尾字／括号／性别／地区字重 | 400 | 100–900、每 100 一档 |

18 项均进入统一配置／备份 schema。六个开关即时保存；前缀、三种文案、四种颜色和四种字重作为草稿，通过页面底部“保存设置”一次提交。颜色编辑器的主题色只作预览，未改动预览或恢复默认仍保存空值。真实宿主在导出、清除、导入后的行为一致性仍待端到端验收。

## 页面与运行时

入口位于「功能 → 群聊功能 → 实名尾字」；搜索和已开启目录复用 FeatureCatalog route，直达经现有 ROUTE → NiceApp 链路。群员头衔保持群聊分类首卡。设置页复用 Nice Material3 主题、共享 Page 单一滚动、PaymentSwitchRow、PaymentChoiceRow 与 GradientEditor。

[RuntimeFeatures](../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java)已绑定真实 [GroupRealNameTailFeature](../runtime/src/main/java/com/nice/mm/runtime/features/realtail/GroupRealNameTailFeature.kt)，通过 FeatureContext 管理独立服务、能力租约、Hook、缓存账本和清理责任。当前支持微信主进程 native version 3180。收到成功入库的群消息后，按来源规则从原始 PB 的正文前缀／from／XML 解析 sender；存储正文缺少 sender 时也能使用原始载荷。这里的来源规则保留与本地替身验证，不等于本轮重新证明微信全部消息格式。可见成员另经昵称绑定入口补查，查询结果只消费自己持有 scene 的 `r.f` 字段。

昵称行与群员头衔通过受管理的共享表面合成。关闭一侧保留另一侧贡献，最后一个 owner 退出后比较恢复原生文本、span、显示门禁和 movement 属性。无有效实名时不单独显示性别／地区；原生匿名占位昵称不追加身份信息。完整装饰超出 1024 字符在持有样式副本前拒绝。

来源还通过独立 Pat 显示模板事件触发消息观察。**独立 Pat before Hook 已接入；与 AddMsg 成功结果订阅互不替代。它在原生模板方法调用前取第二参数 room，并从 `cc5.d/e/f/g/i` 读取来源身份与时间；正时间戳按秒／毫秒阈值规范化，时间差 ±300,000 ms 内可处理。群聊、成员 ID 与当前账号门禁均在调度前执行；去重状态受限于 128 项／128 KiB，关闭时清空。** native 3180 的 Pat 调用者与同一 `q0` 入库事件的对应关系仍未核实。

## 资源与验证边界

本功能声明 1 个 6 MiB 账本；Pat 去重表最多占用其中 128 KiB，不额外申请全局缓存额度。当前全局声明为 577,798,144 B、上限 577,830,912 B，余 32 KiB；这些是准入权重，不能当作设备 RAM。统一 `RuntimeServices taskSlots` 为 0；专用串行工作池的 1 个槽、32 个合并工作项、132 个普通主回调与 4 个清理主回调另行计费，实际退出前不提前释放。

此前服务切片 SDK/API102 定向编译（122 Java + 12 Kotlin）、真实 rows/span 与完整装饰拒绝检查及公共资源回归均有单独历史证据。当前最新安装命令 `NICE_REALTAIL_WORK=/tmp/nice-realtail-pat-final3-20261202 python3 scripts/check_real_name_tail.py --installation` 退出 0：全新编译 486 Java + 312 Kotlin 的真实注册依赖图（不含 app／Compose、未复用 SDK），smoke 7 项、安装矩阵 2,252 项。头衔／尾字每开启顺序 20 轮，共 40 轮；资料页／尾字每开启顺序 10 轮，共 20 轮，覆盖响应身份、双向关闭／重装与最终释放。另含 Pat before-Hook、缓存消息刷新。历史 r2f 的 2,042 项和复用 SDK 检查仍保留为旧阶段，不与本次新编译合并计数。

资料页共存矩阵从真实安装器持有的 `ProfileRealNameQuery` 发起查询，只执行固定 native 回退及共享 `i.H` 响应分发；未验证 provider 缓存／保存、header UI 或 DEX 成功定位。r2、r2b、r2c、r2d、r2e 五次历史运行均在注册依赖图编译与 smoke 通过后因夹具断言退出 1，具体原因保留在[证据记录](evidence/real-name-tail/README.md)，不转记为生产缺陷。

最新全新安装验证之后，还针对真实服务执行七场景故障 runner（复用上述完整注册图、当前 core／边界／服务 overlay 重编）：`cancel`、`unhook`、`restoration`、`worker`、`account`、`database`、`capacity` 共 59 项，全部通过。涵盖取消／Hook 卸载债、主线程恢复投递／持久化／TextView 恢复故障、正在运行的数据库 worker、账户或数据库替换后的迟到响应隔离，以及 6 MiB cache partition 被占满后的拒绝与回收。真实 `ConfigStore`／`PaymentBackupArchive` 的 INCLUDE 导出、重置、恢复 18 项及恢复后的真实安装／查询／渲染共 69 项通过；损坏 ZIP 和超限输入拒绝并保留有效配置与落盘字节。历史中缓存成员重应用缺陷已由旧生产对照失败、新实现回归通过证实；当前修复复用既有刷新键，无新增 Hook／线程或预算。未执行的资料页 provider／header、DEX 成功定位及性别／地区预取分支仍需单独补证。Android/R8、ART、微信真实数据库／网络、像素／触摸和至少 60 分钟同条件性能均待验收；本轮未运行 Gradle／APK、手机操作或 CI 追踪。源码移植阶段基线为 `dev@8fe832c1172bde79f3cbe0c0aede49eb316925ae`。用户随后已明确授权统一中文提交推送并自行实机验证；本次保持版本 `1.0.136／145`，生产输入与最终通过的编译一致，Git 交付以实际提交和远端回执为准。

来源、精确目标、资源计算、失败记录、实际命令和未完成项见[证据记录](evidence/real-name-tail/README.md)；平台与 SDK 边界说明见[真实安装夹具说明](../scripts/fixtures/real_name_tail/installation/README.md)。
