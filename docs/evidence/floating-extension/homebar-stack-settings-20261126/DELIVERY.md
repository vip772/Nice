# 本轮交付：Nice 1.0.124（133）

三项源码修改完成：删除重复消息文本颜色开关、收紧悬浮扩展条目、修复首页底栏首次组合递归。递归根因由用户日志、与安装包完全匹配的R8 mapping、DexSQL/JADX/Smali及修复前后真实编译字节码共同支持。范围和边界见[审查](REVIEW.md)。

## 验证凭据

| 检查 | 结果 |
| --- | --- |
| 全部生产源码SDK37/API102/Kotlin/Compose编译 | 786项输入，Kotlin及javac均0，无漂移，重复类0；[收据](compile-result.json)、[日志](compile.log)、[输入](compile-inputs.json) |
| 错误接收者回归 | 旧真实编译类调用ComposeView.Content，检查退出1；修复后调用自身HomeBarContent、该错误调用为0，检查退出0；[旧失败](content-before.log)、[新目标](content-target.txt) |
| 编译工具收据分支 | 用两份真实编译类执行当前工具的结果收据代码段：旧类在进程及收据均拒绝，新类均接受；本项不重复编译，见[记录](receipt-tail-check.json) |
| 最终项目入口 | `python3 scripts/check_project.py`退出0，新增设置布局及显式内容入口守卫均接入；[最终验证](final-validation.json)、[日志](project.log) |
| 底栏生产Owner、中央预算及共享目标 | 全套退出0，含容量拒绝、失败回滚、清理保留与重试、双窗口及80轮关联启停；[日志](homebar-runtime.log)、[输入](runtime-inputs.json) |
| 真实Compose引擎及关闭 | 退出0，含20轮两会话、真实Recomposer、effect实际退出后释放、关闭失败重试；Android View为明确替身；[日志](compose-mount.log) |
| 微信3180原生合同 | 退出0，52方法／字段合同，6份保留合同DEX与17个APK条目核对；[结果](native-contract.json) |
| 设置条目及格式 | 均退出0；52dp为源码尺寸，实际截图像素和触摸待验收；[设置检查](settings.log) |

首轮七组命令及退出码见[checks.json](checks.json)，最终工具收尾后补跑项目入口并核对所有编译／运行时／引擎输入哈希，见[最终冻结输入](final-inputs.json)。原始日志仅规范化行末空白，前后哈希见[文件收据](file-receipts.json)。依赖归档逐项匹配既有锁，不改变依赖声明。源码和SDK检查不等于AGP/R8或实机通过。

## 预算与Git交付

底栏仍18修改／23通用／3转交／2能力／0任务、34条／136MiB图形权重，全局预算及其他功能生产源码未改。此权重不是RAM实测。

本轮开始于 `e4a3504b7043e61e09866227302656d56c9cab72`；联网刷新 `origin/dev` 后与本地基线一致，无待整合提交。保留原先未提交的两个设置页修改和失败证据，统一交付本轮三项。

本记录随中文提交“修复首页底栏组合递归并精简设置条目”一并交付。提交及推送在全部检查完成后执行；最终提交哈希、远端同哈希、干净工作区与提交树输入核对，以最终回复和用户固定备份目录 `/storage/emulated/0/1-Nice备份/homebar-stack-settings-20261126/` 中 `git-delivery.json` 的真实Git回读为准，不预填未来结果。原始mapping、安装APK及最终未提交文件快照留在该固定备份目录，不把完整逆向包和用户日志纳入仓库。

## 验收边界

源码与本地检查3/3。新版实机0/1，完整Android／Lint／R8、ART、原生底栏替换、真实显示／触摸及至少60分钟同条件帧耗时、CPU、GC和内存均待验收。重点确认开启后悬浮栏出现、原生底栏隐藏、异常不再重复，再集中检查两种模式、液态玻璃、角标与点击、滚动隐藏、关闭恢复及关联功能共存。

本轮未运行Gradle、未构建／安装新APK、未擅自操作微信、未追踪CI。