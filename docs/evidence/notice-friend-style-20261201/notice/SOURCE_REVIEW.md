# 群公告样式源码核对

日期：2026-12-01。范围仅限群公告及其已有悬浮标题承载链；好友直达由独立代理处理。

## 原生身份与入口

微信 8.0.78（3180）本地保留资源确认：

- `res/layout/xq.xml`、`res/layout/xr.xml` 均以 `LinearLayout @id/bkd` 为公告根，含 `WeImageView @id/ln` 与 `TextView @id/ll`。图源为 `@raw/icons_filled_notify`，原生黄色为 `#FFFFBB00`。
- 对应 ID 分别为 `0x7f0a0f6a`、`0x7f0a021c`、`0x7f0a021a`。修复同时要求根身份及图标／文本类型，不按全部黄色或全部普通挂件推断。
- `xq` 根底色 `@color/a07 → BW_93 → #EDEDED`，内层 `@drawable/b75` 的填充为 `@color/b → #FFF7F7F7`，另有底部分隔线；`xr` 根背景 `@drawable/bce` 为白色圆角形状。资源层次核对不代表已验收真实合成像素。
- 流内路径是 `ss → p2p/t6 → g7j`；另一条路径为 `p2f/s5 → ChatTipsBarGroup → s3`，包含 `hyi` 内容体、`m98` 列表、`ow1` dim、`ovv` 占位及 `ovt` 阴影层。
- 保留的 `ChatTipsBarGroup.smali` 声明其父类是 `FrameLayout`；专项替身按此声明，不把它当作 `RelativeLayout` 内容体。

完整接线仍使用原配置／FeatureRegistry → FloatingHeaderInstaller → worker 解析 FloatingHeaderTargets → FeatureContext 持有 FloatingChatHeader → 既有 Hook／布局与一次性 pre-draw → 样式及 mutation ledger 恢复。没有新增 Hook、开关、线程、轮询或延时重刷。

## 已修复的源码缺口

1. 原浅色普通挂件规则只接受严格白色／F7F7F7 ColorDrawable，公告 EDEDED 没有与主标题相同的中性表面映射。现仅对精确公告读取 logical 原始实色，按 Nice 或已启用的 Monet surfaces 映射，保存原始色角色并保留 alpha；语义黄色不归一化。
2. 透明公告原先仍由平台 elevation 产生内侧灰影。现复用已存在的 FloatingFooterShadow，只画圆角矩形外部；平台 outline alpha 置 0，同时保留圆角裁剪、elevation、Z 与原生内容／点击身份。
3. 深色模式下，Tips group 和 hyi 以及仅公告 body 持有透明交接的已验证线性壳，可能在后续路径重新盖实色。精确公告透明路径现在显式保持透明，普通挂件的 applyCardStyle 规则保持。
4. 公告隐藏、行消失、宿主迁移或透明交接结束时，既有 reconciliation 事件会退役对应阴影并恢复平台 projection。移除失败继续保留隐藏的 retiring 槽与清理责任。

一体标题、分体标题、公告及清理失败债继续共用原有 32 个 visual 槽。透明公告先预留槽，再改填充／轮廓；动画高度更新直接复用身份相同的已准入槽，避免每帧进入 reserve 的快照扫描。没有调整预算声明、全局上限或版本号。

## 本地验证的解释边界

专项重新编译当前 core／floating 生产，再通过真实安装器与 FeatureContext 创建生产 owner。Android 绘制／宿主方法体是明确的 JVM 替身，不是 ART 或实机像素测试。静态原生资源身份检查与行为测试互相补充，不能据此唯一认定用户截图发灰的全部设备原因。

首次公告执行中，生产 K2 与 javac 已通过，随后因原有最小 `ViewParent` 替身缺少真实 Android 的 `getParent()` 方法而失败。仅在本专项补齐该平台接口后，同一已编译生产的三个公告行为组通过。原失败日志保留，不能把接口初始化失败当作生产缺陷或旧码负对照。

真实旧码对照从旧版已有的 `applyTipsBarCardStyle` 进入，先断言透明公告的平台 outline alpha 为 0；该断言位于所有新增 helper 和槽字段访问之前。

## 最终本地结果

- 真实 `8c155223580112c1f6e41b4ad9673e21436e9885` 的 `FloatingChatHeader.kt` 负对照退出 1，精准停在 `Transparent verified announcement suppresses the native Tips-group platform shadow`；没有缺少新增方法或字段的初始化错误。见[旧码日志](old-control.log)。
- 最终运行 `python3 scripts/check_floating_header.py --sdk /tmp/nice-friend-direct-136-final-sdk --work /tmp/nice-notice-header-all-final-20261201a --case all` 退出 0。22 条行为 PASS 与最终汇总 PASS 覆盖原有一体／分体及新增三组公告行为；这是新输出目录中的完整生产／平台替身编译，未沿用修补接口的首次输出。见[完整日志](final-all.log)。
- 145 项源码输入在测试前后完全一致，归档时再次核对仍无漂移；另记录 7 项原生资源指纹。该专项的真实 Android 36／API102 签名与所给 final SDK 生产依赖共同参与编译，不冒称本脚本做了完整 SDK37／Compose 验证；后者由主代理另录。见[输入指纹](final-input-sha256.json)和[结构化结果](results.json)。
- 最终生产 SHA256：`FloatingChatHeader.kt` 为 `810a3eb778bd001c372413679e271a0af2ec556450749229dac4ca5a2902abb7`，`HeaderVisuals.kt` 为 `f5744cf2a562f7544935ad7df6a373ee6000bc4afdb4de7224011ca755c18c63`。
- 最初缺少平台接口方法的失败及同一生产产物修复替身后的重放，分别保留为[首次夹具失败](initial-fixture-failure.log)和[接口修复重放](interface-repair-replay.log)。归档脚本首次仅统计 `PASS `，漏算 `PASS60` 等现有格式并在复制前退出；修正为行首 `PASS` 统计后归档成功，未因此重跑编译或测试。

最终 scoped `git diff --check` 通过，K2 编译窗口已释放。好友直达、全项目验证及统一 Git 交付由主代理负责，本代理未暂存、提交、推送或访问远端。

实机仍需验收公告首显和浅深模式／Monet／沉浸组合、真实展开折叠、触摸导航及长期性能；未运行 Gradle／APK，未操作手机，未查询 CI。