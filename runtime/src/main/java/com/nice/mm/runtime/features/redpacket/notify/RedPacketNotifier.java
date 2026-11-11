package com.nice.mm.runtime.features.redpacket.notify;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.PaymentNoticeDelivery;
import com.nice.mm.runtime.host.payment.PaymentToastResources;
import com.nice.mm.runtime.host.payment.PaymentNotificationResources;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import com.nice.mm.runtime.host.payment.PaymentSoundResources;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import java.io.File;


/**
 * 红包通知层。
 * 只负责 Toast / 系统通知，不负责判断是否该通知，也不负责 Hook。
 */
public class RedPacketNotifier {
    private static final String DEFAULT_TAG = "[Hchat:RedPacketNotifier]";
    private static final String DEFAULT_CHANNEL_ID = "Hchat_redpacket_notify_manual_v2";
    private static final String DEFAULT_CHANNEL_NAME = "Hchat 红包提醒";
    private final Context hostContext;
    private final String tag;
    private final String channelId;
    private final String channelName;
    private final PaymentToastResources toasts;
    private final FeatureContext featureContext;
    private volatile boolean destroyed;
    private final PaymentSoundResources sounds;
    private final PaymentNotificationResources notices;
    private final com.nice.mm.runtime.host.payment.PaymentAvatarLoader avatars;
    private void reportStage() { featureContext.report(new IllegalStateException("Payment notification operation failed")); }
    public void destroy() {
        destroyed = true;
        toasts.close();
        sounds.close();
        notices.close();
        android.os.Vibrator vibrator = hostContext.getSystemService(android.os.Vibrator.class);
        if (vibrator != null) try { vibrator.cancel(); } catch (RuntimeException failure) { reportStage(); }
    }
    public RedPacketNotifier(FeatureContext featureContext, Context hostContext) throws Exception {
        this(featureContext, hostContext, DEFAULT_TAG, DEFAULT_CHANNEL_ID, DEFAULT_CHANNEL_NAME);
    }

    public RedPacketNotifier(FeatureContext featureContext, Context hostContext, String tag, String channelId, String channelName) throws Exception {
        this.featureContext = featureContext;
        Context application = hostContext.getApplicationContext();
        this.hostContext = application == null ? hostContext : application;
        this.tag = TextUtils.isEmpty(tag) ? DEFAULT_TAG : tag;
        this.channelId = TextUtils.isEmpty(channelId) ? DEFAULT_CHANNEL_ID : channelId;
        this.channelName = TextUtils.isEmpty(channelName) ? DEFAULT_CHANNEL_NAME : channelName;
        this.avatars = new com.nice.mm.runtime.host.payment.PaymentAvatarLoader(featureContext);
        this.notices = new PaymentNotificationResources(featureContext);
        this.toasts = new PaymentToastResources(featureContext, this.hostContext);
        this.sounds = new PaymentSoundResources(featureContext, this.hostContext);
        featureContext.own(this::destroy);
    }

    public void showToast(final String text) {
        try { toasts.show(text); }
        catch (java.util.concurrent.RejectedExecutionException rejected) { reportStage(); }
    }
    public void sendNotice(String title, String text, String toastText, boolean system, boolean toast) {
        sendNotice(title, text, toastText, null, null, 0, system, toast);
    }

    public void sendNotice(String title, String text, String toastText, String talker,
                           String nativeUrl, int idSalt, boolean system, boolean toast) {
        sendNotice(title, text, toastText, talker, nativeUrl, idSalt, system, toast, true, true, "");
    }

    public void sendNotice(String title, String text, String toastText, String talker,
                           String nativeUrl, int idSalt, boolean system, boolean toast,
                           boolean sound, boolean vibrate, String soundUri) {
        deliverNotice(title, text, toastText, talker, nativeUrl, idSalt, system, toast,
                sound, vibrate, soundUri, (channel, success) -> {});
    }
    public void deliverNotice(String title, String text, String toastText, String talker,
                             String nativeUrl, int idSalt, boolean system, boolean toast,
                             boolean sound, boolean vibrate, String soundUri,
                             PaymentNoticeDelivery.Completion completion) {
        long characters = length(title) + length(text) + length(toastText)
                + length(talker) + length(nativeUrl) + length(soundUri);
        if (destroyed || !featureContext.isActive() || !completion.isActive() || characters > 32768) {
            if (system) completion.complete(true, false);
            if (toast) completion.complete(false, false);
            return;
        }
        if (toast) {
            try {
                if (!toasts.show(toastText, success -> completion.complete(false, success), completion::isActive))
                    completion.complete(false, false);
            } catch (RuntimeException rejected) { completion.complete(false, false); reportStage(); }
        }
        if (system) {
            try {
                featureContext.submit(() -> completion.complete(true,
                        sendSystemNotice(title, text, talker, nativeUrl, idSalt, sound, vibrate, soundUri, completion)));
            } catch (RuntimeException rejected) { completion.complete(true, false); reportStage(); }
        }
    }
    private static long length(String value) { return value == null ? 0 : value.length(); }
    private boolean sendSystemNotice(String title, String text, String talker, String nativeUrl,
                                  int idSalt, boolean sound, boolean vibrate, String soundUri, PaymentNoticeDelivery.Completion completion) {
        if (destroyed || !featureContext.isActive() || !completion.isActive()) return false;
        PaymentNotificationResources.Entry owned = null;
        boolean published = false;
        try {
            NotificationManager nm = (NotificationManager)
                    hostContext.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            if (Build.VERSION.SDK_INT >= 24 && !nm.areNotificationsEnabled()) {
                reportStage();
                return false;
            }

            long[] vibration = vibrationPattern();
            String channelId = buildChannelId(vibrate);
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel channel = new NotificationChannel(
                        channelId,
                        channelName,
                        NotificationManager.IMPORTANCE_HIGH
                );
                channel.enableVibration(vibrate && vibrationMode() == 0);
                channel.setSound(null, null);
                nm.createNotificationChannel(channel);
                channel = nm.getNotificationChannel(channelId);
                if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                    reportStage();
                    return false;
                }
            }

            int icon = hostContext.getApplicationInfo().icon;
            if (icon == 0) icon = android.R.drawable.ic_dialog_info;

            Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(hostContext, channelId)
                    : new Notification.Builder(hostContext);

            owned = notices.begin(nm);
            if (owned == null) return false;
            PendingIntent contentIntent = notices.contentIntent(owned, hostContext, buildChatOpenIntents(talker));
            int defaults = 0;
            if (vibrate && vibrationMode() == 0) defaults |= Notification.DEFAULT_VIBRATE;
            builder.setSmallIcon(icon)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setTicker(text)
                    .setWhen(System.currentTimeMillis())
                    .setShowWhen(true)
                    .setAutoCancel(true)
                    .setPriority(Notification.PRIORITY_HIGH)
                    .setDefaults(defaults);
            if (Build.VERSION.SDK_INT < 26) {
                if (sound) builder.setSound(resolveSoundUri(soundUri));
                else builder.setSound(null);
                if (vibrate) builder.setVibrate(vibration);
            }
            if (contentIntent != null) builder.setContentIntent(contentIntent);
            android.graphics.Bitmap customAvatar = null;
            try { customAvatar = avatars.load(talker); }
            catch (Exception failure) { reportStage(); }
            if (customAvatar != null) builder.setLargeIcon(customAvatar);

            if (destroyed || !featureContext.isActive() || !completion.isActive()) return false;
            published = notices.publish(owned, builder.build());
            if (!published) return false;
            if (vibrate && vibrationMode() == 1 && Build.VERSION.SDK_INT >= 26) {
                android.os.Vibrator vibrator = hostContext.getSystemService(android.os.Vibrator.class);
                if (vibrator != null && featureContext.isActive() && !destroyed) {
                    vibrator.vibrate(android.os.VibrationEffect.createWaveform(vibration, -1));
                    if (destroyed || !featureContext.isActive()) vibrator.cancel();
                }
            }
            if (Build.VERSION.SDK_INT >= 26 && sound) {
                playManualNotificationSound(resolveSoundUri(soundUri));
            }
        } catch (Throwable e) {
            reportStage();
        } finally {
            if (owned != null) notices.finish(owned, published);
        }
        return published;
    }
    @SuppressWarnings("unchecked")
    private com.nice.mm.core.config.SettingKey<String> vibrationPatternKey() {
        return (com.nice.mm.core.config.SettingKey<String>) com.nice.mm.core.feature.AutoRedPacketSettings.BY_SOURCE_KEY.get("hb_notify_vibrate_pattern");
    }
    @SuppressWarnings("unchecked")
    private int vibrationMode() {
        return featureContext.setting((com.nice.mm.core.config.SettingKey<Integer>) com.nice.mm.core.feature.AutoRedPacketSettings.BY_SOURCE_KEY.get("hb_notify_vibrate_mode"));
    }
    private long[] vibrationPattern() {
        return com.nice.mm.core.feature.PaymentVibrationPattern.parse(featureContext.setting(vibrationPatternKey()));
    }
    private String buildChannelId(boolean vibrate) {
        return channelId + "_v" + (vibrate ? "1" : "0") + "_" + vibrationMode();
    }

    private Uri resolveSoundUri(String soundUri) {
        try {
            if (TextUtils.isEmpty(soundUri)) {
                return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            }
            String value = soundUri.trim();
            String prefix = com.nice.mm.runtime.config.PaymentMediaStore.PREFIX;
            if (value.startsWith(prefix)) return com.nice.mm.runtime.config.PaymentMediaStore.uriForReference(value);
            if (value.contains("://")) return Uri.parse(value);
            return Uri.fromFile(new File(value));
        } catch (Throwable ignored) {
            return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        }
    }

    private void playManualNotificationSound(Uri uri) {
        sounds.play(uri);
    }
    private Intent[] buildChatOpenIntents(String talker) {
        Intent home = null;
        Intent chat = null;
        try {
            home = new Intent();
            home.setComponent(new ComponentName(hostContext.getPackageName(),
                    "com.tencent.mm.ui.LauncherUI"));
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        } catch (Throwable ignored) {}
        if (home == null) {
            try {
                home = hostContext.getPackageManager()
                        .getLaunchIntentForPackage(hostContext.getPackageName());
                if (home != null) {
                    home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                }
            } catch (Throwable ignored) {}
        }
        if (!TextUtils.isEmpty(talker)) {
            try {
                chat = new Intent();
                chat.setComponent(new ComponentName(hostContext.getPackageName(),
                        "com.tencent.mm.ui.chatting.ChattingUI"));
                chat.putExtra("Chat_User", talker);
                chat.putExtra("Chat_Mode", 1);
                chat.putExtra("finish_direct", true);
                chat.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            } catch (Throwable ignored) {}
        }
        if (home != null && chat != null) return new Intent[]{home, chat};
        if (chat != null) return new Intent[]{chat};
        if (home != null) return new Intent[]{home};
        return null;
    }

}
