package gp0;

/** Exact 3180 reflection shape; actual SQL runs in local SQLite, never a WeChat database. */
public final class j1 {
    public static final Storage storage = new Storage();
    public static Storage x() { return storage; }
    public static final class Storage { public volatile DB f = new DB(); }
    public static final class DB {
        public volatile String accountOverride;
        public volatile boolean failPage, nullPage, switchDuringPage, switchDatabaseDuringPage, missingLabels, blockMembers;
        public volatile java.util.concurrent.CountDownLatch entered, release;
        public final java.util.concurrent.atomic.AtomicInteger opened = new java.util.concurrent.atomic.AtomicInteger();
        public final java.util.concurrent.atomic.AtomicInteger closed = new java.util.concurrent.atomic.AtomicInteger();
        public final java.util.List<String> pageCursors = new java.util.concurrent.CopyOnWriteArrayList<>();
        public android.database.Cursor B(String sql, String[] args) {
            boolean page = sql.contains("ORDER BY c.username");
            if (page || blockMembers && sql.startsWith("SELECT substr(memberlist")) {
                if (entered != null) entered.countDown();
                if (release != null) try {
                    if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("fixture timeout");
                } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }
            if (page) {
                pageCursors.add(args[0]);
                if (failPage) throw new IllegalStateException("fixture query failure");
                if (nullPage) return null;
            }
            if (missingLabels && sql.contains("ContactLabel")) throw new IllegalStateException("fixture missing optional label table");
            java.util.List<String[]> rows;
            if (sql.contains("FROM userinfo") && !page && accountOverride != null)
                rows = java.util.Collections.singletonList(new String[]{accountOverride});
            else rows = query(sql, args);
            if (page && switchDuringPage) accountOverride = "bob";
            if (page && switchDatabaseDuringPage) storage.f = new DB();
            opened.incrementAndGet();
            return new android.database.Cursor() {
                int position = -1;
                public boolean moveToFirst() { position = 0; return !rows.isEmpty(); }
                public boolean moveToNext() { return ++position < rows.size(); }
                public boolean isNull(int column) { return rows.get(position)[column] == null; }
                public String getString(int column) { return rows.get(position)[column]; }
                public byte[] getBlob(int column) { return null; }
                public int getColumnIndexOrThrow(String name) { throw new UnsupportedOperationException("unused fixture column"); }
                public void close() { closed.incrementAndGet(); }
            };
        }
        public static java.util.List<String[]> query(String sql, String... args) {
            try {
                var command = new java.util.ArrayList<String>();
                command.add("python3"); command.add(System.getProperty("contacts.query"));
                command.add(System.getProperty("contacts.database")); command.add(sql);
                java.util.Collections.addAll(command, args);
                Process process = new ProcessBuilder(command).start();
                String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                String errors = new String(process.getErrorStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                if (!process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS) || process.exitValue() != 0)
                    throw new IllegalStateException("SQLite bridge failed: " + errors);
                var rows = new java.util.ArrayList<String[]>();
                for (String line : output.split("\\R")) {
                    if (line.isEmpty()) continue;
                    String[] values = line.split("\\t", -1);
                    for (int index = 0; index < values.length; index++) values[index] = values[index].equals("~") ? null :
                            new String(java.util.Base64.getDecoder().decode(values[index]), java.nio.charset.StandardCharsets.UTF_8);
                    rows.add(values);
                }
                return rows;
            } catch (Exception failure) { throw new IllegalStateException("Fixture query failed", failure); }
        }
        public static void execute(String sql, String... args) { query(sql, args); }
    }
}
