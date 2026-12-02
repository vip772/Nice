package com.nice.mm.runtime.host.groupleave;

import android.content.Context;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.payment.PaymentComponentQueue;
import com.nice.mm.runtime.host.payment.PaymentDirectory;
import com.nice.mm.runtime.host.payment.PaymentEmojiSender;
import com.nice.mm.runtime.host.payment.PaymentFavoriteSender;
import com.nice.mm.runtime.host.payment.PaymentFileSender;
import com.nice.mm.runtime.host.payment.PaymentImageSender;
import com.nice.mm.runtime.host.payment.PaymentMediaFiles;
import com.nice.mm.runtime.host.payment.PaymentTextSender;
import com.nice.mm.runtime.host.payment.PaymentVideoSender;
import com.nice.mm.runtime.host.payment.PaymentVoiceSender;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Automatic group join/leave replies. All host and file work runs on FeatureContext workers. */
public final class GroupLeaveReplyRuntime implements DeferredCleanup {
    private static final String PREFIX = "group_leave_monitor.";
    private static final int MAX_CHAINS = 64;
    private static final int MAX_MEDIA_VALUES = 64;
    private static final int MAX_MEDIA_SEQUENCE_TOKENS = 64;
    // 64 independent 8 KiB admissions. These are retained-state weights, not measured process RAM.
    private static final long MAX_CHAIN_WEIGHT = 8192;
    private static final long CHAIN_FIXED_WEIGHT = 1024;
    private static final long FAVORITE_STATE_WEIGHT = GroupLeaveMonitorSettings.FAVORITE_STATE_BYTES;
    // Reserve a bounded construction envelope before JSON parsing. The value is an admission weight,
    // not a measurement of process RAM; after parsing the cache is reduced to the retained graph.
    private static final long CONFIGURATION_ENVELOPE_BYTES =
            GroupLeaveMonitorSettings.REPLY_CONFIGURATION_BYTES + FAVORITE_STATE_WEIGHT;
    private static final long CONFIGURATION_OVERFLOW_KEY = Long.MIN_VALUE;
    // Configuration is charged by its retained graph, independently from the 512 KiB chain pool.
    private static final int MAX_ID_CHARS = 512;
    private static final long MAX_REPLY_DELAY_MS = 600_000L;
    // One active reply worker may retain its input/output/mention/card render workspace only as an
    // admission weight. This is part of the monitor coordinator reservation, not a heap measurement.
    private static final long MAX_RENDER_WORKSPACE_BYTES = 2L * 1024L * 1024L;
    private static final long MAX_CARD_THUMBNAIL_BYTES = 256L * 1024L;
    private static final String DEFAULT_JOIN_CARD_TITLE = "欢迎：%userName%";
    private static final String DEFAULT_JOIN_CARD_DESC = "ID：%userWxid%\n名片：%groupNickname%\n时间：%time%";
    private static final String DEFAULT_LEFT_CARD_TITLE = "离群：%userName%";
    private static final String DEFAULT_LEFT_CARD_DESC = "ID：%userWxid%\n名片：%groupNickname%\n时间：%time%";
    private static final JSONObject EMPTY_OVERRIDE = new JSONObject();
    private static final Pattern AT_TOKEN = Pattern.compile("\\[AtWx=([^\\]]+)]");
    private static final Pattern FAVORITE_ID = Pattern.compile("[0-9]+");
    private static final AtomicLong NEXT_CHAIN = new AtomicLong();

    /** Resolver result used by templates and profile cards. Text fields are already user-facing. */
    public record MemberInfo(String userName, String groupNickname, String realNameTail,
                             String gender, String region, String groupName, String avatarUrl) {
        public MemberInfo {
            userName = Objects.requireNonNullElse(userName, "");
            groupNickname = Objects.requireNonNullElse(groupNickname, "");
            realNameTail = Objects.requireNonNullElse(realNameTail, "");
            gender = Objects.requireNonNullElse(gender, "");
            region = Objects.requireNonNullElse(region, "");
            groupName = Objects.requireNonNullElse(groupName, "");
            avatarUrl = Objects.requireNonNullElse(avatarUrl, "");
        }
    }

    /** Called only on a managed worker; membershipSnapshotGroupNickname is the departed-name fallback. */
    @FunctionalInterface public interface MemberInfoResolver {
        MemberInfo resolve(String groupId, String memberId, String membershipSnapshotGroupNickname) throws Exception;
    }

    private final FeatureContext context;
    private final Context application;
    private final long version;
    private final ClassLoader loader;
    private final Map<String, Object> fullConfig;
    private final MemberInfoResolver memberInfoResolver;
    private final Consumer<Throwable> errors;
    private final Map<String, JSONObject> groupOverrides;
    private final Map<String, Template> templatesById;
    private final Map<String, String> bindingsByGroup;
    private final PaymentTextSender textSender;
    private final PaymentImageSender imageSender;
    private final PaymentVoiceSender voiceSender;
    private final PaymentEmojiSender emojiSender;
    private final PaymentFileSender fileSender;
    private final PaymentVideoSender videoSender;
    private final GroupLeaveReplyCardSender cardSender;
    private final PaymentComponentQueue callbacks;
    private final PaymentMediaFiles mediaFiles;
    private final BudgetCache<Long, Object> chains;
    private final Object lock = new Object();
    private final Set<Chain> activeChains = new HashSet<>();
    private volatile boolean closed;
    private boolean stateClosed;
    private PaymentDirectory favoriteDirectory;
    private volatile PaymentFavoriteSender favoriteSender;

    /** Capture reply scalars once and parse JSON once; discard the original JSON representations. */
    public GroupLeaveReplyRuntime(FeatureContext context, Context application, long version, ClassLoader loader,
                                  Map<String, Object> fullConfig, MemberInfoResolver resolver,
                                  Consumer<Throwable> errors) throws Exception {
        HostEnvironment.requireWorker();
        this.context = Objects.requireNonNull(context);
        Context app = Objects.requireNonNull(application).getApplicationContext();
        this.application = app == null ? application : app;
        this.version = version;
        this.loader = Objects.requireNonNull(loader);
        if (version != 3180L) throw new IllegalArgumentException("Group leave replies support host 3180 only");

        // Register deferred cache cleanup first, then this owner, then reserve before parsing any
        // JSON settings. Reverse ResourceScope close therefore stops this runtime before asking the
        // wrapper to release its cache. The reservation survives until cleanup is actually complete.
        chains = context.cache(this);
        try {
            context.own(this);
            chains.put(0L, this, CONFIGURATION_ENVELOPE_BYTES);
        } catch (Exception | Error failure) {
            close();
            throw failure;
        }

        this.fullConfig = replySettings(Objects.requireNonNull(fullConfig));
        this.memberInfoResolver = resolver == null ? (group, member, snapshot) -> new MemberInfo("", snapshot, "", "", "", group, "") : resolver;
        this.errors = errors == null ? context::report : errors;
        groupOverrides = parseGroupOverrides(configurationString(fullConfig, "group_overrides", "{}"));
        var parsedTemplates = parseTemplates(configurationString(fullConfig, "reply_templates", "[]"));
        templatesById = new HashMap<>(parsedTemplates.size());
        for (Template template : parsedTemplates) templatesById.putIfAbsent(template.id, template);
        bindingsByGroup = parseBindings(configurationString(fullConfig, "reply_template_bindings", "[]"));
        long configWeight = configurationWeight(fullConfig) + FAVORITE_STATE_WEIGHT;
        if (configWeight <= CONFIGURATION_ENVELOPE_BYTES) {
            chains.remove(0L);
            chains.put(0L, this, configWeight);
        } else {
            // Keep the envelope reservation in place and charge only the retained graph's excess.
            // This is accounting, not an arbitrary configuration cap.
            chains.put(CONFIGURATION_OVERFLOW_KEY, this, configWeight - CONFIGURATION_ENVELOPE_BYTES);
        }
        callbacks = new PaymentComponentQueue(context);
        mediaFiles = new PaymentMediaFiles(context, this.application);
        textSender = new PaymentTextSender(context, version, loader);
        imageSender = new PaymentImageSender(context, this.application, version, loader);
        voiceSender = new PaymentVoiceSender(context, this.application, version, loader);
        emojiSender = new PaymentEmojiSender(context, version, loader);
        fileSender = new PaymentFileSender(context, version, loader);
        videoSender = new PaymentVideoSender(context, this.application, version, loader);
        cardSender = new GroupLeaveReplyCardSender(context, this.application, version, loader);
    }

    /** Returns true once an eligible event has been admitted to this generation's bounded reply chain. */
    public boolean onMemberChange(String type, String groupId, String memberId, String membershipSnapshotGroupNickname) {
        if (!context.isActive() || closed || !("join".equals(type) || "left".equals(type))) return false;
        if (!validIdentity(groupId, MAX_ID_CHARS) || !validIdentity(memberId, MAX_ID_CHARS) || memberId.equals(groupId)) return false;
        Settings settings;
        try { settings = new Settings(groupId, type); }
        catch (IllegalArgumentException invalidSettings) { report(invalidSettings); return false; }
        if (!settings.enabled()) return false;
        long id = NEXT_CHAIN.incrementAndGet();
        String snapshot = Objects.requireNonNullElse(membershipSnapshotGroupNickname, "");
        Chain chain = new Chain(id, type, groupId, memberId, snapshot, settings);
        synchronized (lock) {
            if (closed || !context.isActive()) return false;
            if (activeChains.size() >= MAX_CHAINS) {
                report(new RejectedExecutionException("Group leave reply capacity: 64 chains"));
                return false;
            }
            try {
                chains.put(id, chain, chain.weightBytes());
            } catch (Exception rejected) {
                report(rejected);
                return false;
            }
            activeChains.add(chain);
        }
        long initialDelay = settings.initialDelayMs;
        if (initialDelay == 0) return submit(chain, () -> begin(chain));
        if (post(chain, initialDelay, () -> begin(chain))) return true;
        chain.finish();
        return false;
    }

    private boolean post(Chain chain, long delayMs, Runnable work) {
        if (!chain.active()) return false;
        boolean queued = callbacks.postDelayed(() -> {
            if (!chain.enterCallback()) { chain.finish(); return; }
            try { submit(chain, work); }
            finally { chain.exitCallback(); }
        }, Math.max(0L, delayMs));
        if (!queued) report(new RejectedExecutionException("Group leave callback capacity exceeded"));
        return queued;
    }

    private boolean submit(Chain chain, Runnable work) {
        if (!chain.enterWorker()) { chain.finish(); return false; }
        try {
            context.submit(() -> {
                if (!chain.active()) { chain.finish(); return; }
                try { work.run(); }
                catch (Throwable failure) { report(failure); chain.finish(); }
            }, chain::workerExited);
            return true;
        } catch (RuntimeException | Error rejected) {
            report(rejected);
            chain.finish();
            chain.workerExited();
            return false;
        }
    }

    private void begin(Chain chain) {
        if (!chain.active()) return;
        MemberInfo info = resolveMemberInfoWithJoinRetry(chain);
        if (info == null) info = new MemberInfo("", "", "", "", "", "", "");
        String groupNickname = chain.snapshotName.isBlank() || chain.snapshotName.equals(chain.memberId)
                ? info.groupNickname() : chain.snapshotName;
        String userName = first(info.userName(), info.groupNickname(), chain.snapshotName, chain.memberId);
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        Variables variables = new Variables(chain.memberId, userName,
                first(groupNickname, info.userName(), chain.memberId), info.realNameTail(), info.gender(), info.region(),
                first(info.groupName(), chain.groupId), time);
        chain.setMember(variables, info.avatarUrl());
        runTask(chain);
    }

    private MemberInfo resolveMemberInfoWithJoinRetry(Chain chain) {
        MemberInfo info = null;
        long deadline = System.nanoTime() + 2_000_000_000L;
        while (chain.active()) {
            try { info = memberInfoResolver.resolve(chain.groupId, chain.memberId, chain.snapshotName); }
            catch (Exception failure) { report(failure); return info; }
            if (!"join".equals(chain.type) || hasResolvedJoinName(chain, info)
                    || System.nanoTime() >= deadline) return info;
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) return info;
            try { Thread.sleep(Math.min(100L, Math.max(1L, remaining / 1_000_000L))); }
            catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return info;
            }
        }
        return info;
    }

    private static boolean hasResolvedJoinName(Chain chain, MemberInfo info) {
        if (!chain.snapshotName.isBlank() && !chain.snapshotName.equals(chain.memberId)) return true;
        return info != null && (resolvedName(info.groupNickname(), chain.memberId)
                || resolvedName(info.userName(), chain.memberId));
    }

    private static boolean resolvedName(String value, String memberId) {
        return value != null && !value.isBlank() && !value.equals(memberId);
    }

    private void runTask(Chain chain) {
        if (!chain.active()) { chain.finish(); return; }
        ReplyTask task = nextTask(chain);
        if (task == null) { chain.finish(); return; }
        long delay = task.delayMs + (chain.completedStages == 0 ? 0L : 300L);
        Runnable send = () -> {
            if (!chain.active()) { chain.finish(); return; }
            try { task.action.run(); }
            catch (Throwable failure) {
                report(failure);
                if (failure instanceof RenderCapacityException) { chain.finish(); return; }
            }
            chain.completedStages++;
            if (chain.active()) runTask(chain); else chain.finish();
        };
        chain.enqueue(delay, send);
    }

    /** Computes only the next stage; chains never retain an unbounded list of per-media paths/tasks. */
    private ReplyTask nextTask(Chain chain) {
        String order = chain.settings.mediaOrder();
        if ("before".equals(order)) {
            ReplyTask media = nextMediaTask(chain);
            if (media != null) return media;
        }
        ReplyTask prompt = nextPromptTask(chain);
        if (prompt != null) return prompt;
        return "after".equals(order) ? nextMediaTask(chain) : null;
    }

    private ReplyTask nextPromptTask(Chain chain) {
        String promptType = chain.settings.promptType();
        if ("both".equals(promptType)) {
            if (chain.promptCursor >= 2) return null;
            int index = chain.promptCursor++;
            boolean card = chain.settings.bothOrderCardFirst() ? index == 0 : index == 1;
            return card
                    ? new ReplyTask("card", 120L, () -> sendCard(chain))
                    : new ReplyTask("text", chain.settings.delay("prompt_delay_ms", 0), () -> sendText(chain));
        }
        if (chain.promptCursor != 0) return null;
        chain.promptCursor = 1;
        long delay = chain.settings.delay("prompt_delay_ms", 0);
        return "card".equals(promptType)
                ? new ReplyTask("card", delay, () -> sendCard(chain))
                : new ReplyTask("text", delay, () -> sendText(chain));
    }

    private ReplyTask nextMediaTask(Chain chain) {
        if ("none".equals(chain.settings.mediaOrder())) return null;
        String sequence = chain.settings.mediaSequence();
        while (chain.mediaCursor <= sequence.length()) {
            int start = chain.mediaCursor;
            int comma = sequence.indexOf(',', start);
            int end = comma < 0 ? sequence.length() : comma;
            chain.mediaCursor = comma < 0 ? sequence.length() + 1 : comma + 1;
            String type = sequence.substring(start, end).trim().toLowerCase(Locale.ROOT);
            if (type.isEmpty() || !supportedMediaType(type)) continue;
            if (chain.settings.mediaValues(type).isEmpty()) continue;
            return new ReplyTask(type, chain.settings.mediaDelay(type), () -> sendMedia(chain, type));
        }
        return null;
    }

    private static boolean supportedMediaType(String type) {
        return switch (type) {
            case "image", "voice", "emoji", "video", "file", "favorite" -> true;
            default -> false;
        };
    }

    private void sendText(Chain chain) throws Exception {
        String template = pick(settingsPromptValue(chain.settings, chain));
        if (template.isBlank()) return;
        RenderWorkspace workspace = new RenderWorkspace("text");
        String text = renderVariables(template, chain.variables, workspace);
        if (text.isBlank() || !chain.active()) return;
        AtContent parsed = parseAt(chain, text, workspace);
        if (parsed != null && parsed.content.isBlank()) return;
        boolean sent = parsed == null || parsed.memberIds.isEmpty()
                ? textSender.sendText(chain.groupId, parsed == null ? text : parsed.content, chain::active)
                : textSender.sendTextWithAtList(chain.groupId, parsed.content, parsed.memberIds, chain::active);
        if (!sent && parsed != null && !parsed.memberIds.isEmpty() && chain.active() && !parsed.content.isBlank())
            textSender.sendText(chain.groupId, parsed.content, chain::active);
    }

    private String settingsPromptValue(Settings settings, Chain chain) {
        String field = "join".equals(chain.type) ? "join_text" : "left_text";
        String defaultValue = "join_text".equals(field) ? GroupLeaveMonitorSettings.DEFAULT_JOIN_TEXT
                : GroupLeaveMonitorSettings.DEFAULT_LEFT_TEXT;
        Template template = settings.template;
        if (template != null) {
            String value = template.string(field, defaultValue);
            if (!"global".equals(template.promptType)) return value;
            return settingString(field, defaultValue);
        }
        if (!"global".equals(settings.promptTypeValue())) return settings.groupString(field, "");
        return settingString(field, defaultValue);
    }

    private void sendCard(Chain chain) throws Exception {
        Variables variables = chain.variables;
        String titleField = "join".equals(chain.type) ? "join_card_title" : "left_card_title";
        String descField = "join".equals(chain.type) ? "join_card_desc" : "left_card_desc";
        String titleDefault = "join".equals(chain.type) ? DEFAULT_JOIN_CARD_TITLE : DEFAULT_LEFT_CARD_TITLE;
        String descDefault = "join".equals(chain.type) ? DEFAULT_JOIN_CARD_DESC : DEFAULT_LEFT_CARD_DESC;
        String titleTemplate = pick(settingsCardValue(chain.settings, titleField, titleDefault));
        String descriptionTemplate = pick(settingsCardValue(chain.settings, descField, descDefault));
        RenderWorkspace workspace = new RenderWorkspace("card");
        String title = renderVariables(titleTemplate, variables, workspace);
        String description = renderVariables(descriptionTemplate, variables, workspace);
        // Card construction retains title, description, thumbnail and the sender's native wrapper
        // concurrently. Reserve the bounded thumbnail/parser part before opening the URL.
        workspace.reserve(2L * MAX_CARD_THUMBNAIL_BYTES + 64L * 1024L);
        if (title.isBlank() && description.isBlank()) return;
        String avatar = chain.avatarUrl;
        byte[] thumbnail = downloadThumbnail(avatar, chain);
        if (!chain.active()) return;
        boolean sent = cardSender.send(chain.groupId, title, description, avatar, thumbnail, chain::active);
        if (!sent && chain.active()) {
            long fallbackChars = joinedLength(title, description);
            if (fallbackChars > 0) {
                workspace.reserve(4L * fallbackChars + 128L);
                String fallback = joinNonBlank(title, description, "\n");
                textSender.sendText(chain.groupId, fallback, chain::active);
            }
        }
    }

    private String settingsCardValue(Settings settings, String field, String defaultValue) {
        Template template = settings.template;
        if (template != null) {
            String value = template.string(field, defaultValue);
            if (!"global".equals(template.promptType) && !value.isBlank()) return value;
            return settingString(field, defaultValue);
        }
        if (!"global".equals(settings.promptTypeValue())) {
            String value = settings.groupString(field, "");
            return value.isBlank() ? settingString(field, defaultValue) : value;
        }
        return settingString(field, defaultValue);
    }

    private void sendMedia(Chain chain, String type) throws Exception {
        for (String value : chain.settings.mediaValues(type)) {
            if (!chain.active()) return;
            try {
                String path = "favorite".equals(type) ? value : mediaFiles.resolve(value);
                if (!chain.active()) return;
                boolean accepted = switch (type) {
                    case "image" -> imageSender.send(chain.groupId, path, chain::active);
                    case "voice" -> voiceSender.send(chain.groupId, path);
                    case "emoji" -> emojiSender.send(chain.groupId, path);
                    case "video" -> videoSender.send(chain.groupId, path, chain::active,
                            success -> { if (!success && context.isActive()) report(new IllegalStateException("Group leave video send failed")); });
                    case "file" -> fileSender.send(chain.groupId, path);
                    case "favorite" -> favoriteSender().send(chain.groupId, path);
                    default -> false;
                };
                if (!accepted && context.isActive()) report(new IllegalStateException("Group leave " + type + " send was not accepted"));
            } catch (Exception failure) {
                if (context.isActive()) report(failure);
            }
        }
    }

    private synchronized PaymentFavoriteSender favoriteSender() throws Exception {
        if (closed || !context.isActive()) throw new RejectedExecutionException("Group leave feature closed");
        if (favoriteSender == null) {
            favoriteDirectory = new PaymentDirectory(context);
            favoriteSender = new PaymentFavoriteSender(context, application, version, loader, favoriteDirectory);
        }
        return favoriteSender;
    }

    private byte[] downloadThumbnail(String address, Chain chain) {
        if (address == null || address.isBlank() || !chain.active()) return null;
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(1200);
            connection.setReadTimeout(1200);
            connection.setRequestMethod("GET");
            try (var input = connection.getInputStream(); var output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (!chain.active() || output.size() + count > 256 * 1024) return null;
                    output.write(buffer, 0, count);
                }
                return output.size() == 0 ? null : output.toByteArray();
            }
        } catch (Exception unavailable) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private AtContent parseAt(Chain chain, String source, RenderWorkspace workspace) {
        var displays = new java.util.LinkedHashMap<String, String>();
        var matcher = AT_TOKEN.matcher(source);
        long outputChars = source.length();
        long replacementRecords = 0L;
        boolean matched = false;
        while (matcher.find()) {
            matched = true;
            String id = matcher.group(1).trim();
            String display = validMentionId(chain, id) ? displays.get(id) : null;
            if (display == null && validMentionId(chain, id)) {
                if (displays.size() >= 64)
                    throw new IllegalArgumentException("Group leave reply exceeds 64 native mentions");
                display = id.equals(chain.memberId) ? chain.variables.groupNickname : mentionName(chain.groupId, id);
                displays.put(id, display);
            }
            long replacementChars = display == null ? 0L : 2L + display.length();
            outputChars = addExact(outputChars, replacementChars - (long) (matcher.end() - matcher.start()));
            replacementRecords = addExact(replacementRecords, 1L);
        }
        if (!matched) return null;
        if (outputChars < 0 || outputChars > Integer.MAX_VALUE)
            throw new RenderCapacityException("Group leave reply mention output exceeds render workspace");
        // The first pass retains only up to 64 display values; no replacement string is built yet.
        long displayChars = 0L;
        for (String display : displays.values()) displayChars = addExact(displayChars, display.length());
        workspace.reserve(addExact(addExact(addExact(2L * source.length(), 4L * outputChars),
                16L * replacementRecords), 2L * displayChars + 256L));
        StringBuilder result = new StringBuilder((int) outputChars);
        matcher.reset();
        int cursor = 0;
        while (matcher.find()) {
            result.append(source, cursor, matcher.start());
            String id = matcher.group(1).trim();
            String display = displays.get(id);
            if (display != null) result.append('@').append(display).append('\u2005');
            cursor = matcher.end();
        }
        result.append(source, cursor, source.length());
        return new AtContent(result.toString(), List.copyOf(displays.keySet()));
    }

    private static boolean validMentionId(Chain chain, String id) {
        return ("notify@all".equals(id) || GroupLeaveNoticeText.validMember(chain.groupId, id))
                && id.indexOf(',') < 0 && !id.contains("]]>");
    }

    private String mentionName(String groupId, String id) {
        if ("notify@all".equals(id)) return "所有人";
        try {
            MemberInfo info = memberInfoResolver.resolve(groupId, id, "");
            if (info != null) return first(info.groupNickname(), info.userName(), id).replace('\n', ' ').replace('\r', ' ').trim();
        } catch (Exception failure) { report(failure); }
        return id;
    }

    private static String applyVariables(String template, Variables values) {
        return renderVariables(template, values, new RenderWorkspace("variables"));
    }

    private static String renderVariables(String template, Variables values, RenderWorkspace workspace) {
        if (template == null || template.isEmpty()) return "";
        long outputChars = expandedLength(template, values);
        if (outputChars > Integer.MAX_VALUE)
            throw new RenderCapacityException("Group leave reply variable output exceeds render workspace");
        // The source template, StringBuilder backing array and final String coexist during render.
        workspace.reserve(addExact(4L * outputChars, 2L * template.length() + 256L));
        StringBuilder result = new StringBuilder((int) outputChars);
        int cursor = 0;
        while (cursor < template.length()) {
            int token = nextVariable(template, cursor);
            if (token < 0) { result.append(template, cursor, template.length()); break; }
            result.append(template, cursor, token);
            String name = VARIABLE_NAMES[variableIndex(template, token)];
            result.append(variableValue(values, name));
            cursor = token + name.length();
        }
        return result.toString();
    }

    private static final String[] VARIABLE_NAMES = {
            "%userName%", "%groupNickname%", "%userWxid%", "%realNameTail%",
            "%gender%", "%region%", "%groupName%", "%time%"
    };

    private static long expandedLength(String template, Variables values) {
        long result = 0L;
        int cursor = 0;
        while (cursor < template.length()) {
            int token = nextVariable(template, cursor);
            if (token < 0) return addExact(result, template.length() - (long) cursor);
            result = addExact(result, token - (long) cursor);
            String name = VARIABLE_NAMES[variableIndex(template, token)];
            result = addExact(result, variableValue(values, name).length());
            cursor = token + name.length();
        }
        return result;
    }

    private static int nextVariable(String template, int from) {
        int best = -1;
        for (String name : VARIABLE_NAMES) {
            int found = template.indexOf(name, from);
            if (found >= 0 && (best < 0 || found < best)) best = found;
        }
        return best;
    }

    private static int variableIndex(String template, int offset) {
        for (int i = 0; i < VARIABLE_NAMES.length; i++)
            if (template.startsWith(VARIABLE_NAMES[i], offset)) return i;
        throw new IllegalStateException("Variable token boundary");
    }

    private static String variableValue(Variables values, String name) {
        return switch (name) {
            case "%userName%" -> Objects.requireNonNullElse(values.userName, "");
            case "%groupNickname%" -> Objects.requireNonNullElse(values.groupNickname, "");
            case "%userWxid%" -> Objects.requireNonNullElse(values.userWxid, "");
            case "%realNameTail%" -> Objects.requireNonNullElse(values.realNameTail, "");
            case "%gender%" -> Objects.requireNonNullElse(values.gender, "");
            case "%region%" -> Objects.requireNonNullElse(values.region, "");
            case "%groupName%" -> Objects.requireNonNullElse(values.groupName, "");
            case "%time%" -> Objects.requireNonNullElse(values.time, "");
            default -> throw new IllegalArgumentException("Unknown reply variable");
        };
    }

    private static long addExact(long left, long right) {
        try { return Math.addExact(left, right); }
        catch (ArithmeticException overflow) { throw new RenderCapacityException("Group leave reply render size overflow"); }
    }

    private static String pick(String value) {
        if (value == null || value.isBlank()) return "";
        String[] alternatives = value.split("\\|\\|", -1);
        ArrayList<String> usable = new ArrayList<>(alternatives.length);
        for (String alternative : alternatives) if (!alternative.trim().isEmpty()) usable.add(alternative.trim());
        return usable.isEmpty() ? "" : usable.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(usable.size()));
    }

    private static long joinedLength(String first, String second) {
        boolean firstPresent = first != null && !first.isBlank();
        boolean secondPresent = second != null && !second.isBlank();
        if (!firstPresent) return secondPresent ? second.length() : 0L;
        if (!secondPresent) return first.length();
        return addExact(addExact(first.length(), second.length()), 1L);
    }

    private static String joinNonBlank(String first, String second, String delimiter) {
        if (first == null || first.isBlank()) return second == null ? "" : second;
        if (second == null || second.isBlank()) return first;
        return first + delimiter + second;
    }

    private static String first(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return "";
    }

    private static boolean validIdentity(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max && value.indexOf('\u0000') < 0;
    }

    private void report(Throwable failure) {
        try { errors.accept(failure); } catch (Throwable ignored) { context.reportCleanup(failure); }
    }

    private static long clampDelay(long value) { return Math.max(0L, Math.min(MAX_REPLY_DELAY_MS, value)); }

    private static boolean validGroupId(String value) {
        if (value == null || value.isEmpty() || value.length() > 256) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c) || c == ' ' || (c >= '\t' && c <= '\r')) return false;
        }
        return true;
    }

    private static String validateMediaSequence(String value) {
        if (value.length() > 1024 || value.indexOf('\u0000') >= 0)
            throw new IllegalArgumentException("Invalid group leave media sequence");
        int tokens = 1;
        for (int i = 0; i < value.length(); i++) if (value.charAt(i) == ',') tokens++;
        if (tokens > MAX_MEDIA_SEQUENCE_TOKENS)
            throw new IllegalArgumentException("Group leave media sequence exceeds 64 tokens");
        return value;
    }

    /** Retain no foreign settings or original JSON strings alongside the parsed reply graph. */
    private static Map<String, Object> replySettings(Map<String, Object> source) {
        Set<String> excluded = Set.of("enable", "leave_notice_text", "notice_scope", "notice_groups",
                "wxid_color", "invite_detail_enable", "invite_notice_text", "count_epoch", "count_reset_rooms",
                "group_overrides", "reply_templates", "reply_template_bindings");
        Map<String, Object> result = new HashMap<>();
        for (var key : GroupLeaveMonitorSettings.ALL_SETTINGS) {
            String id = key.id();
            if (excluded.contains(id.substring(PREFIX.length()))) continue;
            Object value = source.get(id);
            if (value != null) result.put(id, value);
        }
        return Map.copyOf(result);
    }

    private long configurationWeight(Map<String, Object> canonical) {
        var seen = new java.util.IdentityHashMap<Object, Boolean>();
        // The framework's immutable per-feature snapshot still owns original JSON strings. Charge
        // those once here without retaining another raw copy or reaching any foreign feature.
        Map<String, Object> frameworkSettings = new HashMap<>();
        for (var key : GroupLeaveMonitorSettings.ALL_SETTINGS) {
            Object value = canonical.get(key.id());
            if (value != null) frameworkSettings.put(key.id(), value);
        }
        return 512L + graphWeight(fullConfig, seen) + graphWeight(frameworkSettings, seen)
                + graphWeight(groupOverrides, seen) + graphWeight(templatesById, seen)
                + graphWeight(bindingsByGroup, seen);
    }

    /** Conservative explicit retained-graph estimate; identity avoids double charging shared strings. */
    private static long graphWeight(Object value, java.util.IdentityHashMap<Object, Boolean> seen) {
        if (value == null || value == JSONObject.NULL || seen.put(value, Boolean.TRUE) != null) return 0L;
        if (value instanceof String text) return (48L + 2L * text.length() + 7L) & ~7L;
        long bytes;
        if (value instanceof Map<?, ?> map) {
            bytes = 96L + 64L * map.size();
            for (var entry : map.entrySet()) bytes += graphWeight(entry.getKey(), seen) + graphWeight(entry.getValue(), seen);
        } else if (value instanceof JSONObject object) {
            bytes = 96L + 64L * object.length();
            var keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                bytes += graphWeight(key, seen) + graphWeight(object.opt(key), seen);
            }
        } else if (value instanceof JSONArray array) {
            bytes = 48L + 8L * array.length();
            for (int i = 0; i < array.length(); i++) bytes += graphWeight(array.opt(i), seen);
        } else if (value instanceof Template template) {
            bytes = 128L + graphWeight(template.raw, seen) + graphWeight(template.id, seen)
                    + graphWeight(template.promptType, seen) + graphWeight(template.bothOrder, seen)
                    + graphWeight(template.mediaMode, seen) + graphWeight(template.mediaOrder, seen)
                    + graphWeight(template.delayMode, seen);
        } else bytes = 24L;
        return bytes;
    }

    private static String configurationString(Map<String, Object> configuration, String key, String fallback) {
        Object value = configuration.get(PREFIX + key);
        return value instanceof String text ? text : fallback;
    }

    private String settingString(String key, String fallback) {
        return configurationString(fullConfig, key, fallback);
    }
    private boolean settingBoolean(String key, boolean fallback) {
        Object value = fullConfig.get(PREFIX + key);
        return value instanceof Boolean flag ? flag : fallback;
    }
    private int settingInt(String key, int fallback) {
        Object value = fullConfig.get(PREFIX + key);
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private final class Settings {
        final String groupId, type;
        final JSONObject group;
        final Template template;
        final long initialDelayMs;
        final String mediaSequence;
        Settings(String groupId, String type) {
            this.groupId = groupId;
            this.type = type;
            JSONObject override = groupOverrides.get(groupId);
            group = override == null ? EMPTY_OVERRIDE : override;
            String templateId = bindingsByGroup.get(groupId);
            template = templateId == null ? null : templatesById.get(templateId);
            initialDelayMs = clampDelay((long) settingInt("delay_seconds", 0) * 1000L);
            mediaSequence = validateMediaSequence(resolveMediaSequence());
        }
        boolean enabled() {
            if (!settingBoolean("reply_enable", false) || !splitList(settingString("listen_groups", "")).contains(groupId)) return false;
            if (template != null) return template.enabled && ("join".equals(type) ? template.joinEnabled : template.leftEnabled);
            if (!settingBoolean("join".equals(type) ? "join_reply_enable" : "left_reply_enable", true)) return false;
            String disabled = settingString("join".equals(type) ? "join_disabled_groups" : "left_disabled_groups", "");
            return !splitList(disabled).contains(groupId);
        }
        String promptType() {
            if (template != null) return "global".equals(template.promptType) ? normalizedPrompt(settingString("prompt_type", "text")) : normalizedPrompt(template.promptType);
            return "global".equals(promptTypeValue()) ? normalizedPrompt(settingString("prompt_type", "text")) : normalizedPrompt(promptTypeValue());
        }
        String promptTypeValue() { return group.optString("promptType", "global"); }
        boolean bothOrderCardFirst() {
            if (template != null)
                return "card_first".equals("both".equals(template.promptType) ? template.bothOrder : settingString("both_order", "text_first"));
            return "card_first".equals(first(group.optString("bothOrder", ""), settingString("both_order", "text_first")));
        }
        String mediaOrder() {
            if (template != null) {
                if ("none".equals(template.mediaMode)) return "none";
                return "custom".equals(template.mediaMode) ? normalizedMediaOrder(template.mediaOrder) : normalizedMediaOrder(settingString("media_order", "none"));
            }
            String mode = normalizedMediaMode(group.optString("mediaMode", "global"));
            if ("none".equals(mode)) return "none";
            return "custom".equals(mode) ? normalizedMediaOrder(group.optString("mediaOrder", settingString("media_order", "none")))
                    : normalizedMediaOrder(settingString("media_order", "none"));
        }
        private String resolveMediaSequence() {
            if (template != null && "custom".equals(template.mediaMode)) {
                String value = template.string("mediaSequence", "image,voice,emoji,video,file,favorite");
                if (!value.isBlank()) return value;
            }
            if (template == null && "custom".equals(normalizedMediaMode(group.optString("mediaMode", "global")))
                    && group.has("mediaSequence")) return group.optString("mediaSequence", "");
            return settingString("media_sequence", "image,voice,emoji,video,file,favorite");
        }
        String mediaSequence() { return mediaSequence; }
        List<String> mediaValues(String mediaType) {
            String prefix = "join".equals(type) ? "join_" : "left_";
            String suffix = switch (mediaType) {
                case "image" -> "images"; case "voice" -> "voices"; case "emoji" -> "emojis";
                case "video" -> "videos"; case "file" -> "files"; default -> "favorites";
            };
            String field = prefix + suffix;
            Object raw;
            String nestedField = camel(field);
            if (template != null && "custom".equals(template.mediaMode)) raw = template.raw.opt(nestedField);
            else if (template == null && "custom".equals(normalizedMediaMode(group.optString("mediaMode", "global")))) raw = group.opt(nestedField);
            else raw = settingString(field, "");
            if (raw == null || raw == JSONObject.NULL) return List.of();
            if ("favorite".equals(mediaType)) {
                if (!(raw instanceof String text)) throw new IllegalArgumentException("Invalid group leave favorite list");
                List<String> items = splitList(text);
                if (items.size() > MAX_MEDIA_VALUES) throw new IllegalArgumentException("Group leave favorite capacity");
                ArrayList<String> normalized = new ArrayList<>(items.size());
                for (String item : items) {
                    if (!FAVORITE_ID.matcher(item).matches()) throw new IllegalArgumentException("Invalid group leave favorite ID");
                    try {
                        long id = Long.parseLong(item);
                        if (id <= 0L) throw new IllegalArgumentException("Invalid group leave favorite ID");
                        normalized.add(Long.toString(id));
                    } catch (NumberFormatException invalid) {
                        throw new IllegalArgumentException("Invalid group leave favorite ID", invalid);
                    }
                }
                return List.copyOf(normalized);
            }
            JSONArray array;
            if (raw instanceof JSONArray json) array = json;
            else if (raw instanceof String text && text.isBlank()) return List.of();
            else if (raw instanceof String text) array = parseArray(text);
            else throw new IllegalArgumentException("Invalid group leave media list");
            if (array == null) throw new IllegalArgumentException("Invalid group leave media JSON");
            if (array.length() > MAX_MEDIA_VALUES) throw new IllegalArgumentException("Group leave media capacity");
            ArrayList<String> out = new ArrayList<>(array.length());
            for (int i = 0; i < array.length(); i++) {
                Object item = array.opt(i);
                if (!(item instanceof String ref) || !ref.matches("nice-media:[a-f0-9]{64}(\\.[a-z0-9]{1,10})?"))
                    throw new IllegalArgumentException("Invalid group leave media reference");
                out.add(ref);
            }
            return List.copyOf(out);
        }
        long delay(String field, int fallback) {
            int value;
            if (template != null && "custom".equals(template.delayMode)) value = template.raw.optInt(camel(field), fallback);
            else if (template == null && "custom".equals(group.optString("delayMode", "global"))) value = group.optInt(camel(field), settingInt(field, fallback));
            else value = settingInt(field, fallback);
            return clampDelay(value);
        }
        long mediaDelay(String mediaType) {
            String field = switch (mediaType) {
                case "image" -> "image_delay_ms"; case "voice" -> "voice_delay_ms"; case "emoji" -> "emoji_delay_ms";
                case "video" -> "video_delay_ms"; case "file" -> "file_delay_ms"; default -> "favorite_delay_ms";
            };
            return delay(field, 100);
        }
        String groupString(String field, String fallback) { return group.optString(camel(field), fallback); }
    }

    private static final class Template {
        final JSONObject raw;
        final String id, promptType, bothOrder, mediaMode, mediaOrder, delayMode;
        final boolean enabled, joinEnabled, leftEnabled;
        Template(JSONObject raw) {
            raw.remove("name"); // UI label is not used by replies.
            this.raw = raw;
            id = raw.optString("id", "");
            promptType = raw.optString("promptType", "text");
            bothOrder = raw.optString("bothOrder", "text_first");
            mediaMode = normalizedMediaMode(raw.optString("mediaMode", "global"));
            mediaOrder = raw.optString("mediaOrder", "none");
            delayMode = "custom".equals(raw.optString("delayMode", "global")) ? "custom" : "global";
            enabled = raw.optBoolean("enabled", true);
            joinEnabled = raw.optBoolean("joinEnabled", true);
            leftEnabled = raw.optBoolean("leftEnabled", true);
        }
        String string(String key, String fallback) {
            String sourceKey = camel(key);
            return raw.has(sourceKey) && !raw.isNull(sourceKey) ? raw.optString(sourceKey, fallback) : fallback;
        }
    }

    private static Map<String, JSONObject> parseGroupOverrides(String json) {
        HashMap<String, JSONObject> result = new HashMap<>();
        try {
            JSONObject root = new JSONObject(json);
            var keys = root.keys();
            while (keys.hasNext()) {
                String group = keys.next();
                JSONObject value = root.optJSONObject(group);
                if (validGroupId(group) && value != null) result.put(group, value);
            }
        } catch (Exception ignored) { return Map.of(); }
        return Map.copyOf(result);
    }

    private static List<Template> parseTemplates(String json) {
        ArrayList<Template> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object != null) result.add(new Template(object));
            }
        } catch (Exception ignored) { return List.of(); }
        return List.copyOf(result);
    }

    private static Map<String, String> parseBindings(String json) {
        HashMap<String, String> result = new HashMap<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) continue;
                String group = object.optString("groupId", "").trim();
                String template = object.optString("templateId", "").trim();
                if (validGroupId(group) && validIdentity(template, 128)) result.putIfAbsent(group, template);
            }
        } catch (Exception ignored) { return Map.of(); }
        return Map.copyOf(result);
    }

    private static JSONArray parseArray(String value) {
        try { return new JSONArray(value); } catch (JSONException invalid) { return null; }
    }

    private static List<String> splitList(String value) {
        if (value == null || value.isBlank()) return List.of();
        ArrayList<String> result = new ArrayList<>();
        for (String item : value.split("[|,]")) {
            String clean = item.trim();
            if (!clean.isEmpty()) result.add(clean);
        }
        return result;
    }

    private static String normalizedPrompt(String value) {
        return switch (value) { case "card", "both" -> value; default -> "text"; };
    }
    private static String normalizedMediaMode(String value) {
        return switch (value) { case "custom", "none" -> value; default -> "global"; };
    }
    private static String normalizedMediaOrder(String value) {
        return switch (value) { case "before", "after", "none" -> value; default -> "none"; };
    }
    private static String camel(String snake) {
        StringBuilder result = new StringBuilder(snake.length());
        boolean upper = false;
        for (char c : snake.toCharArray()) {
            if (c == '_') upper = true;
            else { result.append(upper ? Character.toUpperCase(c) : c); upper = false; }
        }
        return result.toString();
    }

    private final class Chain {
        final long id;
        final String type, groupId, memberId;
        String snapshotName;
        final Settings settings;
        final AtomicBoolean finished = new AtomicBoolean();
        Variables variables;
        String avatarUrl = "";
        int promptCursor, mediaCursor, completedStages;
        int workers, enteredCallbacks;
        Runnable continuation;
        long continuationDelay;
        boolean released;
        Chain(long id, String type, String groupId, String memberId, String snapshotName, Settings settings) {
            this.id = id; this.type = type; this.groupId = groupId; this.memberId = memberId;
            this.snapshotName = snapshotName; this.settings = settings;
        }
        boolean active() { return !finished.get() && !closed && context.isActive(); }
        long weightBytes() {
            requireWeight(null, "", snapshotName);
            return MAX_CHAIN_WEIGHT;
        }
        void setMember(Variables values, String avatar) {
            requireWeight(values, avatar, "");
            variables = values;
            avatarUrl = avatar;
            snapshotName = "";
        }
        private void requireWeight(Variables values, String avatar, String snapshot) {
            // 1 KiB covers Chain/Settings, cursors, cache/set nodes and the single pending stage.
            // Shared configuration references are charged once by configurationWeight().
            var seen = new java.util.IdentityHashMap<Object, Boolean>();
            long weight = CHAIN_FIXED_WEIGHT + graphWeight(groupId, seen) + graphWeight(memberId, seen)
                    + graphWeight(type, seen) + graphWeight(snapshot, seen) + graphWeight(avatar, seen);
            if (values != null) {
                weight += 96L;
                for (String value : List.of(values.userWxid, values.userName, values.groupNickname,
                        values.realNameTail, values.gender, values.region, values.groupName, values.time))
                    weight += graphWeight(value, seen);
            }
            if (weight > MAX_CHAIN_WEIGHT)
                throw new RejectedExecutionException("Group leave reply chain exceeds 8192-byte retained-state admission");
        }
        boolean enterWorker() {
            synchronized (lock) {
                if (!active()) return false;
                if (workers != 0) throw new IllegalStateException("Group leave chain worker overlap");
                workers++;
                return true;
            }
        }
        boolean enterCallback() {
            synchronized (lock) {
                if (!active()) return false;
                enteredCallbacks++;
                return true;
            }
        }
        void exitCallback() {
            synchronized (lock) { enteredCallbacks--; releaseIfSettled(); }
        }
        void enqueue(long delay, Runnable work) {
            synchronized (lock) {
                if (!active()) { finish(); return; }
                continuationDelay = delay;
                continuation = work;
            }
        }
        void workerExited() {
            Runnable next;
            long delay;
            synchronized (lock) {
                workers--;
                if (!active()) finish();
                releaseIfSettled();
                next = continuation;
                delay = continuationDelay;
                continuation = null;
            }
            // TaskOwner has released the previous slot before invoking this signal.
            if (next == null) return;
            if (delay == 0L) submit(this, next);
            else if (!post(this, delay, next)) finish();
        }
        void finish() {
            synchronized (lock) {
                finished.set(true);
                continuation = null;
                releaseIfSettled();
            }
        }
        private void releaseIfSettled() {
            if (released || !finished.get() || workers != 0 || enteredCallbacks != 0) return;
            try {
                chains.remove(id);
                released = true;
                activeChains.remove(this);
                closeStateIfSettled();
            } catch (Exception failure) { context.reportCleanup(failure); }
        }
    }

    private void closeStateIfSettled() {
        PaymentFavoriteSender favorite = favoriteSender;
        if (closed && activeChains.isEmpty() && !stateClosed
                && (favorite == null || favorite.cleanupComplete())) {
            if (chains != null) chains.close();
            stateClosed = true;
        }
    }

    @Override public void close() {
        List<Chain> pending;
        synchronized (lock) {
            closed = true;
            pending = List.copyOf(activeChains);
        }
        synchronized (this) { if (favoriteSender != null) favoriteSender.close(); }
        PaymentComponentQueue queue = callbacks;
        if (queue != null) queue.close();
        for (Chain chain : pending) chain.finish();
        synchronized (lock) { closeStateIfSettled(); }
    }

    @Override public boolean cleanupComplete() {
        synchronized (lock) {
            closeStateIfSettled();
            return closed && activeChains.isEmpty() && stateClosed;
        }
    }

    private static final class RenderWorkspace {
        private final String stage;
        private long used;
        RenderWorkspace(String stage) { this.stage = stage; }
        void reserve(long bytes) {
            if (bytes < 0 || used > MAX_RENDER_WORKSPACE_BYTES - bytes)
                throw new RenderCapacityException("Group leave reply " + stage + " render workspace exceeds 2 MiB");
            used += bytes;
        }
    }

    private static final class RenderCapacityException extends RejectedExecutionException {
        RenderCapacityException(String message) { super(message); }
    }

    private record MentionReplacement(int start, int end, String value) { }

    private record Variables(String userWxid, String userName, String groupNickname, String realNameTail,
                             String gender, String region, String groupName, String time) { }
    private record ReplyTask(String type, long delayMs, ThrowingAction action) { }
    private record AtContent(String content, List<String> memberIds) { }
    @FunctionalInterface private interface ThrowingAction { void run() throws Exception; }
}
