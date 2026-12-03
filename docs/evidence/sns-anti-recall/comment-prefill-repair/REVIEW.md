# 朋友圈评论自定义文案漏显修复审查

## 范围与结论

本轮只修复微信 8.0.78／3180 `w5.o` 替换路径中一条已由源码和原生方法体共同确认的计数门控缺陷：原生会在 setter 前回填本机缓存的本人已删除评论，回填不改变响应中的两个评论计数；Nice 旧代码却在回填后的列表上重新比较计数，可能把原本一致的响应判成不一致，从而恢复缓存评论但不附配置文案。

这证明了一个真实可达的漏显路径，但没有故障设备当时的回包、Hook 命中记录或页面读取记录，因此不宣称它是用户截图的唯一现场根因。`w5.n` 是另一条直接删除路径，不委托 `w5.o`；官方方法体没有证据表明它属于本次“回填后计数门控”缺陷，未扩大修复范围。

## 原生证据

- APK：`/sdcard/Download/微信8078.apk`，SHA-256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。
- DEX：`classes6.dex`，SHA-256 `e9a547606fdc471cb73dc2e33697e6be20488a677af99e8a3dfe7a3f1bb988bf`；从 APK entry 读取的 13,786,416 字节与 `/tmp/wechat8078_dex/classes6.dex` 逐字节一致。
- Smali `w5.a(SnsInfo,SnsObject)`：解析旧 `field_attrBuf`，筛当前账号、`s>0`、未过期且不在新列表的 `uf6`，追加并排序；没有写 `CommentCount` 或 `CommentUserListCount`。证据副本：`/tmp/nice-sns-comment-evidence-20261203/w5a.smali`；仓库已有对应方法体可与 [native-bodies.txt](../native-bodies.txt) 的字段／setter证据交叉核对。
- JADX `w5.java`：`o` 在 `NoChange==0` 后执行 `a(snsInfo,snsObject)`，随后执行 `setAttrBuf(snsObject.toByteArray())`；`n` 是独立的 `removeComment`，直接改列表、setter、写库，不经 `o`。输出：`/tmp/nice-sns-comment-prefill-jadx-20261203/w5.java`。
- Smali `w5.o` 关键顺序同上：`w5.a` → `w5.m` → `toByteArray` → `SnsInfo.setAttrBuf`。`SnsInfo.setAttrBuf` 只写 `field_attrBuf` 并重算 `contentByteMd5`，没有评论 UI 发布调用。
- `f3.L` 动作9和 `r2.onGYNetEnd` 成功操作4仍是独立评论删除信号；`f3.L` 只有在评论作者是当前账号、删除 actor 与该作者不同且匹配的同步记录存在时才写 `s=1`，其他命中节点从列表删除。普通 SNS 的 op4 原生路径按 `uf6.m` 删除普通评论并通过 `lk4.g.Z7` 发布 Improve UPDATE；op6 则处理 `AdSnsInfo` 并按广告评论字段删除，不在本次普通 `SnsInfo` 修复范围内。`f3.L` 本身完成存储写入后由其调用链继续发布，不把“方法体内没有发布调用”误读成全链路没有刷新。`Z7` 的模型取得路径涉及 `MvvmStorage.K7`，本轮没有证明它会重新读取数据库缓存，不据此声称 fresh DB 数据。
- 评论正文的公共渲染器 `t2.f(...,uf6,...,SnsInfo)` 读取 `uf6.h`；已核实的详情 `CommentListAdapter`、新版 `ImproveInteractionLayout` 等调用者均走该 renderer。因此本修复写入的文案字段是实际正文字段；但本地夹具没有伪造完整评论页面、刷新总线或像素显示。

## Nice 修复

1. 在进入静态 `w5.o(SnsInfo,SnsObject,String,int):long` 时，对未修改的响应对象捕获 `NoChange==0`、原始列表长度以及两个原始计数是否都等于该长度。
2. 使用 `ReplacementScope(row, originalResponseCountConsistent)` 保存行身份和不可变标志；setter 只在 `scope.row()==call.receiver()` 时读取，嵌套调用和异常通过 `finally` 恢复前一 scope。
3. `SnsSnapshotCodec.merge` 使用捕获的原始响应标志，不再用 `w5.a` 回填后的列表长度重新计算门控。保留已确认动作、墓碑、有效ID、NoChange、局部响应、非原生 setter、同ID不同对象和负／零本地ID边界。
4. 未新增 Hook、配置、线程、任务、数据库查询、缓存或 FeatureBudget；SNS 功能 owner 为 `sns_anti_recall`，资源预算仍为 `10/30/2/0/2/128/32768/0/3/0`。项目总资源计划在之后整合独立“改名监控”时按其自身声明增加，以合并后的 `scripts/check_project.py` 实际输出为准；这不属于 SNS 修复的资源变化。

## 旧失败与修复后验证

旧生产（生产源码未改、SDK 指纹匹配复用）在新增的原生回填替身用例中失败：`rawCount=0` 时，缓存 friend 评论没有得到应有的缺项提示，日志见 `baseline-prefill.log`。第一次失败记录是测试接线错误，已单独保留在会话外日志，不作为生产缺陷；随后修正替身使其真实执行 `w5.a` 后重新得到上述旧生产失败。

修复后使用全新 `NICE_SNS_WORK` 编译生产 core/runtime/script Java/Kotlin、真实 Android SDK/API102 和依赖，然后运行 `scripts/check_sns_recall.py` 七套 suite，退出码 0。覆盖结果包括：

- `SnsReplacementChecks`：raw response 原始计数作用域、`rawCount=0/1` 回填、本人 `s=1` 标记、friend 文案门控、NoChange 原生早退、嵌套 true/false scope、不同 row、异常恢复、重复／重现、局部／本地ID／生命周期。
- 其余 `SnsInstallChecks`、`SnsSharingChecks`、`SnsRefreshChecks`、`SnsImproveChecks`、`SnsStartupChecks`、`SnsWriteChecks` 全部通过。
- `scripts/check_project.py` 退出码 0；项目架构、资源声明、配置／备份、共享适配器及既有纯 Java 回归通过。
- `python3 -m py_compile scripts/fixtures/sns/install_fixtures.py scripts/check_sns_recall.py` 与 `git diff --check` 退出码 0。

完整命令和摘要见 [validation.json](validation.json)、[sns.log](sns.log) 与 [project.log](project.log)。SNS 修复先提交为 `dbfb334`；随后发现远端 `3d6785a`／`4469660`，通过 `a82b171` 合并，保留双方历史。以上全新 SNS 编译和项目检查均在 `a82b1711965deb9cf4d1bb170731ee2188b0ae18` 合并树完成，耗时分别约 339 秒和 364 秒。之后 `00cf2b9` 及本次补充只修订证据文档；`validated_tree` 保留实际运行检查的树，不冒记后续提交为已重跑对象。JVM 原生／protobuf／UI 部分是明确替身；这些结果不是 Android/R8、ART、真实微信回包或评论页面像素验收。

## 资源、版本与待验收

版本保持 Nice `1.0.136`（145）。SNS 修复自身未改生产资源声明或全局上限；整合独立改名监控后的项目缓存准入声明为 `659587072 / 659619840` 字节，余 `32768` 字节，属于准入权重而非设备 RAM 测量。未运行 Gradle、不构建 APK、不操作手机、不跟踪 CI。用户实机仍需验证：评论防撤回开启、真实好友删除评论、本人／他人评论、普通刷新与详情页、仅动态／仅评论／同开、配置自定义文案、重启／前后台，以及与相关 SNS 功能同开时页面实际显示和后续原生 UPDATE 是否覆盖结果。长期帧耗时、CPU、GC、内存趋势和 ART/R8 仍待设备验收。

`w5.n` 的独立路径不属于本次修复。其余静态分析已定位公共 renderer 和详情／Improve 调用者，但本地夹具不驱动完整 UI 模型、K7 后续加载或像素绘制；当前设备的运行时 Hook 命中和响应仍需实机证据。本轮不通过新增通知 Hook 或 UI 缓存重置来猜测补丁。
