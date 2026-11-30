package com.nice.mm.runtime.host.groupstatistics;

import android.database.Cursor;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Explicit JVM Cursor boundary; SQL is executed verbatim by local Python SQLite. */
public final class SqliteDatabase implements GroupStatisticsQuery.Database, ReferenceSource.Database {
    public int opened, closed, reads, barriers;
    public boolean lastChatroomValueNull;
    public int lastChatroomValueChars = -1;
    public int lastChatroomValueUtf8Bytes = -1;
    public final List<String> statements = new ArrayList<>();
    @Override public void requireCurrent() { barriers++; }
    @Override public Cursor query(String sql, String[] arguments) throws Exception {
        reads++; statements.add(sql);
        List<Object[]> result = execute(sql, arguments);
        if (sql.contains("FROM chatroom") && !result.isEmpty()) {
            Object value = result.get(0)[0];
            lastChatroomValueNull = value == null;
            if (value instanceof String text) {
                lastChatroomValueChars = text.length();
                lastChatroomValueUtf8Bytes = text.getBytes(StandardCharsets.UTF_8).length;
            } else {
                lastChatroomValueChars = -1;
                lastChatroomValueUtf8Bytes = -1;
            }
        }
        return rows(result, () -> closed++);
    }
    @Override public Cursor rawQuery(String sql, String[] arguments) throws Exception { return query(sql, arguments); }
    public List<Object[]> execute(String sql, String... arguments) throws Exception {
        Process process = new ProcessBuilder("python3", System.getProperty("statistics.bridge"),
                System.getProperty("statistics.database")).redirectErrorStream(true).start();
        StringBuilder output = new StringBuilder();
        Thread reader = new Thread(() -> {
            try (InputStream stream = process.getInputStream()) {
                output.append(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException failure) {
                output.append("\\n[fixture reader error] ").append(failure.getClass().getSimpleName());
            }
        }, "group-statistics-fixture-reader");
        reader.setDaemon(true);
        reader.start();
        try (var input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8))) {
            input.write(encode(sql)); input.newLine();
            if (arguments != null) for (String argument : arguments) { input.write(encode(argument)); input.newLine(); }
        }
        if (!process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) {
            process.destroyForcibly();
            process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS);
            reader.join(2000);
            throw new IllegalStateException("Synthetic SQLite bridge timed out");
        }
        reader.join(2000);
        if (reader.isAlive()) throw new IllegalStateException("Synthetic SQLite bridge output did not close");
        if (process.exitValue() != 0)
            throw new IllegalStateException("Synthetic SQLite bridge failed: " + output);
        var rows = new ArrayList<Object[]>();
        for (String line : output.toString().split("\\R")) {
            if (line.isEmpty()) continue;
            String[] values = line.split("\\t", -1);
            Object[] row = new Object[values.length];
            for (int index = 0; index < values.length; index++) {
                String value = values[index];
                row[index] = value.equals("N") ? null : value.charAt(0) == 'B' ?
                        Base64.getDecoder().decode(value.substring(1)) :
                        new String(Base64.getDecoder().decode(value.substring(1)), StandardCharsets.UTF_8);
            }
            rows.add(row);
        }
        return rows;
    }
    private static String encode(String text) { return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)); }
    public Cursor rows(List<Object[]> rows, Runnable close) {
        opened++;
        return new Cursor() {
            int index = -1;
            boolean finished;
            public boolean moveToFirst() { index = 0; return !rows.isEmpty(); }
            public boolean moveToNext() { return ++index < rows.size(); }
            public boolean isNull(int column) { return rows.get(index)[column] == null; }
            public String getString(int column) { return (String) rows.get(index)[column]; }
            public byte[] getBlob(int column) { return (byte[]) rows.get(index)[column]; }
            public int getInt(int column) { return Integer.parseInt(getString(column)); }
            public void close() { if (!finished) { finished = true; close.run(); } }
        };
    }
}
