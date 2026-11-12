package qn;

/** Protocol 119 boundary; fields follow the retained 3180 declarations. */
public class o extends com.tencent.mm.modelbase.m1 {
    public final Data e = new Data();
    public int dispatchCalls, endCalls;

    public static class Data {
        public final Req a = new Req();
        public final Res b = new Res();
    }

    public static class Req {
        public final Body a = new Body();
    }

    public static class Body {
        public final java.util.List<Item> f = new java.util.ArrayList<>();
    }

    public static class Item {
        public Object d;
        public int e;

        public Item(String id) {
            d = id;
        }
    }

    public static class Res {
        public final Response a = new Response();

        public int getRetCode() {
            return 0;
        }
    }

    public static class Response {
        public Object i = "created@chatroom";
        public int g = 1;
        public final java.util.List<Item> h = new java.util.ArrayList<>();
    }

    public int doScene(com.tencent.mm.network.s queue, com.tencent.mm.modelbase.u0 callback) {
        dispatchCalls++;
        return 0;
    }

    public void onGYNetEnd(
            int a, int b, int c, String message, com.tencent.mm.network.y0 response, byte[] bytes) {
        endCalls++;
    }
}
