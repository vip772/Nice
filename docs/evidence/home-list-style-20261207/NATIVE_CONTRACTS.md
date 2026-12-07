# 3180首页卡片读取合同与适配边界
- 目标是 `com.tencent.mm` 主进程、Application ClassLoader，精确 `ConversationListView`，既有两条getView绑定与Launcher resume入口不变。
- DexSQL查目标及调用者、JADX读上下文、Smali核对字段／分支：`jo5.y0.getView` 使用 `y0.q` 所指 `jo5.f` 的 `d:List<jo5.z>`，条目 `jo5.z.q:boolean` 为原生真实置顶结果。卡片读取当前及前后条目，相邻真实置顶状态相等则延续原组，不重新排序。
- 旧 `com.tencent.mm.ui.aa.getItem` 可能移动或打开数据库Cursor，禁止在绘制／相邻探查调用；`o2`未证实同一内存合同，不能拿它冒充y0。
- `MainUI.onCreate` 已核实按 `jo5.x.e` 选 `po5.u` 或 `jo5.y0`；不能因为存在y0构造就宣称覆盖全部首页。po5.u未接入／未验证，o2仅保留原胶囊，卡片明确失败关闭。
- y0／f／z及HeaderViewListAdapter在本地检查为显式边界替身；生产绑定／内存字段来自实际3180调查，但Android绘制与设备采用哪条分支须实机确认。完整逆向输出保留仓库外，不提交宿主整份反编译源码或用户数据。
