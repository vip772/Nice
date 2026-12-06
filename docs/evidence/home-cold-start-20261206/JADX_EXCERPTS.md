# 微信3180 JADX上下文节选

原DEX及完整单类输出保留在仓库外任务目录；以下行号为该次JADX输出行号。

## LauncherUI.java:197-213

```java

    public static int getCurrentTabIndex() {
        if (getInstance() == null || getInstance().getHomeUI() == null || getInstance().getHomeUI().getMainTabUI() == null) {
            return -1;
        }
        return getInstance().getHomeUI().getMainTabUI().e;
    }

    public static LauncherUI getInstance() {
        ArrayList arrayList = y;
        if (!arrayList.isEmpty()) {
            return (LauncherUI) arrayList.get(0);
        }
        boolean z3 = y8.a;
        Log.e("MicroMsg.LauncherUI", "LauncherUI instances should not be empty. %s", new com.tencent.mm.sdk.platformtools.c4());
        return null;
    }

```

## LauncherUI.java:587-592

```java

    public MMFragment getCurrentFragmet() {
        NewChattingTabUI newChattingTabUI = this.chattingTabUI;
        BaseChattingUIFragment baseChattingUIFragment = !newChattingTabUI.k ? newChattingTabUI.o : null;
        return baseChattingUIFragment == null ? super/*com.tencent.mm.ui.MMFragmentActivity*/.getCurrentFragmet() : baseChattingUIFragment;
    }
```

## MainTabUI.java:856-858

```java
    public MMFragment g() {
        return (MMFragment) this.o.get(Integer.valueOf(this.e));
    }

```

## MvvmAddressUIFragment.java:532-552

```java
    public void w0(Bundle bundle) {
        t3 t3Var;
        cd cdVar;
        com.tencent.mm.ui.contact.n0 n0Var;
        k1 k1Var;
        View view;
        Log.i("MicroMsg.Mvvm.MvvmAddressUIFragment", "onTabCreate");
        u0 u0Var = (u0) this.o.getValue();
        u0Var.getClass();
        u0Var.a = md.c();
        u0Var.b = "MvvmAddressUI";
        String uuid = UUID.randomUUID().toString();
        kotlin.jvm.internal.o.g(uuid, "toString(...)");
        u0Var.c = uuid;
        L0();
        Activity context = getContext();
        if (context != null && a4.c(context) && (view = getView()) != null) {
            view.setBackgroundColor(context.getColor(2131099733));
        }
        View view2 = getView();
        WxRecyclerView wxRecyclerView = view2 != null ? (WxRecyclerView) view2.findViewById(2131362403) : null;
```
