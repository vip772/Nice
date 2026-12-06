# 复验入口与依赖边界

本目录为2026-12-06至07任务的实际输出；时间及原路径保留，不保证另一设备有相同SDK、微信DEX或编译器缓存。不要为复验运行Gradle、构建APK、操作微信或获取CI产物。

依赖为JDK17、现有Android SDK/API102、Kotlin/Compose编译器与脚本所需AAR/JAR，具体以各脚本及checks中的实际命令为准。SDK复用必须验证生产输入一致；不将旧目录存在视为当前源码已编译。

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
export PATH="$JAVA_HOME/bin:$PATH"
# W需是新的仓库外目录，避免覆盖历史证据。
NICE_SDK_OUTPUT="$W/sdk" python3 scripts/check_payment_page_sdk.py
NICE_HOME_SDK="$W/sdk" NICE_HOME_WORK="$W/home" python3 scripts/check_home_extension.py
python3 scripts/check_chat_toolbar_runtime.py --sdk "$W/sdk/runtime" --work "$W/toolbar" --report-dir "$W/toolbar-report" --suite all
python3 scripts/check_floating_install.py --sdk "$W/sdk/runtime" --work "$W/floating" --suite all
python3 scripts/check_home_cold_start.py --sdk-classes "$W/sdk" --work "$W/cold" --case all
python3 scripts/check_project.py
```

旧工具栏控制可从固定基准提取，不改当前工作树：

```sh
git show 2bf1c9a2a6e0fa790e7fa10015886519dbcb6787:runtime/src/main/java/com/nice/mm/runtime/host/chattoolbar/ChatToolbarRuntime.kt > "$W/ChatToolbarRuntime.kt"
python3 scripts/check_chat_toolbar_runtime.py --sdk "$W/sdk/runtime" --runtime-source "$W/ChatToolbarRuntime.kt" --work "$W/old-toolbar" --report-dir "$W/old-toolbar-report" --suite recovery
# 上条预期退出1并命中resume业务断言；编译失败不能算此负例成立。
```

三个单路径控制沿对应report中owner-recovery的实际Java命令加入 `-Dnice.recovery.case=resume`／`attached`／`remount`；各旧实现预期退出1、新实现退出0。源码快照在controls中以`.txt`保存，避免被项目源码扫描当成新产品输入。首页旧负例通过已保留的精确旧源码和最终平台合同确认，最初缺合同编译失败不作业务证明。

`reproduce/run_check.py.txt`、`complete_checks.py.txt`是原任务执行器的存档，不在原目录盲目重跑（已有回执会拒绝覆盖）；BudgetDump.java.txt需复制至仓库外相同类名后按预算回执编译。它们不属于运行时／app代码，不提供任何设备ART、真实显示或长期性能结论。
