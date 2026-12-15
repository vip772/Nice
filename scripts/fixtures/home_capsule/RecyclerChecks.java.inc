    private static FeatureEnvironment sharedFixture() {
        return new FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220, Set.of(
                com.nice.mm.core.host.HostCapability.HOME_CAPSULE_LIST,
                com.nice.mm.core.host.HostCapability.HOME_TEXT_COLOR,
                com.nice.mm.core.host.HostCapability.HOME_EXTENSION,
                com.nice.mm.core.host.HostCapability.FOUR_PAGE_IMMERSIVE,
                com.nice.mm.core.host.HostCapability.DIRECTORY,
                com.nice.mm.core.host.HostCapability.DEX));
    }
    private static void recycler() throws Throwable {
        Method target = ip5.o.class.getDeclaredMethod("h", qw5.s0.class, qw5.c.class,
                int.class, int.class, boolean.class, List.class);
        Method listTarget = binding("cp5.a1");
        check(SharedHomeSurfaceTargets.accepts(listTarget, "home_extension")
                && !SharedHomeSurfaceTargets.accepts(target, "home_extension")
                && !SharedHomeSurfaceTargets.acceptsAfter(target, "home_extension"), "Header only shares ListView");
        check(!SharedHomeSurfaceTargets.accepts(listTarget, "four_page_immersive")
                && SharedHomeSurfaceTargets.acceptsAfter(listTarget, "four_page_immersive"), "Immersive observes success only");
        for (boolean headerFirst : new boolean[]{false, true}) for (boolean closeHeader : new boolean[]{false,true}) {
            try (Run run = new Run(true)) {
                var trace = new ArrayList<String>();
                run.register("home_extension", ctx -> ctx.modify(listTarget, call -> {
                    trace.add("header"); Object value = call.proceed(); trace.add("return"); return value;
                }));
                run.register("four_page_immersive", ctx -> ctx.after(listTarget, call -> trace.add("immersive")));
                run.register("home_text_color", ctx -> ctx.modify(listTarget, call -> {
                    trace.add("colour"); Object value = call.proceed(); trace.add("coloured"); return value;
                }));
                View row = run.row();
                for (int cycle = 0; cycle < 20; cycle++) {
                    run.values.put(HomeExtensionSettings.ENABLED.id(), headerFirst);
                    run.values.put(ImmersiveSettings.ENABLE.id(), !headerFirst);
                    run.apply(false);
                    run.values.put(HomeExtensionSettings.ENABLED.id(), true);
                    run.values.put(ImmersiveSettings.ENABLE.id(), true);
                    run.values.put(HomeTextColorSettings.ENABLED.id(), true);
                    run.apply(true); run.healthy();
                    trace.clear();
                    run.invoke(listTarget, new cp5.a1(), new Object[]{0, row, run.list}, () -> { trace.add("native"); return row; });
                    check(trace.equals(List.of("header", "colour", "native", "immersive", "coloured", "return")), "Shared binding order " + trace);
                    run.values.put((closeHeader ? HomeExtensionSettings.ENABLED : ImmersiveSettings.ENABLE).id(), false);
                    run.flush(); trace.clear(); run.bind("cp5.a1", row);
                    check(trace.contains("header") != closeHeader && trace.contains("immersive") == closeHeader,
                            "Independent observer/modifier removal");
                    run.values.put(HomeExtensionSettings.ENABLED.id(), false);
                    run.values.put(ImmersiveSettings.ENABLE.id(), false);
                    run.values.put(HomeTextColorSettings.ENABLED.id(), false);
                    run.apply(false);
                    check(nativeHooks.isEmpty() && run.errors.isEmpty(), "No shared binding residue");
                }
            }
        }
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
