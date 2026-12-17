package com.nice.mm.core;

import com.nice.mm.core.xiaowei.QuoteXiaoweiCommand;
import com.nice.mm.core.xiaowei.QuoteXiaoweiOperation;
import com.nice.mm.core.xiaowei.QuoteXiaoweiOperation.State;

public final class QuoteXiaoweiChecks {
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }
    public static void main(String[] args) {
        check(!QuoteXiaoweiCommand.matches(null) && !QuoteXiaoweiCommand.matches("普通引用"), "Ordinary text passes through");
        check(!QuoteXiaoweiCommand.matches("小薇修改") && !QuoteXiaoweiCommand.matches("小薇2 修改"), "Exact command boundary");
        check(!QuoteXiaoweiCommand.matches("小薇") && !QuoteXiaoweiCommand.matches("#小薇 修改"), "Name and old prefix pass through");
        check("把 A  B 改成 C".equals(QuoteXiaoweiCommand.prompt("小薇　 把 A  B 改成 C", 2048)), "Internal spaces retained");
        check(QuoteXiaoweiCommand.matches("小薇 ") && QuoteXiaoweiCommand.prompt("小薇 ", 2048) == null,
                "Blank command is recognized and consumed");
        check("保留人物\n修改背景".equals(QuoteXiaoweiCommand.prompt("小薇 \t保留人物\n修改背景  ", 2048)), "Complete multiline problem");
        check(QuoteXiaoweiCommand.prompt("小薇 " + "a".repeat(2049), 2048) == null, "Question capacity is explicit");
        for (int cycle = 0; cycle < 20; cycle++) {
            var source = new QuoteXiaoweiOperation.Source("fixed@chatroom", 100, 900);
            var op = new QuoteXiaoweiOperation("operation-" + cycle, "account-a", source, "改成蓝色");
            check(op.snapshot().state() == State.PREPARING && op.snapshot().revision() == 1, "New operation starts preparing");
            check(!op.ready(), "Result cannot precede media preparation");
            check(op.processing() && !op.processing() && op.ready(), "Only one processing and ready transition");
            int ready = op.snapshot().revision();
            check(!op.beginSend("old-operation", ready, "account-a") && !op.beginSend(op.id(), ready, "account-b"),
                    "Operation and account changes cannot send");
            check(!op.beginSend(op.id(), ready - 1, "account-a"), "Stale page revision cannot send");
            check(op.beginSend(op.id(), ready, "account-a") && !op.beginSend(op.id(), ready, "account-a"), "Double tap admits one send");
            check(!op.sent() && op.dispatch() && !op.dispatch(), "Native entry is attempted at most once");
            check(op.source().talker().equals("fixed@chatroom") && op.source().localId() == 100
                    && op.source().serverId() == 900, "Fixed source identity cannot follow foreground chat");
            if (cycle % 2 == 0) {
                check(op.sent() && !op.sent() && !op.fail(), "Confirmed native handoff is terminal");
            } else {
                check(op.fail() && op.snapshot().attempted() && !op.ready()
                        && !op.beginSend(op.id(), op.snapshot().revision(), "account-a"), "Unknown send is never retried");
            }
            check(op.close() && !op.close() && !op.ready() && !op.sent(), "Close is idempotent and isolates late results");
        }
        var canceled = new QuoteXiaoweiOperation("cancel", "account-a",
                new QuoteXiaoweiOperation.Source("private-friend", 10, 20), "改色");
        check(canceled.close() && !canceled.processing() && !canceled.fail(), "Late media callback cannot revive a closed operation");
        System.out.println("PASS quote command and fixed-recipient transaction: " + assertions + " assertions");
    }
}
