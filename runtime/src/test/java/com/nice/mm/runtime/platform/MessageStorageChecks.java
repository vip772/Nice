package com.nice.mm.runtime.platform;
public final class MessageStorageChecks {
    public interface Contract { }
    public static final class Implementation implements Contract {
        public Object lj() { return stored; }
    }
    private static Object stored = new Object();
    private static Object receiver = new Implementation();
    public static Object service(Class<?> key) {
        if (key != Contract.class) throw new AssertionError("Implementation key rejected");
        return receiver;
    }
    public static void run() throws Exception {
        var getter = MessageStorageChecks.class.getMethod("service", Class.class);
        var adapter = new MessageStorage(Contract.class, Implementation.class, getter);
        if (adapter.get() != stored) throw new AssertionError();
        Object next = new Object(); stored = next;
        if (adapter.get() != next) throw new AssertionError("Stale storage");
        receiver = null;
        try { adapter.get(); throw new AssertionError(); } catch (IllegalStateException expected) { }
        receiver = new Object();
        try { adapter.get(); throw new AssertionError(); } catch (IllegalStateException expected) { }
        receiver = new Implementation(); stored = null;
        try { adapter.get(); throw new AssertionError(); } catch (IllegalStateException expected) { }
        try { new MessageStorage(Implementation.class, Implementation.class, getter); throw new AssertionError(); }
        catch (NoSuchMethodException expected) { }
        System.out.println("PASS: message service interface key, fresh lookup, unavailable/wrong service and null storage");
    }
}
