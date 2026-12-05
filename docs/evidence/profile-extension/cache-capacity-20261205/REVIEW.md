# 资料页实名缓存文件数到限修复

## 已定位的设备故障

用户日志两次记录 `feature.lifecycle.profile_extension: IllegalStateException @ com.nice.mm.runtime.host.profile.ProfileBindingFiles.write:61`。这是同一类写入失败的两次上报，不能据此认定是两个不同联系人或两种不同异常。

用户提供的 `Nice-release-mapping.zip`：R8 9.1.31、mapping 2.2、`pg_map_id=9cfedce086a59605e8544b53c14e32492c076199306e0d4227b9ea39544c4372`。已从设备当前 Nice 1.0.139（148）安装包 `classes.dex` 的 R8 标记只读核对，标识完全一致。映射残余行 `59:64` 对应原始 `ProfileBindingFiles.java:74`：新增文件且目录文件数达到128时，抛出 `Profile binding group capacity`。不是源码第61行的读取异常，也不是写盘 IOException。

只读目录元数据结果：

| 命名空间 | 文件数 | 字节合计 | 最大文件 | .new / .bak |
| --- | ---: | ---: | ---: | ---: |
| 实名缓存 | 128 | 613 | 5 | 0 / 0 |
| 进群时间绑定 | 19 | 63311 | 11612 | 0 / 0 |

容量、映射和调用者共同锁定故障：`ProfileRealNameProvider` → 受管工作通道 → `ProfileRealNameStore.saveTail` → `ProfileBindingFiles.write`。实名保存采用“每个联系人ID一个文件”，原实现达到128个文件后没有缓存替换策略，任何未缓存ID再次保存都会主动拒绝。群绑定数量未到限。两条日志的直接原因已经定位，不是推测磁盘空间、文件权限或扫码移植冲突。

证据只保留[映射摘录](profile-mapping.txt)和[聚合目录统计](device-evidence.json)，没有复制联系人ID、掩码名、文件内容或二维码。未操作微信界面，也没有清空设备缓存。

## 源码修复和依赖范围

- `ProfileBindingFiles` 显式区分 `KEEP_HISTORY` 和 `REPLACE_OLDEST`；只有 `ProfileRealNameStore` 选后者。现有文件格式、SHA256键、no-backup路径不变，直接兼容已有128个文件，不做迁移或清空。
- 正常容量内不选取或淘汰；文件数／字节超限时，按最早成功保存时间淘汰实名目录内有效的散列JSON缓存，直到当前结果可提交。正在更新的目标排除在淘汰外。读取不修改时间戳，也不增加独立索引、线程、定时器或查询。
- 先成功暂存当前内容，并检查功能代际有效，随后才淘汰；暂存失败不淘汰旧项，更新失败保留原目标，关闭中途取消会移除暂存。淘汰失败仍上报，不吞掉真实写盘错误。若淘汰后提交失败，已删除的可重建旧实名缓存不承诺事务恢复。
- 群绑定仍默认 `KEEP_HISTORY`：满额拒绝新增，更新按原合同处理，历史成员、退出floor和建群观察不被淘汰。缓存淘汰不会读取或修改群命名空间。
- 原生实名请求、回包、页面刷新、显示格式、配置／统一备份、FeatureRegistry和FeatureContext所有权不变。没有新增／替换／移除Hook、没有改共享Hook入口或白名单。两类持久文件的直接消费者已全部核查：`ProfileRealNameStore`、`JoinTimeBindingStore`；未扩大为无关功能修改。

## 资源和性能边界

| 项目 | 修复前 | 修复后 |
| --- | --- | --- |
| 各命名空间已提交文件数 | 128 | 128 |
| 各命名空间已提交字节数 | 32 MiB | 32 MiB |
| 单文件 | 1 MiB | 1 MiB |
| 原子写临时空间 | 单次最多额外1个／1 MiB | 相同 |
| 资料页FeatureBudget、全局上限 | 当前工作树定义 | 不变 |
| Hook、任务、工作线程、内存缓存申报 | 当前工作树定义 | 不变 |

原有工作线程目录统计复用为一次 `listFiles`；只在满额路径线性选择最早缓存，每轮只读取候选时间一次，常规新增仅淘汰一个条目，无空闲唤醒。限制是代码准入边界，不是微信RAM测量或零卡顿证明。设备长期帧耗时／GC／CPU／内存趋势待用户实机验证。

## 验证与交付

检查当前工作树；新增容量回归接入现有 `scripts/check_profile_extension.py`，使用真实两个存储类、真实RuntimeServices／FeatureRegistry／FeatureContext及资料页安装器。Android Context、AtomicFile、宿主方法体和原生Hook分发入口为明确的JVM替身；不把替身当作真实ART安装或设备成功。

具体命令、返回码和旧实现反例记录在本目录验证文件中。本地开发基准为`60d7e084e620b38127dabd8a803bac61a9be9de4`，原“模拟相机扫码”代码、测试与证据全部保留。用户随后明确授权“全部完成后核对远端提交推送”，覆盖原仅本地限制，两项工作统一中文提交推送；实际Git凭据见[统一交付](../../scan-profile-publish-20261205/DELIVERY.md)。不运行Gradle、不构建APK、不追踪或下载CI产物，版本保持1.0.139（148）。

实机待验收：使用更新代码后，在原128文件满额状态继续打开此前未缓存的联系人资料，确认实名结果与保存正常、容量保持边界、没有同类新增错误；再次进入被淘汰的旧缓存联系人时允许原生重新查询。由用户自行操作资料页，原生实名请求可能联网；不需要清数据，也不需要改群记录。新包Android/R8、ART、真实页面和同条件长期性能均尚未验收。
