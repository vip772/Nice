# 微信 3180 原生时长证据

本任务按 DexSQL 查目标与调用者 → JADX 阅读上下文 → Smali 核对关键分支的顺序执行。来源业务参照只读 `pl/dev@678d1bf887926c077eceacdd17f0989f3bd402dc`；目标为微信 8.0.78（3180）已提取的17个DEX，共186,830,948字节。没有读取聊天数据或操作微信界面。

## 输入和工具回执

- DEX 位于 `/tmp/wechat8078_dex/`。全17分片按 `classes.dex, classes2.dex, …, classes17.dex` 打开时，`file_id=11` 对应 `classes12.dex`，并非 `classes11.dex`。单独打开 `classes12.dex` 的 CLI 回执中，文件 ID 为0。
- 早期 JADX 使用错误分片返回 `Input class not found: yl.x0`，该失败没有被当作成功证据。修正后生成 `recorder-jadx.java.txt`、`mass-send-jadx.java.txt` 和 `timer-jadx.java.txt`；原命令日志与退出码一并保存在 `native/`。
- `timer-jadx.java.txt` 的 `onTimerExpired()` 是 `Method not decompiled` 占位，不能用其 JADX 返回0证明方法体正确。计时器关键判断使用原DEX的完整Smali核对。
- 部分 Operit MCP 查询／decode 被输出schema校验拒绝，没有有效结果；本轮改用已配置的本机同版 `/root/.local/share/dexsql/v0.1.1/dexsql` CLI。原始stdout、stderr、精确argv及真实返回码分别归档于 `native/*.txt`、`*.stderr`、`*.command.json`，以下有效CLI命令均为0。

> 提交归档格式补记：getter／stop／timer Smali及timer JADX四份文本仅移除行尾空白和末尾多余空行，非空白token完全一致。原始stdout逐字节保存在固定备份 `voice-extension-publish-20261205/native-raw-before-format.zip` 及整合前ZIP；归档前后对应见[publish-20261205/native-format.json](publish-20261205/native-format.json)。其他命令、stderr与分支内容保持。

## 定位与调用链

`native/exact-dual-anchor.txt` 对全17分片执行以下查询，结果只有 `file_id=11, Lyl/x0;->stop()Z`：

```sql
SELECT file_id, method
FROM method_strings
WHERE value IN ('MicroMsg.SceneVoice.Recorder', 'Stop file success: ')
GROUP BY file_id, method
HAVING COUNT(DISTINCT value)=2
ORDER BY file_id, method
```

`native/recorder-methods.txt` 核对录音器声明方法，唯一非静态无参primitive long方法为 `Lyl/x0;->c()J`，access_flags=1。生产安装器沿上述双锚点查询后扫描真实声明类；混淆名仅用于证据，不写入生产定位代码。

`native/anchors-and-callers.txt` 的实际方法调用查询显示：

| 调用者 | 被调用时长方法 |
| --- | --- |
| `Lyl/x0;->stop()Z`、`Lyl/x0;->cancel()Z` | `Lyl/x0;->c()J` |
| `Lfm3/u;->c()J` | `Lyl/x0;->c()J` |
| `Lcom/tencent/mm/ui/chatting/k4;->c()J` | `Lcom/tencent/mm/modelbase/g1;->c()J` |
| `Lcom/tencent/mm/ui/chatting/t4;->onTimerExpired()Z` | 同一 `g1.c()J` 接口 |
| `Lfj0/x;->G(Lfj0/x;Ljava/lang/String;)I`、`Lv61/o;->doScene(Lcom/tencent/mm/network/s;Lcom/tencent/mm/modelbase/u0;)I` | 同一 `g1.c()J` 接口 |

接口调用可按实际录音器实现分派；本功能仅Hook所定位的 `yl.x0` getter，不覆盖所有接口实现或另一个录音后端。

## 关键分支

- `native/getter.smali.txt`：字段 `m:J` 为0则返回0，否则返回 `SystemClock.elapsedRealtime() - m`。Nice沿来源的前置结果替换，活动期间直接返回设置值，不执行原getter。
- `native/stop.smali.txt`：调用 `c()J → move-result-wide → long-to-int → iput n:I`；随后 `n<0x320`（800ms），或相应模式下 `n<0x3e8`（1000ms）进入短录音分支。有效路径将 `n` 传入原语音记录／发送相关调用，并出现 `Stop file success: ` 锚点。
- `native/timer.smali.txt`：`g1.c()J` 的值用于 `0xea60`（60000ms）减法及剩余秒数；与 `0xc350`（50000ms）比较决定提示，与60000比较决定到限路径，再按原生录音状态分支执行停止等操作。因此固定60秒会让该条件立即满足；固定小于60秒也会改变这条计时路径，不能声称保留原生真实录制倒计时。

这些证据证明方法身份、返回单位和原生读取范围。真实声音长度、发送成功、对端展示、取消／短录音体验、API102在ART中的运行和长期性能仍未执行，不能从反编译或JVM替身推导通过。按用户要求保留来源逻辑，没有新增仅改文字、发送后修正或旁路计时的模式。