# 首页悬浮底栏：CI SDK 安装修复

基准为 `dev` / `ebb6b52b28f890888054db37fad3169eea84ec39`，版本保持 Nice 1.0.121（130）。本轮接续用户“构建错误”的排查，完成上轮已修改、尚未登记最终结果的 CI 配置修复。

## 失败证据与原因

用户上传的构建日志归档为 `logs_123746699801.zip`。对应提交、归档及失败步骤原始哈希见 [失败收据](ci-failure.json)，最小失败日志见 [SDK 安装失败日志](ci-sdk-failure.log)。提交前暂存区检查发现三份外部文本含行末空白，退出2；仅规范化两份官方文本及这份日志的行末空白和末尾空行，非空白内容完全一致，原始与存储哈希见 [文本规范化记录](text-normalization.json)，未放宽差异检查。

`Install SDK` 执行 `sdkmanager 'platforms;android-36' 'platforms;android-37' 'build-tools;36.0.0'`，报告 `Failed to find package 'platforms;android-37'`，退出 1。后续项目检查、源码编译、AGP、Lint、R8 和 APK 检查均未执行，不能从这份归档推断业务源码编译失败。

官方仓库发布的平台标识为 `platforms;android-37.0`，未发布裸 `platforms;android-37`。该平台元数据还要求 `Platform.MinToolsRev=22`，而 `setup-android@v3` 当前默认下载编号 `12266719` 对应工具 16.0。官方 XML、下载归档及 Java 17 下工具 22.0 查询结果已逐项核对，见 [官方 SDK 验证](official-sdk-verification.json)。

## 修复范围

[Android 工作流](../../../../.github/workflows/android.yml) 仅调整两项：

- 将 SDK 平台包名改为 `platforms;android-37.0`。
- 在 `android-actions/setup-android@v3` 中显式指定 `cmdline-tools-version: '15859902'`，下载官方 Command-line Tools 22.0。

保留 runtime 所需 SDK36、构建工具 36.0.0 及 Java 17。app 的 `compileSdk = 37`、AGP 9.1.1、Gradle 9.3.1、Kotlin/Compose 及玻璃库依赖保持既有配置；本轮未变更业务逻辑、Hook、生命周期、备份、资源声明或额度。

[setup-android 动作定义](https://raw.githubusercontent.com/android-actions/setup-android/v3/action.yml) 提供 `cmdline-tools-version` 输入；[动作实现](https://raw.githubusercontent.com/android-actions/setup-android/v3/src/main.ts) 将该编号拼接进官方下载 URL，未列在旧短版本映射中的编号也能进入自定义下载路径并加入 PATH。[官方 AGP 9.1.1 兼容说明](https://developer.android.com/build/releases/agp-9-1-0-release-notes?hl=en) 支持 API 37.0、Gradle 9.3.1、Build Tools 36.0.0 及 JDK17；[Android17 SDK 配置文档](https://developer.android.com/about/versions/17/setup-sdk?hl=en)使用整数 `compileSdk = 37`。对应官方文本快照分别见 [AGP 兼容说明](agp-9.1-notes.txt)及 [SDK 配置说明](android17-setup.txt)。

## 允许的本地验证

固定清单：①现场与日志核对、②SDK 安装与构建配置核查、③本地验证及交付整理，完成 3/3。命令、返回码、输入及日志哈希见 [本轮验证汇总](validation.json)。

| 检查 | 结果 | 证据及边界 |
| --- | --- | --- |
| 项目检查 `python3 scripts/check_project.py` | 退出 0 | 找回上轮完成收据，核对完整日志 SHA256 一致；[项目日志](project.log)、[原始收据](project-result.json)。没有重复执行或将更早移植结果冒充本轮结果 |
| 工具 22.0 版本及可用包查询 | 均退出 0 | Java17 下识别 SDK36、SDK37.0 和 Build Tools36.0.0；查询收据与官方验证一致，完整列表的哈希和必要匹配见汇总 |
| 官方 XML／工具归档完整性 | 通过 | 复核本地保留文件 SHA256，与官方验证记录一致，确认平台包存在、裸37包不存在 |
| 工作流 YAML 及实际参数 | 退出 0 | 用 PyYAML6.0.2 解析 YAML，按 token 核对安装命令、Java版本和动作输入；[格式与参数收据](workflow-result.json) |
| 当前输入及差异格式 | 通过 | 核对生产源码与上述 HEAD 无差异；功能说明只增加本修复记录链接；`git diff --check` 退出 0 |

第一次格式验证在解析前因本机缺少 `yaml` 模块退出 1；在临时目录安装 PyYAML6.0.2 后完成解析和参数验证，未增加项目依赖或改变项目检查断言。

## 构建与设备边界

本轮验证的是 SDK 包名、工具兼容性、工作流格式和已完成的项目检查。未执行新的 SDK 完整安装、Gradle、AGP、Lint、R8 或 APK 构建；没有手机操作，也没有查询或轮询新版 CI。修复提交后的完整 Android 构建及原底栏实机行为、ART、显示触摸和长期性能仍待验收。

提交推送沿用本会话既有授权，统一中文提交至 `dev`；最终 Git 哈希、远端 dev 同哈希及工作区状态由交付时实际命令核对。修复不增加新版本号。
