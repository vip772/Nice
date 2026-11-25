# 整合差异只读复核

基准：`b85247ddde6115c3dbfb9e0fb3e8a2de631389b8`。复核对象为本轮完整生产／测试差异及远端保留链；复核未修改文件、未启动测试、未干预原有验证进程。

结论：未发现本次待提交生产／测试差异中阻碍提交的实际问题。最终提交门禁仍由[整合验证](completion-summary.json)的实际结果决定；首次 KXML 环境依赖失败保留在[原汇总](summary.json)，本复核不将其记为生产源码回归，也不据此宣称七组通过。

- [分体标题栏](../../../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingChatHeader.kt)仅在已识别左段匹配精确 `0x7f0a6ec8` TextView 并管理 alpha；不写未读 text/visibility、原生 j.s/u、父返回点击或多选字段。背景 claim 先交接后采样，既有刷新按当前莫奈只读快照映射原生基线；切换、脱离及关闭按已有 mutation ledger 比较恢复，并保护不同值后写。原有监听／重绑所有权、回调代际及 32 根／512 视图边界保持。
- [生产策略](../../../../../runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetColorPolicy.java)仅将原 map 分类提取为 role，alpha 位运算等价；[模块主题](../../../../../runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetUiTheme.java)复用同分类和只读 wire，不持有 Context、不创建任务或缓存。回归含独立角色期望，避免只比较同一错误分类器。
- [标题夹具](../../../../../scripts/fixtures/floating_header/FloatingHeaderSeparatedChecks.java)覆盖 20 轮单叶隔离、迟到 text/visibility、分体／一体／重入／关闭后写保护及 40 次浅深返场和实际 onDraw 输入。[莫奈夹具](../../../../../scripts/fixtures/monet/MonetUiThemeChecks.java)覆盖 96,768 配色／门控／alpha 组合及传输快照。原生恢复代理和绘制／Android 替身边界明确，不计作真实 ART 或像素结果。
- 独立重核[保留清单](preservation.json)：52 个远端路径与工作树及基准 Git 对象一致，7 个本地生产／验证路径与整合前备份一致。时间样式仍只对已审查 item 绑定目标处理 timeTV 文本／可见性；本次不改消息共享适配器，也不写消息时间或内容。
- 独立重算[预算](budget.json)：32 功能，393 modify／1006 handles／408 owned／32 observe／204 after／4 scoped／58 task／41 租约／21755 entries／100237312 B；全局上限 100663296 B，余 425984 B。本地修复申报增量为 0，未新增 Hook、线程、任务、监听器、轮询或常驻缓存。每既有分体状态增加一个原树 TextView 引用及 float，使用原 ledger alpha 槽。申报不等于实测 RAM。

边界：直接关闭的不同值 alpha 后写保护已有 JVM 回归；已查微信3180的 j／fg／a1 链未发现 alpha 写入或单独替换 osp 的证据，不将此静态负结果当作运行时永无动画／替换的保证。Android/R8、真实 ART、多选／返场像素和触摸及至少60分钟性能仍待实机。
