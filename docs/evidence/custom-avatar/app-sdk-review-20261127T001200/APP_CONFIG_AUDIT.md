# 自定义头像 app／core／config 独立复核

本记录仅覆盖被委派的设置、配置及完整 app／SettingsModel SDK/Compose 编译；不替代主代理的原生目标、运行时、资源总预算、Hook/JVM 回归及最终交付记录。参考目录 `/root/workspace/pl` 全程只读。未暂存、提交、推送，未运行 Gradle／APK、手机操作或 CI。

## 1. 基准与范围

- 审查开始：`dev`，HEAD `e4a3504b7043e61e09866227302656d56c9cab72`，现有自定义头像移植未提交。
- 主代理在审查期间安全快进至 `c373e2265fa01b87c26b9d8a24ed7d4e22e6a910`；本代理未执行 Git 写操作，全部原有未提交修改保留。
- 必需规范、授权源码、来源设置／存储／选择实现等25项审查输入 SHA256 见 [review-inputs.json](review-inputs.json)。来源仍以现行工作树而非历史摘要核查。
- 未修改 host/avatar、features/avatar、通用预算、运行时检查器／生成器或原主证据文档。

## 2. 确定缺陷与最小修复

[CustomAvatarPage.kt](../../../../app/src/main/java/com/nice/mm/ui/CustomAvatarPage.kt) 的自定义预览原 `DisposableEffect(model, reference)` 与 [SettingsModel.kt](../../../../app/src/main/java/com/nice/mm/SettingsModel.kt) 的共享预览工作队列不一致：联系人首次确认账户或切账号时，`clearContactAvatars()` 增加 `avatarGeneration` 并清队列，已有自定义预览回调因此失效；但原 effect 不因账户变化重启，仍显示的条目可一直保留占位。

依邻近 [PaymentContactAvatar.kt](../../../../app/src/main/java/com/nice/mm/ui/PaymentContactAvatar.kt) 的真实约定，仅给自定义预览 effect 增加 `model.paymentContactsAccount` key，并加一行解释注释。未改变图片、映射、开关或运行时行为。当前页面 SHA256：`e6c9027b655c557807c07048a2b59a64705c93f0803524097d4711b0dbc25341`。本次精确改动见 [preview-account-restart.patch](preview-account-restart.patch)。

证据包装器检查新旧两种预览都依赖账户 key，且生产账户变化仍使共享队列失效；这是源码级保护，不冒充 Compose 执行或 Android 真实切账号显示测试。

## 3. 其余源码核对结论（不等于实机通过）

1. 分类入口为「美化功能 → 头像扩展 → 自定义头像」；分类本身不注册功能或总开关。具体功能独立 ID 与默认 `false` 总开关；十个子偏好按来源默认 `true`。搜索／已开启列表指向同一具体路由，返回链和编码后的单项编辑标识一致。
2. 设置页继承 Nice `MaterialTheme`、`OutlinedCard`、`PaymentSwitchRow`；联系人单选页由外层路由分流为全高列表；已设置列表采用有限360dp视口。未重新设计页面。
3. [CustomFriendAvatarSettings.java](../../../../core/src/main/java/com/nice/mm/core/feature/CustomFriendAvatarSettings.java) 的12项设置全部 `INCLUDE`；规范映射按标识排序且唯一、128项拒绝溢出、不截断旧配置；严格引用限制为内容寻址 PNG。标识不作为文件路径，也不参与附件正则扫描。
4. [CustomAvatarMedia.java](../../../../runtime/src/main/java/com/nice/mm/runtime/config/CustomAvatarMedia.java) 保留来源的2次幂采样→中心正方形→PNG业务；工作线程、输入100MiB／PNG5MiB／1024方形边界、取消与独立临时资源清理已显式约束。
5. [ConfigStore.java](../../../../runtime/src/main/java/com/nice/mm/runtime/config/ConfigStore.java) 的单项更新锁内合并最新持久映射，不使用页面旧快照替换整表；新引用在写配置前校验。统一 ZIP 导出携带引用附件；ZIP 恢复验证引用全集、SHA256、PNG及尺寸后才发布，写配置失败回滚仅本次新发布附件。原始 bin 若引用附件缺失则拒绝，不把旧路径当完整可迁移备份。
6. [PaymentMediaStore.java](../../../../runtime/src/main/java/com/nice/mm/runtime/config/PaymentMediaStore.java) 仅解析头像映射值列以收集附件，避免不透明标识含 `nice-media:` 时引入伪附件。[PaymentBackupArchive.java](../../../../runtime/src/main/java/com/nice/mm/runtime/config/PaymentBackupArchive.java) 保留既有容量加头像最坏128×5MiB：206个／1344MiB流式磁盘及归档准入；本代理未修改额度，更不将它计为运行时RAM。
7. 既有 [AvatarRestoreChecks.java](../../../../scripts/fixtures/avatar_restore/AvatarRestoreChecks.java) 已覆盖清洁安装恢复、12字段、缺／多／坏／超限附件、最新映射合并、128／129、物理满额保留、取消／压缩失败和写配置失败回滚。该专属 fixture 本次只读；本代理没有把历史通过冒充本次执行，主代理负责统一回归。

## 4. 明确保留的边界

- 不可变媒体库沿既有策略保留历史替换文件；「128个当前映射」不代表可以无限次换图。物理206个或1344MiB满额会拒绝新发布并保留旧映射；没有在本次局部修复中擅自引入通用GC或删除其他功能附件。
- 朋友圈通知只是被保留的使用偏好，本功能不主动生成来源项目的独立朋友圈通知；页面已明确此能力边界。
- 首轮旧页面脚本仅使用 K2＋Compose 与 Java 符号输入，且编译失败；不能计为全 Java 编译。按主代理后续明确授权，最终改用现行完整入口，真实完成全部 app／SettingsModel／runtime Kotlin 的 K2＋Compose 编译，以及全部生产 Java 的 `javac`；主代理直接复用本轮输出执行头像 JVM，不再重复全量编译。
- 真实 PNG 解码器与文档授权／选图取消、窄屏／大字体／深浅色布局、首次账户确认及切账号预览、实际返回／长按跳转、通知及桌面快捷方式、宿主 ART／像素／R8、20次启停与至少60分钟同条件性能仍需最终统一验证或实机验收。

## 5. 编译与漂移证据读取方式

### 5.1 保留的失败与中断（不计通过）

1. [run_sdk_audit.py](run_sdk_audit.py) 原样执行 `python3 scripts/check_payment_page_sdk.py` 一次，**退出1**：旧 `/tmp/nice-compose-deps` 和 Gradle transform classpath 缺少快进底栏所需的新 Compose／MaterialSymbols／blur API，同时只有头像菜单 Kotlin 输入漂移。见 [完整日志](sdk-compose.log)、[返回码](sdk-compose.rc)、[阶段结果](result.json)；不能用这个旧依赖失败推断头像源码有缺陷。
2. 锁定依赖完整入口第一次在真实 SDK 前置检查**退出1**，没有启动编译：历史脚本所指 `/usr/lib/android-sdk/platforms/android-37.0/android.jar` 本机不存在。见 [前置检查日志](current-locked-compile.log) 和 [返回码](current-locked-compile.rc)。随后只读确认现行入口默认 `/tmp/nice-android37-sdk/android.jar` 存在，改用该实际文件，未修改生产源码。
3. 后续两次后台执行在用户继续时均已无 job／编译进程，且没有退出码、结果或任何生产 `.class` 输出；按**中断、退出码未知**保存，不伪造失败或成功返回码。见 [首次中断记录](interrupted-compile-20261127T0700.json)、[恢复说明](foreground-recovery-reason-20261127T0925.json)、[第二次中断日志](recovery-20261127T0700.log)及[实时命令](recovery-20261127T0700-commands.jsonl)。原因未确定，内核／cgroup证据不可用，不归因 OOM。因没有可复用生产输出，不能靠头像增量编译冒充完整通过。

### 5.2 最终前台完整检查：通过

- 时间：**2026-11-27 09:25:04～09:28:52（+08:00）**；HEAD 为 `c373e2265fa01b87c26b9d8a24ed7d4e22e6a910`。
- 命令：`PYTHONUNBUFFERED=1 python3 docs/evidence/custom-avatar/app-sdk-review-20261127T001200/foreground_compile_20261127T0925.py`。这是新证据包装器，调用已读取的 [compile_current_locked.py](compile_current_locked.py) 及现行 `scripts/check_home_bar_ui.py`；仅以已下载且逐项 SHA256 验证的锁替换联网依赖解析器，构建声明与基线比较仅排除版本号，**不跳过 AAR 要求、重复类或编译后调用目标守卫**。
- **外层命令0；K2／Compose 0；全部生产 javac 0**。真实 SDK37／官方 API102／Kotlin及Compose编译插件2.4.20，K2 `-Xmx1024m -no-stdlib -no-reflect -jvm-target 17`，javac `--release 17`；具体完整 argv、classpath、输入顺序见[精确命令清单](foreground-20261127T0925/commands.json)，不是只编头像页面或使用 SettingsModel 替身。
- 全部 **797个生产源码**参与编译；80个锁定依赖／55个AAR要求通过；重复类0；实际底栏字节码调用自身 `HomeBarContent`，零 `ComposeView.Content` 递归调用。见[完整日志](foreground-20261127T0925.log)、[外层返回码](foreground-20261127T0925.rc)、[K2／javac分项结果](foreground-20261127T0925/result.json)、[AAR要求](foreground-20261127T0925/android-requirements.json)及[底栏调用目标](foreground-20261127T0925/content-target.txt)。日志包含弃用等警告，不宣称零警告。
- **894项完整输入前后无漂移**，包含生产、构建声明、清单、验证脚本、SDK／API102及锁定依赖；生产文件集合也未变化。见[前清单](foreground-20261127T0925/all-inputs-before.json)、[后清单](foreground-20261127T0925/all-inputs-after.json)、[核验](foreground-20261127T0925/verification.json)。两清单 SHA256 相同：`0d1fb3abc5999341542d90256d74f3da7a9d3dc589326f0fb9ea627a00446e86`。
- 保留完整编译输出：`/tmp/nice-avatar-app-sdk-20261127T0925/sdk`。供主代理 `check_custom_avatar.py --reuse-sdk` 使用的709项 core／runtime／script-engine清单为 `/tmp/nice-avatar-app-sdk-20261127T0925/sdk-inputs.json`，SHA256 `1d5a6102c8de1abeedfc22a7d59132f2e3a77a97d7856653c8c49ff771a2d9d1`；实际编译依赖与复用说明见[reuse.json](foreground-20261127T0925/reuse.json)和[依赖锁](foreground-20261127T0925/dependencies.json)。797项是含app的全生产集合，709项是复用检查器所需的不含app子集，不能混同。
- 最终前台检查时生产已稳定，所以**无需执行头像增量脚本**；本目录此前准备的 `finalize_avatar_incremental.py` 未执行，不能算额外通过证据。主代理已收到输出及结果，后续项目／恢复／头像行为回归由主代理统一交付。
