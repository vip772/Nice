# CI 前置预算断言续修（2026-12-12）

- 用户提供 `logs_132357206972.zip`。失败于 `Architecture and lifecycle checks`，入口 `python3 scripts/check_project.py`；尚未执行到后续 Android/APK 构建。
- `dev@2efbba9` 已新增普通／半屏小程序窗口 DPI 两个真实受管目标，生产声明为18目标／18句柄，但 `core/src/test/java/com/nice/mm/core/DpiSettingChecks.java:16` 遗漏同步，仍要求16，触发 `AssertionError: 16 hook/handle envelope only`。
- 仅将该测试的精确预期更新为18，并补充 `resourceLimit == 18` 校验；不移除预算检查、不改生产代码、不再次扩大预算、不改CI工作流。版本保持1.0.139（148）。
- 原三项显示效果及好友直达媒体回传未闭环项状态不变。

## 当前工作树验证

命令：

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64 PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_project.py
```

完整检查退出码 **0**；其中 DPI 配置／备份／迁移／非法值／进程锁存检查通过302条断言。使用JDK17，`javac --release 17 -Xlint:all -Werror`，与CI Java主版本一致。未运行Gradle、未构建APK、未操作微信；不将本地检查通过记成远端CI、Android/R8、ART或实机通过。

首次完整检查使用默认JDK21，被工具180秒上限中断；不记通过，也不是新断言失败。随后JDK17完整重跑退出0。完整成功日志、首次中断日志和原始CI附件保留在固定备份 `/storage/emulated/0/1-Nice备份/three-fixes-20261212/build-check-repair/`，摘要见 `logs/build-check-repair.log`。按既有授权统一中文提交推送，Git以实际回执为准；推送后不追踪CI。
