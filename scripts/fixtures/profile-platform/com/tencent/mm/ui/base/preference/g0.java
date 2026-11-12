package com.tencent.mm.ui.base.preference;

public final class g0 implements q {
    public final java.util.List<Preference> entries = new java.util.ArrayList<>();

    public g0() {
        Preference p = new Preference(new android.content.Context());
        p.J("room_name");
        p.S("群聊名称");
        entries.add(p);
    }

    public Preference h(String key) {
        return entries.stream().filter(p -> key.equals(p.q)).findFirst().orElse(null);
    }

    public int m(String key) {
        for (int i = 0; i < entries.size(); i++) if (key.equals(entries.get(i).q)) return i;
        return -1;
    }

    public int notifications;

    public void d(Preference value, int index) {
        entries.add(index, value);
        notifyDataSetChanged();
    }

    public boolean u(Preference value) {
        boolean removed = entries.remove(value);
        if (removed) notifyDataSetChanged();
        return removed;
    }

    public void notifyDataSetChanged() {
        notifications++;
    }
}
