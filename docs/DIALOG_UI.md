# Nice 弹窗开发规范

**所有新功能、移植功能只要有 Nice 自有弹窗，必须使用这套样式。** 修改现有弹窗也遵循本规范。视觉基准是语音面板的 HiFi 调音窗，边框统一为纯色双层描边。统一外观，不统一业务流程。

## 选用组件

| 场景 | 应使用的实现 |
| --- | --- |
| 提示、确认、删除、文字／数值编辑、有限选项、颜色编辑 | [NiceAlertDialog](../app/src/main/java/com/nice/mm/ui/NiceDialog.kt)，用 `DialogPurpose` 区分用途。操作使用 `NiceDialogButton`；取消用 `secondary = true`，破坏性确认用 `danger = true` 并配 `DialogPurpose.Destructive`。不要直接另建 Material 3 `AlertDialog`。 |
| 多分区调节窗 | `NiceDialogFrame`、`NiceDialogHeader`、`NiceDialogSection`，参数调节复用 [NiceDialogSlider](../app/src/main/java/com/nice/mm/ui/NiceDialogSlider.kt)。参考 [HiFi](../app/src/main/java/com/nice/mm/VoiceHiFiPanel.kt)。 |
| 独立选择窗口、长列表、透明 Activity 中的面板、底部面板 | 已有窗口内使用 `NiceDialogSurface`，不再套第二层 Dialog。保留各自的宽高、位置、安全区、键盘与空白点击行为。列表留在有限高度内，搜索与底部操作可达。 |
| 设置下拉、锚定菜单和聊天即时选择 | 遵守[统一选择样式](CHOICE_UI.md)。设置复用 `PaymentChoiceRow`，锚定菜单用 `NiceDropdownMenu`。聊天即时选择复用 `CapsuleChoiceOverlay`，只给按钮加纯色轮廓和按压层次，不加卡片、标题或遮罩。切到成员选择面板才使用完整面板。 |
| 宿主内由 Nice 创建的原生界面 | 使用 [NiceDialogStyle](../runtime/src/main/java/com/nice/mm/runtime/host/ui/NiceDialogStyle.java)：在固定容器上用 `panel(view, surface)`，操作按钮用 `pill(view, fill)`，平台 `AlertDialog` 在显示后由创建方调用 `alert(dialog)`。只处理自有 View 或窗口，保留主题配对与原操作回调。runtime 不依赖 app、Compose 或 Material 3。 |

## 视觉与交互

- 标准弹窗：28 dp 圆角，2 dp 纯色外沿、1 dp 纯色内切边，柔和投影。**每一圈颜色、透明度、粗细一致，外沿、内切边、分区、按钮、滑块均不得用渐变描边。** 两圈可取不同的固定色。深浅色和莫奈使用 Nice 主题角色，取色后每圈仍是单一颜色。
- 保留背景材质、图标与按钮表面高光、内凹调节区、阴影和按压反馈。颜色预览、业务内容和轨道填充可渐变，不可拿背景渐变冒充边框。小菜单、孤立胶囊和指纹确认保留原形态，不强套大窗口。
- 标题图标贴合操作含义，危险操作同时使用明确文案和警示色。一般操作触控区至少 48 dp。调参用圆形滑块和连续轨道，保留业务单位、取值范围、精度、禁用态及无障碍说明。播放进度、波形和图像对比保留专用手势。
- `NiceAlertDialog` 自动管理滚动，`text` 中不要再放无界的纵向滚动或懒列表。自定义调节窗使用 `NiceDialogFrame(onDismissRequest) { body -> … }`，仅把 `body` 修饰符传给标题与操作区之间的正文容器。常规高度只滚动正文；短窗口滚动整个对话框，长按钮文案允许换行。大列表独立测量，不能让键盘遮挡确认操作。
- 组件只负责呈现，不代持 Activity、业务回调、配置、任务或跨窗口状态。保留取消、返回、外点、关闭、忙碌、重试、校验、即时写入或草稿确认的原语义。关闭后释放资源，迟到回调不得影响重开窗口。不得为外观增加宿主拦截、常驻监听、无限动画或额外缓存。
- 不改微信或 Android 自有窗口、系统权限框、文件选择器，也不接管第三方插件自行创建、仅登记清理的窗口。

## 新功能验收

1. 记录弹窗入口、窗口归属、复用组件和保存／取消语义；检查分区和边框都没有渐变描边。新控件确有不同布局需求时扩展公共样式，不复制 HiFi 的业务状态。
2. 用当前工作树执行 SDK/Compose 编译、`python3 scripts/check_project.py` 和受影响功能的回归；涉及选择时执行 `python3 scripts/check_choice_ui.py`。分别报告静态检查、离线模型与实机结果。
3. 实机检查浅色、深色和莫奈，窄屏、横屏、分屏、大字号、键盘、滚动与操作区；检查禁用、返回、外点、取消重开、重复提交和关闭。危险操作可只观察并取消，不用真实删除或发送验证外观。
