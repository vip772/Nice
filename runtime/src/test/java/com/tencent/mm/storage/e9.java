package com.tencent.mm.storage;
public class e9 {
    public String field_talker, field_content, field_reserved;
    public boolean q;
    public static boolean migratedReserved = true;
    public static int reservedSetterCalls;
    public long field_msgId, field_msgSvrId;
    public int field_type, field_isSend;
    public void setType(int type) { field_type = type; }
    public void k1(int value) { }
    public void v3() { }
    public long field_createTime;
    public void r1(String value) {
        reservedSetterCalls++;
        if (migratedReserved) return;
        field_reserved = value; q = true;
    }
}
