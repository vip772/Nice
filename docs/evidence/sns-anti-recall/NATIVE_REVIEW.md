# 微信 8.0.78／3180 朋友圈原生删除证据核查

只读核查；未修改生产代码、未操作手机、未运行 Gradle。APK `/tmp/wechat8078.apk` SHA-256：`41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`；`classes6.dex`：`e9a547606fdc471cb73dc2e33697e6be20488a677af99e8a3dfe7a3f1bb988bf`。使用 Java17／baksmali 2.5.2 定向反编译，并以 dexlib2 检索 APK 全部17个DEX的字段直接引用。

## 关键结论

1. **未发现普通动态 `SnsObject.DeleteFlag → sourceType=0` 链。** `SnsObject.DeleteFlag:I` 是真实字段、protobuf tag **25**；全部17个DEX的直接字段引用中，除协议自身读写／比较外，唯一业务读取是广告详情 `l2.onGYNetEnd`，判断 `>0` 后调用广告删除 `kf4.n.d(J)`。不能把它冒充普通好友动态删除判据。
2. **普通动态 sourceType 清零确实可由列表缺失触发。** `w5.h` 在刷新列表中找不到已有动态 ID 时调用 `SnsInfo.removeSourceFlag(source)`，再 `f2.Y4 → im.ua.convertTo → p2.q` 更新。`removeSourceFlag` 精确实现为 `oldSourceType & ~source`，因此旧值仅含该来源位时变为0；这里没有 DeleteFlag 判定，也没有 setAttrBuf 调用。原 pl 把所有 sourceType0 标删除的根因得到宿主方法体支持。
3. **普通动态有明确同步删除入口 `f3.R`：action type=11，目标 snsId 为参数索引2。** 它修改 `SnsComment.commentflag=2` 并把 ID 加入 Improve 时间线延迟删除列表，不直接更新 SnsInfo、sourceType、attrBuf。可在此记录按账户分代的确认状态，不能只依赖后续 attrBuf 的 DeleteFlag。
4. **评论强信号已核实：`f3.L` action9、`r2.onGYNetEnd` 成功且操作4、评论节点 `uf6.s=1`。** 节点墓碑 protobuf 是 **tag13，不是tag11**；tag11是另一long引用ID，tag12是评论server ID。

## 动态清位与写库链

精确声明：

```text
Lcom/tencent/mm/plugin/sns/model/w5;->h(Ljava/lang/String;ILjava/util/LinkedList;Ljava/lang/String;)V  static
Lcom/tencent/mm/plugin/sns/storage/SnsInfo;->removeSourceFlag(I)V  instance
Lcom/tencent/mm/plugin/sns/storage/f2;->Y4(JLcom/tencent/mm/plugin/sns/storage/SnsInfo;)Z  instance，update
Lim/ua;->convertTo()Landroid/content/ContentValues;  instance
Lcom/tencent/mm/plugin/sns/storage/p2;->q(Ljava/lang/String;Landroid/content/ContentValues;Ljava/lang/String;[Ljava/lang/String;)I  instance
```

`w5.h` 名称锚点 `insertSnsList`。第二参数是本轮 source mask；先将返回列表中的有效动态按 ID 处理，随后查询对应范围的本地记录，跳过待发布／die item，对不在本轮 ID 集合的记录 removeSourceFlag(source)，调用 Y4。不能把“本次范围不再出现”作为删除证明。

证据：`/tmp/sns-native-review-smali/com/tencent/mm/plugin/sns/model/w5.smali:834` 方法声明；`:1516`附近旧记录遍历；`:1554` removeSourceFlag；`:1560` Y4。`/tmp/sns-smali/com/tencent/mm/plugin/sns/storage/SnsInfo.smali:4945` 清位方法完整实现。

`Y4` 调用父类 `im.ua.convertTo`，移除rowid，以 `snsId=?` 委派给 `p2.q`，并继续更新star storage；结果为受影响行数>0。`im.ua.convertTo` 根据 `__hadSetsourceType` 将当前int原样放入ContentValues，包括0。`p2.q` 委派 `qf5.k0.q`，本轮未继续展开其运行时具体后端。

证据：`/tmp/sns-native-review-smali/com/tencent/mm/plugin/sns/storage/f2.smali:3080`；`/tmp/sns-smali/im/ua.smali:3894,4002`；`/tmp/sns-native-review-smali/com/tencent/mm/plugin/sns/storage/p2.smali:611`。

还有两条**直接SQL来源位清理**，不经setAttrBuf或convertTo：

- `f2.g5(String):void`（`updateFilterTimeLine`）：`UPDATE SnsInfo SET sourceType = sourceType & -3` 加过滤条件，即清时间线位2。证据 f2.smali:3320。
- `f2.s5(String,boolean,String):void`（`updateFilterUserName`）：按boolean选择位4或8，执行 `sourceType & ~bit`。证据 f2.smali:3844。

它们委派 `p2.A(String,String):boolean` 执行SQL。仅canonical ContentValues写Hook不能覆盖这些SQL路径；原版查询放宽可帮助旧缓存可见，但不是全路径删除保留证明。

## 普通动态删除确认入口

```text
Lcom/tencent/mm/plugin/sns/model/f3;->R(Lpc5/bf6;Lpc5/af6;JJLjava/lang/String;Lcom/tencent/mm/sdk/platformtools/q3;)Z
```

public final instance；参数按反射索引为 `[bf6, af6, snsId:long, parentId:long, clientId:String, q3]`。`c3.run` 从 `bf6.d:J` 取snsId，从 `bf6.f:af6` 取action，按 `af6.h:I` 分发；packed-switch从9开始，**11→R、9→L**。同步网络回调先检查errType／errCode都0才交命令列表。

R的行为：`UPDATE SnsComment SET commentflag=2 WHERE snsID=<id>`；随后在配置允许时加入 `ImproveDataUIC.u:ArrayList<Long>`（`addDelayDeleteFeedId`）；返回true。**不存在sourceType清零／setAttrBuf调用。**

证据：`/tmp/sns-native-review-smali/com/tencent/mm/plugin/sns/model/c3.smali:84,127,245,444`；`/tmp/sns-smali/com/tencent/mm/plugin/sns/model/f3.smali:3174`，成功网络门控`:3391`。

实现含义：R可确证这条动态被原生当作删除命令处理。记录 `(账户代际,snsId)` 后，未来相同ID写库／展示才能标“已删除”。仅记录而继续让R入延迟删除队列，**不能保证新版Improve列表仍可见**；这条可见性副作用需要精确处理，不能用数据库查询放宽当已覆盖。不要为记录状态增加同步SQL。本人删除动态另有成功操作 `r2.f==1`→`f2.delete(g)` 的物理删除链（r2.smali:3534附近及末尾switch表）；如果产品保留本人动态，也须单独覆盖，sourceType保护不够。

## SnsObject.DeleteFlag实际边界

字段声明 `/tmp/sns-smali/com/tencent/mm/protocal/protobuf/SnsObject.smali:51`；序列化`:1500`明确tag25；业务读取 `/tmp/sns-native-review-smali/com/tencent/mm/plugin/sns/model/l2.smali:864`：成功广告详情的 `pc5.ve6.d:SnsObject.DeleteFlag>0` 后，调用 `kf4.n.d(SnsObject.Id)`。`/tmp/sns-native-review-smali/kf4/n.smali:451,509` 明确 `deleteAd`，查询并删除AdSnsInfo，同时处理广告视频资源。

全DEX直接引用检索结果在 `/tmp/sns-native-refs.txt` 与 `/tmp/sns-native-refs-extra.txt`；后者为空。该结论覆盖静态DEX字段指令，不宣称覆盖运行时反射、补丁或native。当前可证明的是广告语义，不是普通动态DeleteFlag清sourceType。
