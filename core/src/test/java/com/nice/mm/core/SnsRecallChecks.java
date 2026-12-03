package com.nice.mm.core;

import com.nice.mm.core.feature.SnsRecallSql;
import com.nice.mm.core.feature.SnsWire;
import java.util.Arrays;

/** Preserve payload and SQL semantics at malformed, repeated and literal boundaries. */
public final class SnsRecallChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        byte[] source = {8, 7, 42, 3, 'a', 'b', 'c', 0x48, 0x31, 0x61, 1, 2, 3, 4, 5, 6, 7, 8};
        byte[] old = source.clone();
        SnsWire wire = SnsWire.parse(source);
        check(wire != null && wire.text(5).equals("abc") && wire.number(1) == 7L);
        byte[] marked = wire.withText(5, "[已删除] abc");
        check(Arrays.equals(source, old));
        check(SnsWire.parse(marked).text(5).equals("[已删除] abc"));
        check(Arrays.equals(Arrays.copyOfRange(source, 7, source.length),
                Arrays.copyOfRange(marked, marked.length - (source.length - 7), marked.length)));
        check(SnsWire.parse(new byte[]{8, 1}).withText(5, "") != null);
        check(SnsWire.parse(new byte[]{42, 1, 97, 42, 1, 98}).withText(5, "ambiguous") == null);
        check(SnsWire.parse(new byte[]{42, (byte)255}) == null);
        check(SnsWire.parse(new byte[]{15}) == null);
        check(SnsWire.parse(new byte[]{0}) == null);
        check(SnsWire.parse(new byte[SnsWire.MAX_BYTES + 1]) == null);
        byte[] invalidUtf8 = {42, 1, (byte)255};
        check(SnsWire.parse(invalidUtf8).text(5) == null);
        String timeline = "SELECT *,rowid FROM SnsInfo WHERE (sourceType & 2 != 0) ORDER BY snsId DESC";
        String rewritten = SnsRecallSql.rewrite(timeline);
        check(rewritten.contains("(1=1)") && !rewritten.contains("sourceType & 2"));
        check(SnsRecallSql.rewrite(rewritten).equals(rewritten));
        String profile = "select * from SnsInfo WHERE userName='(sourceType & 2 != 0)' AND (sourceType in (4,8)) AND (sourceType & 128 != 0) AND (snsId >= 1)";
        rewritten = SnsRecallSql.rewrite(profile);
        check(rewritten.contains("userName='(sourceType & 2 != 0)'") && rewritten.contains("sourceType in (2,0,4,8)"));
        check(rewritten.contains("(1=1 or snsId >= 1)") && rewritten.contains("AND (1=1)"));
        // 3180 Improve getPageList uses rowid first and closes the bit expression before <>.
        String improve = "SELECT rowid, * FROM SnsInfo WHERE (SnsInfo.sourceType & 2) <> 0 ORDER BY SnsInfo.createTime DESC LIMIT 10 OFFSET 0";
        String improveVisible = "SELECT rowid, * FROM SnsInfo WHERE (1=1) ORDER BY SnsInfo.createTime DESC LIMIT 10 OFFSET 0";
        check(SnsRecallSql.rewrite(improve).equals(improveVisible), "3180 Improve timeline query must retain cached rows");
        check(SnsRecallSql.rewrite(improveVisible).equals(improveVisible));
        String bounded = "SELECT rowid, * FROM SnsInfo WHERE ((SnsInfo.sourceType & 2) <> 0 AND SnsInfo.stringSeq <= ?) AND SnsInfo.stringSeq >= ? ORDER BY SnsInfo.createTime DESC LIMIT 2 OFFSET 1";
        check(SnsRecallSql.rewrite(bounded).equals("SELECT rowid, * FROM SnsInfo WHERE ((1=1) AND SnsInfo.stringSeq <= ?) AND SnsInfo.stringSeq >= ? ORDER BY SnsInfo.createTime DESC LIMIT 2 OFFSET 1"));
        check(SnsRecallSql.rewrite(improve.replace("rowid, *", "*,rowid")).equals(improveVisible.replace("rowid, *", "*,rowid")));
        check(SnsRecallSql.rewrite(timeline.replace("*,rowid", "rowid, *")).equals("SELECT rowid, * FROM SnsInfo WHERE (1=1) ORDER BY snsId DESC"));
        String literal = "SELECT rowid, * FROM SnsInfo WHERE note='it''s (SnsInfo.sourceType & 2) <> 0' AND (SnsInfo.sourceType & 2) <> 0";
        check(SnsRecallSql.rewrite(literal).equals("SELECT rowid, * FROM SnsInfo WHERE note='it''s (SnsInfo.sourceType & 2) <> 0' AND (1=1)"));
        check(SnsRecallSql.rewrite(improve.toLowerCase(java.util.Locale.ROOT)).equals(improveVisible.toLowerCase(java.util.Locale.ROOT)));
        check(SnsRecallSql.rewrite(improve.replace("FROM SnsInfo", "FROM main.SnsInfo")).equals(improveVisible.replace("FROM SnsInfo", "FROM main.SnsInfo")));
        for (String other : new String[]{"SELECT * FROM rconversation WHERE (sourceType & 2 != 0)",
                "SELECT * FROM SnsInfoBackup WHERE (sourceType & 2 != 0)",
                "DELETE FROM SnsInfo WHERE (sourceType & 2 != 0)",
                "SELECT * FROM SnsInfo WHERE userName='unterminated",
                "SELECT * FROM SnsInfo; DELETE FROM message",
                "SELECT * FROM SnsInfo /* (sourceType & 2 != 0) */",
                improve.replace("SnsInfo WHERE", "rconversation WHERE"),
                improve.replace("SnsInfo WHERE", "SnsInfoBackup WHERE"),
                improve.replace("rowid, *", "content"),
                improve.replace("SnsInfo.sourceType", "other.sourceType"),
                improve.replace("sourceType & 2", "sourceType & 4"),
                improve.replace("<> 0", "<> 1"),
                improve.replace("<> 0", "<> 0.5"),
                improve.replace("<> 0", "<> 0 + 1"),
                improve + ";",
                improve + " -- (SnsInfo.sourceType & 2) <> 0",
                improve + " /* comment */",
                improve + "\u0001",
                improve + " ".repeat(16 * 1024)}) {
            check(SnsRecallSql.rewrite(other).equals(other));
        }
        check(SnsRecallSql.rewrite(null) == null);
        System.out.println("PASS SNS wire malformed/duplicate/UTF8/unknown field preservation; timeline/profile literal-safe and idempotent SQL transformations, disjoint-table pass-through");
    }
}
