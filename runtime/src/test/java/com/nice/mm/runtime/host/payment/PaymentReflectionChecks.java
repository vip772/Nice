package com.nice.mm.runtime.host.payment;

/** Reflection dispatch must never repeat a constructor or call after host failure. */
public final class PaymentReflectionChecks {
    private PaymentReflectionChecks() { }
    public static class Parent { private String inherited = "value"; private int plus(int n) { return n + 1; } }
    public static final class Fixture extends Parent {
        static int calls;
        private Fixture(int value) { calls++; if (value < 0) throw new IllegalArgumentException(); }
        private static int twice(int value) { calls++; if (value < 0) throw new IllegalStateException(); return value * 2; }
        private static void ambiguous(String value) { calls++; }
        private static void ambiguous(Integer value) { calls++; }
    }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void run() throws Exception {
        Fixture.calls = 0;
        Object fixture = PaymentReflection.newInstanceByArgs(Fixture.class, 1);
        check(Fixture.calls == 1);
        check(PaymentReflection.readField(fixture, "inherited").equals("value"));
        check(PaymentReflection.readField(fixture, "missing") == null);
        check(PaymentReflection.invokeMethod(fixture, "plus", 2).equals(3));
        check(PaymentReflection.invokeStaticMethod(Fixture.class, "twice", 2).equals(4));
        try { PaymentReflection.invokeStaticMethod(Fixture.class, "twice", -1); throw new AssertionError(); }
        catch (IllegalStateException expected) { check(Fixture.calls == 3); }
        try { PaymentReflection.newInstanceByArgs(Fixture.class, -1); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { check(Fixture.calls == 4); }
        try { PaymentReflection.invokeStaticMethod(Fixture.class, "ambiguous", new Object[]{null}); throw new AssertionError(); }
        catch (NoSuchMethodException expected) { check(Fixture.calls == 4); }
        check(PaymentReflection.findDeclaredMethod(Fixture.class, "twice", int.class) != null);
        System.out.println("PASS: payment reflection inherited/private access, primitive dispatch, null ambiguity rejection, host and constructor failure execute once");
    }
}