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
    private static final java.util.List<String> FEATURE_FIELDS = com.nice.mm.core.feature.FeatureDefinitions.all().stream()
            .map(definition -> "feature." + definition.id()).toList();
    private static final java.util.Set<String> FEATURE_STATES = java.util.Set.of(
            "DISABLED", "STARTING", "WAITING", "ENABLED", "STOPPING", "FAILED", "UNSUPPORTED");
    private final AtomicFile file;

    public RuntimeDiagnostics(Context context) {
        file = new AtomicFile(new File(context.getFilesDir(), "runtime-status.json"));
    }

    void report(Bundle report, boolean loggingEnabled) throws IOException {
        String event = report.getString("event", "");
        if (!event.equals("loaded") && !event.equals("error") && !event.equals("state"))
            throw new IllegalArgumentException("Unsupported event");
        synchronized (LOCK) {
            try {
                JSONObject root = read();
                JSONObject status = root.optJSONObject("status");
                if (status == null) status = new JSONObject();
                String session = report.getString("session", "");
                if (!session.isEmpty()) {
                    if (session.length() != 36 || report.getLong("sequence") <= 0 || report.getLong("startedAt") <= 0)
                        throw new IllegalArgumentException("Invalid status sequence");
                    long started = report.getLong("startedAt");
                    boolean sameSession = session.equals(status.optString("session"));
                    if (started < status.optLong("startedAt")) return;
                    if (sameSession && report.getLong("sequence") <= status.optLong("sequence")) return;
                    if (!sameSession && started == status.optLong("startedAt") &&
                            report.getLong("startedElapsed") <= status.optLong("startedElapsed")) return;
                    // Start a fresh snapshot rather than mix metadata from different host processes.
                    if (!sameSession) status = new JSONObject();
                    status.put("session", session);
                    status.put("startedAt", started);
                    status.put("startedElapsed", report.getLong("startedElapsed"));
                    status.put("sequence", report.getLong("sequence"));
                } else if (!status.optString("session").isEmpty()) return;
                for (String field : FIELDS) {
                    String value = report.getString(field);
                    if (value != null) status.put(field, bounded(value, 512));
                }
                for (String field : FEATURE_FIELDS) {
                    String value = report.getString(field);
                    if (value != null) {
                        if (!FEATURE_STATES.contains(value)) throw new IllegalArgumentException("Invalid feature state");
                        status.put(field, value);
                    }
                }
                long now = System.currentTimeMillis();
                status.put("lastReport", now);
                String health = report.getString("state");
                if (health != null && !java.util.Set.of("已加载", "等待微信初始化", "部分功能异常", "加载或功能异常").contains(health))
                    throw new IllegalArgumentException("Invalid runtime health");
                status.put("state", health != null ? health : event.equals("loaded") ? "已加载" : "加载或功能异常");
                root.put("status", status);
                if (loggingEnabled && !event.equals("state")) {
                    JSONArray events = root.optJSONArray("events");
                    if (events == null) events = new JSONArray();
                    JSONArray next = new JSONArray();
                    for (int i = Math.max(0, events.length() - MAX_EVENTS + 1); i < events.length(); i++)
                        next.put(events.getString(i));
                    String detail = event.equals("loaded") ?
                            ("已加载".equals(status.optString("state")) ? "模块加载成功" :
                                    "模块已加载 | " + status.optString("state")) +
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
                    for (String field : FEATURE_FIELDS) result.putString(field, status.optString(field, "UNKNOWN"));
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