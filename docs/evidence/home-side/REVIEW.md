# 首页侧屏／四页沉浸接入审查

基准：Nice dev `5581e35ede9f234f3192cb4d5376419d7f0222b9`，初始工作区干净且 diff 检查通过；pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`，只读。两者与开始时实际 origin/dev 同哈希。用户已确认原首页扩展验收成功，新增两功能尚无实机确认。

## 接入前核查

- 原侧屏真实路径：LauncherUI生命周期／启动补挂 → 原标题宿主 → 首页头像昵称／抽屉 → 保留手势／快捷页路由。聊天通知保留原API的 `onEnterBegin`＋`Chat_User`、`onExitBegin` Fragment 锚点，避免把 Activity 生命周期误作嵌入式聊天生命周期。
- “主题”来自原 `background_beauty` 独立模块；保留背景核心和聊天输入下层处理，删除旧UI、旧存储和外部悬浮聊天/底栏耦合。
- 配置、媒体访问、城市权限和Provider授权复用Nice；设置页前已登记独立ID、唯一安装器、默认关闭、版本3180／主进程、资源额度与失败关闭。
- 保留的25项原生类声明与DEX SHA256见 [host-3180-inventory.json](host-3180-inventory.json)。固定类、方法、字段与资源名沿用参考源码；DEX使用Nice统一定位域在工作线程执行，缺失或歧义失败关闭。

## 精确Hook协作

| 目标 | 所有者与语义 |
| --- | --- |
| `android.view.View.setVisibility(int):void` | `home_side_panel`外层仅记录/控制其持有的滚动标题，`four_page_immersive`内层仅处理原生动态背景／静音视图；普通View快速继续。一般所有者仍独占拒绝。 |
| `jo5.y0.getView(int,View,ViewGroup):View` | `home_extension`外层隔离自己Header的convertView，沉浸内层成功后观察原生行，保留宿主结果和异常；不改普通行输入。另保留旧会话测试合同o2用于回归。 |
| LauncherUI继承/声明生命周期 | 侧屏使用成功后观察；沉浸的纯观察复用共享观察管理器。销毁清理也接在成功后观察，避免与同目标观察独占冲突。 |

共享适配只新增上述三个精确物理目标槽，回调使用已验证的SharedChatBindings所有权、固定顺序、异常隔离、宿主至多一次、卸载失败保留及显式重试。没有取消通用独占，也没有覆盖已有所有者。

## 资源与间接依赖

侧屏正常路径1修改＋7 after（5 LauncherUI生命周期、2 Fragment），最多3宿主能力租约（只读目录、聊天定位、按需已读定位），通用32、owned12、缓存64条／8MiB。私有共享任务池与所有者均由FeatureContext归属：2线程／16任务，writer 1线程／2任务，主线程64回调；网络8、定位2、窗口4、首页会话2。关闭先置代际无效，断连接、取消排队，实际任务结束前额度继续保留。初始化/异步失败进入运行状态错误；旧代结果不应用。

沉浸声明64修改、64 after、160通用、8 owned、1定位租约，8条／40MiB位图。源模块动态安装量依实际宿主页面／类而变；声明是准入上限，不能写成实测安装数量。1线程／8任务，所有图按FeatureContext缓存字节计费；声明合计超过原32MiB后，将全项目静态封套设96MiB，实际内存仍按需申请。原生View、绘制动画和平台媒体对象不能以这个LRU封套代替总内存测量。

图片／天气代码独立复制已有实现；side目录与cache文件隔离，不读取HomeServices单例。首页扩展卡片与侧屏自有Root受保护，背景渲染不重写其私有表面。公共媒体仓库仅保留摘要引用并统一备份；业务任务、请求去重、城市配置、播放器状态和关闭周期保持独立。

关联消费者选取理由：新共享链直接关联首页扩展；RuntimeServices资源图和能力租约同时覆盖其11个已有组合消费者，复用现有121目标／80轮回归。实际侧屏安装器单独做20轮启停；共享合同单独做两顺序40轮。没有把测试回调替代真实侧屏安装器，也没有把这些JVM结果声称为实际四页背景像素验收。

## 验证记录

最终固定源码的命令、返回码与输入SHA256写入 [validation.json](validation.json)，原始日志同目录。主要命令：

- `python3 scripts/check_payment_page_sdk.py`：全部生产runtime/core/script及全部app SDK/API102/Compose定向编译；不运行Gradle。
- `NICE_HOME_WORK=... python3 scripts/check_home_extension.py`：生产SDK/API102与JVM双向启停、40轮精确共享、20轮侧屏生产安装器、121目标／80轮已有组合、反向失败与清理重试。
- `python3 scripts/check_project.py`：核心真实配置／备份／迁移、资源容量与生命周期、源边界、XML、宿主session与Java语法。
- `python3 scripts/feature_guardrails.py`、`python3 scripts/check_logging.py`、`git diff --check`。

检查过程中保留失败记录：首次项目检查发现原缓存封套不足，随后增加实际计费并明确新封套；旧目录数量17更新为19；共享目标夹具返回null，与回收Header隔离后的宿主结果一致，修正测试预期而未改生产行为；侧屏异步关闭等待条件修正后20轮通过。

## 未验证边界与交付

固定清单①核查②移植③允许本地验证，④统一中文提交推送。只有最终验证全退出0、输入一致，并核对实际提交／origin/dev同哈希及干净工作区，才计源码交付4/4。提交证据见实际Git；本文不伪造未来哈希。

新版实机0/2。Android/R8、ART、真实UI布局/裁剪/触摸、天气网络、城市权限、真实媒体解码、原生已读写入、两种特效观感与至少60分钟同条件内存/CPU/GC/帧耗时均待验收。未运行Gradle、不构建APK、不操作用户手机，提交后不轮询CI。