 > 用户最新执行依据：已改为[三项顺序清单与续接任务](RESUME_THREE_ITEMS.md)。严格1→2→3，每项全部完成才停止报告，局部通过不得结束；旧十项/六阶段编号及下文进度仅保留为历史。当前新第1项进行中，0/3。

# 第03项 SQL 事务接入工作记录

状态：进行中，尚未核准进入04；清单1/10，阶段0/6。

已落盘生产候选：PaymentSqlTransactions 接入 compat SQLiteStatement 私有 execute(Handle,CancellationSignal) 的成功及失败观察；从实际执行Handle读取原生事务状态，避免使用Java Handle包装身份。PaymentDirectory新增安装期捕获的core数据库弱身份，观察器先常量时间过滤外库。Java begin及外层end与SQL事件日志统一，保存点回滚删除相应事件。关闭清理注册到PaymentResources。容量失败请求重新安装。

实际验证：SQL日志器、生产数据库观察器（新增纯SQL提交/回滚与Java/SQL保存点混用）、主/兜底联合检测、目录、群、根生命周期、恢复信号、API102、project守卫、来源对照及SDK定向编译均曾成功执行。批量sql-final检查因终端60秒取消，汇总文件未生成；其中SDK与来源检查已分别补跑成功，不能把被取消批次当完整通过。数据库观察器最后新增native end状态检查后已重跑通过。独立同HEAD git diff --check返回0。

当前Hook库存：候选并集34个物理目标/41个订阅；选定compat后端26个物理目标/29个订阅，其他后端24/26。资源声明检查通过；最终实际安装及预算核准仍待审阅。

必须继续核查：原生连接归属不能仅以数据库/线程键假定；Statement失败与自动回滚、listener追加写、Java事务开始listener内SQL保存点、关闭与在途交付、容量耗尽后的恢复、安装前已存在的原生事务。现实现仍需补齐这些边界回归和最终全量检查，不能宣布03完成。

本轮未运行Gradle或构建APK，未提交推送，无CI或实机验收结论。保留全部历史修改。

继续落盘：日志新增原生connection地址绑定与不一致丢弃；生产观察器调用宿主acquireNativeConnectionHandle取得真实连接，事务控制前后及事务内普通statement验证身份。新增connection变化专项通过。begin新增before/failure覆盖onBegin早于Java栈发布的时序，对应onBegin保存点回滚及begin失败丢弃/重装生产观察回归通过。最新选定compat预算26目标/31订阅，候选并集34/43。数据库、联合检测、SDK编译、project、真实目录与roomdata专项均通过。仍需最终检查失败statement自动回滚、在途close、容量拒绝恢复及统一证据，不可核准03完成。

续作核查：事务结束失败已请求整代恢复，数据库专项和真实registry/root主兜底联合验证通过；连接地址切换新增生产观察回归通过。预算脚本输出改用实际选定后端：compat 26目标/34订阅，其他24/29，候选并集34/52。普通canonical写入经PreparedStatement.step，不经过SQLiteStatement.execute；PreparedStatement仅有cppObj而无Java Handle字段，因此当前连接验证只覆盖SQL execute控制/普通语句，不能证明canonical写入连接。该边界仍待实现，03未完成，未进入04。

进一步宿主证据：Handle.releaseNativeConnectionHandle(J)在3180 smali中为空实现，acquire调用仅返回getNativeConnectionHandle结果；Java层无额外释放动作。canonical insert经Handle.preparedWithMainStatement(Statement)，update/delete经preparedWithMainStatement(String)，二者均在Handle.close前可取得真实Handle连接。后续接入应利用这两个精确准备入口核验事务归属，避免事后重新getHandle推测连接。
