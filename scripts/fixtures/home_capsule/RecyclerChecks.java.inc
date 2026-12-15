    private static void recycler() throws Throwable {
        Method target = ip5.o.class.getDeclaredMethod("h", qw5.s0.class, qw5.c.class,
                int.class, int.class, boolean.class, List.class);
        for (int style : new int[]{HomeCapsuleSettings.CAPSULE, HomeCapsuleSettings.CARD})
                for (int strength = 0; strength <= 4; strength++)
                for (boolean glass : new boolean[]{false, true}) try (Run run = new Run()) {
            var list = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(run.activity);
            var adapter = new ip5.v(); list.adapter = adapter;
            for (boolean top : new boolean[]{true, true, false, false, true}) adapter.I.r.add(new cp5.a0(top));
            ((ViewGroup) run.activity.getWindow().getDecorView()).addView(list);
            run.values.put(HomeCapsuleSettings.STYLE.id(), style);
            run.values.put(HomeCapsuleSettings.SHADOW.id(), strength);
            run.values.put(HomeCapsuleSettings.GLASS.id(), glass);
            List<View> rows = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                View row = run.row(); row.setTag(0x7f0a16b3, i); list.addView(row); rows.add(row);
            }
            run.apply(true); run.healthy();
            check(rows.stream().allMatch(r -> r.getTag(TAG) != null), "Recycler existing children adopted on late install");
            var converter = new ip5.o();
            for (int i = 0; i < 5; i++) {
                View row = rows.get(i); var holder = new qw5.s0(); holder.itemView = row; holder.f = adapter; holder.m = list;
                Object state = row.getTag(TAG);
                for (int round = 0; round < 20; round++) {
                    Object result = run.invoke(target, converter, new Object[]{holder,adapter.I.r.get(i),i,0,false,List.of()}, () -> null);
                    check(result == null && row.getTag(TAG) == state, "Recycler native void result and stable row owner");
                }
                var outline = new Outline(); var rect = new Rect(); row.getOutlineProvider().getOutline(row, outline); outline.getRect(rect);
                boolean first = style == HomeCapsuleSettings.CAPSULE || i == 0 || i == 2 || i == 4;
                boolean last = style == HomeCapsuleSettings.CAPSULE || i == 1 || i == 3 || i == 4;
                check((rect.top == 4) == first && (rect.bottom == 76) == last, "Recycler grouping uses native ordered pinned source");
            }
            var stale = rows.get(0).layouts.iterator().next();
            run.apply(false);
            for (View row : rows) check(row.getTag(TAG) == null && row.getOverlay().drawables.isEmpty(), "Recycler restores every row on close");
            check(list.getOverlay().drawables.isEmpty(), "Recycler restores list shadows");
            stale.onLayoutChange(rows.get(0),0,0,800,80,0,0,400,80);
            check(rows.get(0).getTag(TAG) == null, "Recycler stale callbacks cannot revive closed owner");
            run.apply(true); run.healthy();
            list.adapter = new androidx.recyclerview.widget.f2();
            run.apply(false); run.apply(true);
            check(rows.stream().allMatch(r -> r.getTag(TAG) == null), "Recycler unrelated adapter remains native");
        }
        try (Run run = new Run()) {
            run.values.put(HomeCapsuleSettings.STYLE.id(), HomeCapsuleSettings.CARD);
            run.values.put(HomeCapsuleSettings.SHADOW.id(), 2);
            run.apply(true);
            View row = run.row(); run.list.addView(row); run.bind("cp5.a1", row);
            Object state = row.getTag(TAG);
            var list = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(run.activity);
            var adapter = new ip5.v(); adapter.I.r.add(new cp5.a0(true)); adapter.I.r.add(new cp5.a0(true)); list.adapter = adapter;
            ((ViewGroup) run.activity.getWindow().getDecorView()).addView(list);
            run.list.removeView(row); list.addView(row); row.setTag(0x7f0a16b3, 0);
            var holder = new qw5.s0(); holder.itemView = row; holder.f = adapter; holder.m = list;
            run.invoke(target, new ip5.o(), new Object[]{holder,adapter.I.r.get(0),0,0,false,List.of()}, () -> null);
            check(row.getTag(TAG) == state && run.list.getOverlay().drawables.isEmpty()
                    && list.getOverlay().drawables.size() == 1, "ListView to Recycler migration keeps owner and moves shadow");
            var outline = new Outline(); var bounds = new Rect(); row.getOutlineProvider().getOutline(row, outline); outline.getRect(bounds);
            check(bounds.bottom > row.getHeight(), "Recycler native source initially joins next pinned row");
            adapter.I.r.get(1).q = false;
            list.attached = false;
            for (var listener : List.copyOf(list.attaches)) listener.onViewDetachedFromWindow(list);
            list.attached = true;
            ui(() -> { for (var listener : List.copyOf(list.attaches)) listener.onViewAttachedToWindow(list); });
            row.getOutlineProvider().getOutline(row, outline); outline.getRect(bounds);
            check(bounds.bottom == 76, "Recycler reattach rereads changed native snapshot");
            var stale = list.attaches.iterator().next();
            run.apply(false);
            check(list.attaches.isEmpty() && ((View) run.list).attaches.isEmpty() && row.layouts.isEmpty(), "Mixed lists release all attach and layout registrations");
            stale.onViewAttachedToWindow(list);
            check(row.getTag(TAG) == null && list.getOverlay().drawables.isEmpty(), "Recycler stale attach cannot revive closed generation");
        }
        try (Run run = new Run()) {
            run.apply(true); View first = run.row(); run.bind("cp5.a1", first);
            var list = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(run.activity);
            var adapter = new ip5.v(); list.adapter = adapter;
            var holder = new qw5.s0(); holder.itemView = run.row(); holder.f = adapter; holder.m = list;
            run.invoke(target,new ip5.o(),new Object[]{holder,new cp5.a0(false),0,0,false,List.of()},()->null);
            run.healthy();
            var third = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(run.activity);
            holder = new qw5.s0(); holder.itemView = run.row(); holder.f = adapter; holder.m = third;
            View rejected = holder.itemView;
            run.invoke(target,new ip5.o(),new Object[]{holder,new cp5.a0(false),0,0,false,List.of()},()->null);
            check(!run.context.isActive() && rejected.getTag(TAG) == null && first.getTag(TAG) == null,
                    "ListView and Recycler share unchanged two-list budget and fail with complete rollback");
            check(list.attaches.isEmpty() && ((View) run.list).attaches.isEmpty(), "Mixed-list overflow releases registrations");
        }
        try (Run run = new Run()) {
            run.apply(true); var list = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(run.activity);
            var holder = new qw5.s0(); holder.itemView = run.row(); holder.f = new ip5.v(); holder.m = list;
            RuntimeException expected = new RuntimeException("native");
            try { run.invoke(target,new ip5.o(),new Object[]{holder,new cp5.a0(false),0,0,false,List.of()},()->{throw expected;}); throw new AssertionError("expected"); }
            catch (RuntimeException actual) { check(actual == expected && holder.itemView.getTag(TAG) == null, "Recycler host exception identity/no post-write"); }
            run.healthy();
        }
        System.out.println("PASS Recycler exact bind/replay, styles/shadow/glass, native pinned snapshot and reattach, mixed-list migration/capacity, native once/exception, restoration and stale isolation");
    }
