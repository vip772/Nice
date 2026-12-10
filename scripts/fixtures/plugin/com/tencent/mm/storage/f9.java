package com.tencent.mm.storage;

/** 3180 signature double; write outcome and persisted cursor rows are supplied independently. */
public final class f9 {
    public qf5.k0 r;
    public String partition = "message";
    public int writes, partitions;
    public long result;
    public f9(qf5.k0 database) { r = database; }
    public long Bb(e9 message, boolean notify) { writes++; return result; }
    public String Ya(long id, String talker) { partitions++; return partition; }
    public String Za(String talker) { partitions++; return partition; }
}
