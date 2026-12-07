# 复验入口及证据边界

本目录保存2026-12-07实际执行结果。依赖当前机器的 JDK17、Android SDK、官方 API102、Kotlin／Compose 编译器及脚本所列AAR/JAR、3180留存DEX和解码资源；路径不存在时先补齐合法输入，不以空目录或测试替身替代真实SDK编译。

不运行 Gradle、不构建本地 APK、不操作微信、不跟踪／下载 CI产物。下列均为代码和本地回归，不是 ART／真实显示／触摸／长期性能验收。

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
export PATH="$JAVA_HOME/bin:$PATH"
# W为新建的仓库外目录，避免覆盖原回执。
NICE_SDK_OUTPUT="$W/sdk" python3 scripts/check_payment_page_sdk.py
python3 scripts/check_floating_header.py --sdk "$W/sdk/runtime" --work "$W/header" --case all
python3 scripts/check_monet.py --gallery
python3 scripts/check_project.py
```

最终实际运行使用 `/tmp/nice-notice-player-20261207/sdk-release-final`；三项最终命令、环境、返回码、耗时及日志路径在 `checks/*-result.json`，业务输入前后清单在 `identity/`。项目检查包含Monet全套与新增gallery，播放器最终证据是项目日志中的216断言PASS。全量生产编译1006输入与外层1880采样输入是不同集合，不相加、不把1880称为编译生产数量。

## 旧码对照

不要改写当前生产源码来执行负例，先从固定基准提取到仓库外：

```sh
git show df59d64b10eb24b35b4a3385558ee028c06022d4:runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingChatHeader.kt > "$W/FloatingChatHeader-old.kt"
python3 scripts/check_floating_header.py --sdk "$W/sdk/runtime" --header-source "$W/FloatingChatHeader-old.kt" --work "$W/header-old" --case pinned-shell
python3 scripts/check_monet.py --gallery --production-revision df59d64b10eb24b35b4a3385558ee028c06022d4
```

两条均预期退出1并命中相应业务AssertionError，编译或依赖失败不构成有效负例。原首次负例是在生产未改时直接运行，命令和当时生产说明保留在 `controls/*-result.json`，不是冒充后来用了revision参数。

最后一个补丁的精确控制为 `controls/header-before-claim-watch.kt.txt`，复制至新目录后传 `--header-source` 跑 `--case pinned-shell`，预期命中背景观察租约断言；它包含其他已修正行为，仅缺Recycler的 `background = true`，不能把它当完整旧版。当前完整回归不传 `--header-source`。

`reproduce/run_final.py.txt` 是原执行器存档，含旧目录路径和“回执存在就拒绝覆盖”；需要复用时改到全新的W，不盲目重跑原目录。BudgetDump复制为仓库外 `BudgetDump.java`，用最终SDK runtime作classpath，JDK17编译／运行；预算定义相对基准未改，实际命令见 `checks/budget-result.json`。

## 原生证据

- DexSQL命令见 `native/native-*-result.json`；真实CLI是 `/root/.local/share/dexsql/v0.1.1/dexsql`。JADX命令见 `native/jadx-results.json`；Smali五条命令见 `native/smali-results.json`。`PinnedConvert.java.excerpt.txt`补上下文，置顶布局返回值另有已成功的精确Smali，不以“JADX进程退出0”替代失败方法的语义查证。
- `native/native-origin-result.json`登记 APK路径／大小、与APK条目对应的留存DEX大小／CRC和四条aapt2直接XML命令。XML内容与警告分流，全部XML命令实际退出0，警告stderr原件在固定备份，不复制无关SVG警告数百行到产品文档。
- `native/decoded/` 是留存解码树的必要布局／Drawable，`native-public-subset.json`给关键ID；s3/s4/xr/xq两份解码树结构等价而非字节相同，见 `decoded-equivalence.json`。APK直接XML负责交叉核对关键层级与数字资源引用。
- Android `Outline` 合同参考：<https://android.googlesource.com/platform/frameworks/base/+/android-16.0.0_r1/graphics/java/android/graphics/Outline.java>。归档文件保留原许可头；仅用于核对 `setEmpty/setRoundRect`不会重置alpha，不冒充用户设备已运行的框架源码。
- WeKii参考精确版本和“借鉴但不照抄”的差异见 [审查](REVIEW.md#wekii-参考范围)，来源只读文件在仓库外固定备份，不进入生产源码。

## 失败与归档格式

`failures/`保留旧SQL调用错误、Outline恢复的真实中间失败、JDK21警告阻断及手工classpath失败；不能当最终通过或旧业务负例。JDK17最终项目退出0，未删除业务断言或修改该Handler替身。

原始工具输出可能带行末空白／空白尾行；提交时仅对归档文本做 Git whitespace规范化，原始字节另保存在固定备份 `raw/`，命令／返回码／业务内容不变。`.java.txt/.kt.txt/.smali.txt`只作为证据，不作为产品源码或构建输入。

发布回执在 `/storage/emulated/0/1-Nice备份/notice-player-20261207/git-close.json`，用于记录实际提交SHA、push退出码、远端同SHA和工作区状态，避免在待提交内容中预写无法自证的自身提交号。
