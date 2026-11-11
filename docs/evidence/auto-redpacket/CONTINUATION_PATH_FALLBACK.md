# 第1项续接：收藏语音路径回退

实际核验 /root/Nice，独立 git-dir /root/workspaces/nice-redpacket-baseline/.git，HEAD fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1；全部既有修改保留。未提交、未推送。

只读对照 /root/pl 的 FavoriteVoiceResolver.kt，确认来源除宿主计算路径外还扫描收藏对象字段。3180 tc2.s2.y(pc5.rq0) 读取 T 并生成收藏路径；s2.x/w 的参数并非 rq0，不能按方法名直接套用。

PaymentFavoriteSender 在初次发送和延迟重查均调用 resolveVoicePath：先标准宿主路径，再从条目/收藏对象寻找现存文件或VFS路径；扫描最大深度4，256已访问对象，队列256，elapsedRealtime 1秒，关闭/中断停止。保留现有VFS物化限制。新增专项用循环对象数组携带本地silk路径验证回退和循环终止。

实际执行通过（工具返回码0）：
- python3 scripts/check_payment_favorite_runtime.py（包括新增回退断言）
- python3 scripts/check_payment_joint_sdk.py（生产回退修改后，131 Java + 7 Kotlin，SDK/API102，无生产宿主替身）
- python3 scripts/check_payment_database_runtime.py
- python3 scripts/check_payment_sql_transactions.py
- git --git-dir=/root/workspaces/nice-redpacket-baseline/.git --work-tree=/root/Nice diff --check

期间一个批量证据记录命令因换行转义SyntaxError未执行检查，未计通过；已改为直接命令执行并核对返回码。continuation-joint.log 是本次回退修改前的一次编译日志，不作为修改后编译证据；修改后编译通过见本轮工具输出。

未核准：来源路径评分的dataId偏好尚未完全对应；全部媒体失败/关闭与业务来源矩阵仍须最终核准，资源预算与静态总检查需汇总。数据库canonical两个准备入口与安装前事务已有测试但尚需完成宿主实现边界核准。第1项仍进行中，0/3，未进入第2项。无Gradle/APK/R8、实机或性能验收。
