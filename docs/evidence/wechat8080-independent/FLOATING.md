# 悬浮标题、输入框与群统计的 8080 合同

8078/3180 与 8080/3220 分别使用精确合同。三个入口各自要求
`FLOATING_CHAT_HEADER`、`FLOATING_CHAT_FOOTER`、`FLOATING_GROUP_STATISTICS`；
8080 不获得 `LEGACY_CONTRACTS`，未知 profile 拒绝。几何、恢复、缓存、任务和
共享物理目标上限沿用原实现，不扩大容量。

## 原生证据与实现

只读原 APK 的 DEX 定义及方法体确认以下差异；资源由各自 resources.arsc 与
二进制 XML 校验角色，原始逆向输出保留在 `/tmp`。

| 角色 | 8078 | 8080 |
| --- | --- | --- |
| 提示条折叠数量 | tipsbar.n.F()I | tipsbar.n.E()I |
| Footer 底部高度刷新 | C1(I)V | r1(I)V |
| Footer 面板切换 | s2(IZI)V | f2(IZI)V |
| Footer 键盘滚动状态 | n2()V | a2()V |
| ScrollLayout 滚动 | b(IZII)V | c(IZII)V |
| 全屏与拖动 owner | chat.b9 / lv5.f0 | chat.t8 / gw5.f0 |
| 聊天进入与 Activity getter | a1 / o7 | Z0 / M7 |
| 原生图标工具 | ke5.a | af5.a |
| 账号 readiness / storage | gp0.j1 | zp0.j1 |
| 账号身份 | b41.y1 | w41.z1 |

Footer.Q、fragment.c1、AppPanel 端口高度、Footer 面板引用、ActionBar overlay、
wrapper 导航背景及提示条动画的相关语义已独立核对。
公告 bkd/ln/ll/m38、提示 hyi、返回未读 osp、输入 bl8/d9e 的数字 ID 按 profile
选择；xq/xr/s3 保留各自原生层级与角色。统计的 obn/bki/k52 按名字解析。

实现集中于 `FloatingHostContract`，对应三个 installer 在获取服务和安装 Hook
之前检查能力；统计 store 同样拒绝不支持的 profile/能力。

## 可重跑验证

```sh
python3 scripts/check_floating_8080.py \
  --sdk /tmp/nice-wechat8080-sdk-final \
  --work /tmp/nice-floating8080-manifest \
  --manifest
```

输出目录须不存在。2026-12-15 正式清单验证退出 0，日志
`/tmp/nice-floating8080-manifest.log` 共 185 行。当前 core、共享管理器、清单、
floating、query/store 按 SDK/API102 定向编译，其余未变依赖复用 SDK。

两个 profile 均执行真实生产安装器、registry、资源管理、绘制 owner 和查询：

- 标题/输入框 80 次双向启停组合、68 个原生安装失败位、207 个恢复案例。
- 输入框 80 个恢复场景；原生后写、配置重装、迟到回调、清理债、32/33 目标与
  1024/1025 遍历边界；完整填充、列表留白及阴影专项。
- 群统计 240 次标题/输入框三方共存、29 个失败位、切群阻塞 SQL、账号与数据库
  更换、游标释放、实际任务退出与清理失败重试。断言总次数受异步调度影响，
  不作为固定业务数量。
- 完整标题/公告专项：分体替换、未读计数、主题配对、32 槽、迁移/移除债、
  xq/xr/s3/s4 原生后写与恢复、提示折叠、公告退休及 shell-only handoff。
- 每项分别缺少能力以及 UNKNOWN profile 时，均无原生 Hook 和资源残留。

历史失败完整保留：r1 为额外不兼容 driver 混入；r2 为统计与输入框夹具坐标体
合并改变原边界；r3 为新版 driver 尚有旧 scroll.b 调用；r5 为 runner 缩进。
修正均限定于新 runner，未降低生产断言或修改既有 fixture 源文件。

## 验收边界

Android、宿主入口与 API102 entry body 为明确 JVM 替身。标题专项包含真实
沉浸 SurfaceSnapshot 消费，但并非完整沉浸安装器/Monet 安装器联验；导航 owner
为 Monet 合同替身。不得由此宣称微信 ART、R8、设备像素/触摸、实际数据库或
至少 60 分钟性能验收通过。本轮不运行 Gradle、不构建/安装 APK、不操作微信、
不追踪 CI。
