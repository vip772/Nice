package com.tencent.mm.ui.chatting.viewitems;
/** 3180 ps.c() contract: the tag has no field assignable to e9. Bodies are explicit doubles. */
public class ps {
    private final Holder state;
    private static final class Holder { final com.tencent.mm.storage.e9 value; Holder(com.tencent.mm.storage.e9 v){value=v;} }
    public ps(com.tencent.mm.storage.e9 value){state=new Holder(value);}
    public com.tencent.mm.storage.e9 c(){return state.value;}
}
