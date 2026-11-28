# 微信 8.0.78（3180）滚动回调原生摘录

只读输入：APK 与 DEX 的 SHA-256 见 [REVIEW.md](REVIEW.md)。以下为已留存 classes16/classes17 DEX 的 JADX 1.5.6 方法体摘录；反编译仅供阅读，原生合同检查结果和输入指纹见 [native-contracts-3180.json](native-contracts-3180.json)。

## 会话列表监听器注册与转发

`com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView` 构造体：

```java
y yVar = new y(this);
this.j3 = yVar;
...
i(yVar);  // 继承的 RecyclerView listener 注册入口
```

3180 中 `po5.y` 为 RecyclerView.OnScrollListener 派生类型，其回调签名为：

```java
void onScrollStateChanged(RecyclerView recyclerView, int state)
void onScrolled(RecyclerView recyclerView, int dx, int dy)
```

`po5.y.onScrolled` 在原生处理后将 `recyclerView, dx, dy` 原样传给 `ConversationRecyclerView.x2.onScrolled(...)`；`onScrollStateChanged` 同样把原生 state 转发给 `x2`。生产 HomeBar 观察的是这两个具体实例方法的成功回调。

## 当前状态的可读性与写入先后

`androidx.recyclerview.widget.RecyclerView`：

```java
public int getScrollState() {
    return this.T;
}

void setScrollState(int state) {
    if (state == this.T) return;
    this.T = state;               // 先写当前状态
    ...
    layoutManager.onScrollStateChanged(state);
    ...
    listener.onScrollStateChanged(this, state);
}
```

所以在 `po5.y.onScrolled` 的成功后置回调里取 `getScrollState()`，不需要用另一条 state 回调推断当前手势；值来自 RecyclerView 自身状态。生产逻辑将 `1`（DRAGGING）作为手指拖动状态，`2`（SETTLING）为惯性滚动，`0`（IDLE）为静止。`dy` 是列表消费量而非手指坐标差：正数表示滚动位置增大并隐藏底栏（普通竖向拖动时手指/内容向上），负数表示滚动位置减小并显示底栏（手指/内容向下）；`dy == 0` 不进入方向更新。`SETTLING` / `IDLE` 不改变最后显隐，不代表停止后自动恢复。

## 对应检查

- `python3 scripts/check_home_bar_native.py --decoded /sdcard/Download/wechat8078_decoded --dex-dir /tmp/wechat8078_dex --apk /sdcard/Download/微信8078.apk --output /tmp/nice-homebar-auto-hide-134-native.json`
- 检查退出码 0：54 个成员合同、分页/磨砂合同；所需 7 个 DEX 与 APK 的 17 个根 DEX 项匹配。
- 原生检查器验证了 `RecyclerView.getScrollState()I` 返回内部状态，以及 `setScrollState(I)V` 对内部状态的写入发生在 state listener 分发之前。
