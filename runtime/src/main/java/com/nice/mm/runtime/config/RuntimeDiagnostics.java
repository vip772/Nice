package com.nice.mm.runtime.config;

import android.content.Context;
import android.os.Bundle;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Private, bounded load/error evidence. No chat data, arbitrary exception messages or routine events. */
public final class RuntimeDiagnostics {
    private static final Object LOCK = new Object();
    private static final int MAX_EVENTS = 64;
    private static final int MAX_BYTES = 64 * 1024;
    private static final String[] FIELDS = {"framework", "frameworkVersion", "frameworkCode", "api",
            "properties", "hostName", "hostPackage", "hostVersion", "hostCode", "process",
            "targetSdk", "minSdk", "uid", "source", "abi", "android", "sdk", "startupMillis", "configMillis", "featureMillis"};
    private final AtomicFile file;

    public RuntimeDiagnostics(Context context) {
        file = new AtomicFile(new File(context.getFilesDir(), "runtime-status.json"));
    }

    void report(Bundle report, boolean loggingEnabled) throws IOException {
        String event = report.getString("event", "");
        if (!event.equals("loaded") && !event.equals("error")) throw new IllegalArgumentException("Unsupported event");
        synchronized (LOCK) {
            try {
                JSONObject root = read();
                JSONObject status = root.optJSONObject("status");
                if (status == null) status = new JSONObject();
                for (String field : FIELDS) {
                    String value = report.getString(field);
                    if (value != null) status.put(field, bounded(value, 512));
                }
                long now = System.currentTimeMillis();
                status.put("lastReport", now);
                status.put("state", event.equals("loaded") ? "已加载" : "加载或功能异常");
                root.put("status", status);
                if (loggingEnabled) {
                    JSONArray events = root.optJSONArray("events");
                    if (events == null) events = new JSONArray();
                    JSONArray next = new JSONArray();
                    for (int i = Math.max(0, events.length() - MAX_EVENTS + 1); i < events.length(); i++)
                        next.put(events.getString(i));
                    String detail = event.equals("loaded") ? "模块加载成功" +
                            (report.getString("startupMillis") == null ? "" : " | 启动=" + bounded(report.getString("startupMillis"), 20) +
                            "ms 配置=" + bounded(report.getString("configMillis", ""), 20) +
                            "ms 功能=" + bounded(report.getString("featureMillis", ""), 20) + "ms") :
                            bounded(report.getString("reason", "未知错误"), 256);
                    next.put(now + " | " + detail);
                    root.put("events", next);
                }
                byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
                if (bytes.length > MAX_BYTES) throw new IOException("Diagnostics capacity exceeded");
                FileOutputStream output = null;
                try {
                    output = file.startWrite(); output.write(bytes); file.finishWrite(output);
                } catch (IOException | RuntimeException failure) {
                    if (output != null) file.failWrite(output);
                    throw failure;
                }
            } catch (JSONException failure) { throw new IOException("Diagnostics format invalid", failure); }
        }
    }

    public void clearEvents() throws IOException {
        synchronized (LOCK) {
            try {
                JSONObject root = read();
                root.put("events", new JSONArray());
                byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
                FileOutputStream output = null;
                try {
                    output = file.startWrite();
                    output.write(bytes);
                    file.finishWrite(output);
                } catch (IOException | RuntimeException failure) {
                    if (output != null) file.failWrite(output);
                    throw failure;
                }
            } catch (JSONException failure) {
                throw new IOException("Diagnostics format invalid", failure);
            }
        }
    }

    public Bundle snapshot() throws IOException {
        synchronized (LOCK) {
            try {
                JSONObject root = read();
                Bundle result = new Bundle();
                JSONObject status = root.optJSONObject("status");
                if (status != null) {
                    for (String field : FIELDS) result.putString(field, status.optString(field, "未读取"));
                    result.putString("state", status.optString("state"));
                    result.putLong("lastReport", status.optLong("lastReport"));
                }
                JSONArray events = root.optJSONArray("events");
                java.util.ArrayList<String> lines = new java.util.ArrayList<>();
                if (events != null) for (int i = 0; i < Math.min(events.length(), MAX_EVENTS); i++) lines.add(events.getString(i));
                result.putStringArrayList("logs", lines);
                return result;
            } catch (JSONException failure) { throw new IOException("Diagnostics format invalid", failure); }
        }
    }

    private JSONObject read() throws IOException, JSONException {
        if (!file.getBaseFile().exists() && !new File(file.getBaseFile() + ".bak").exists()) return new JSONObject();
        try (java.io.InputStream input = file.openRead()) {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] block = new byte[2048];
            int count;
            while ((count = input.read(block)) != -1) {
                if (buffer.size() + count > MAX_BYTES) throw new IOException("Diagnostics file too large");
                buffer.write(block, 0, count);
            }
            byte[] bytes = buffer.toByteArray();
            if (bytes.length > MAX_BYTES) throw new IOException("Diagnostics file too large");
            return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        }
    }

    private static String bounded(String value, int maximum) {
        return value.replace('\n', ' ').replace('\r', ' ').substring(0, Math.min(value.length(), maximum));
    }
}