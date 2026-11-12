package qn;

public final class w extends com.tencent.mm.modelbase.m1 {
    public final Data d = new Data();
    public final End e = new End();
    public final String group;
    public int hostCalls;

    public static class Data {
        public final Req a = new Req();
        public final Res b = new Res();
    }

    public static class Req {
        public final Body a = new Body();
    }

    public static class Body {
        public int e = 1;
    }

    public static class Res {
        public final Response a = new Response();
    }

    public static class Response {
        public final Rows f = new Rows();
    }

    public static class Rows {
        public java.util.Collection<Row> e = new java.util.ArrayList<>();
    }

    public static class Row {
        public String d;
        public int v;

        public Row(String id, int time) {
            d = id;
            v = time;
        }
    }

    public static class End {
        public int calls;

        public void onSceneEnd(int a, int b, String c, com.tencent.mm.modelbase.m1 scene) {
            calls++;
        }
    }

    public w(String group, int flags) {
        this.group = group;
    }

    public void onGYNetEnd(
            int a, int b, int c, String message, com.tencent.mm.network.y0 response, byte[] bytes) {
        hostCalls++;
    }
}
