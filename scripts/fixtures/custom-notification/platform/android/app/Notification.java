package android.app;

/** Captures builder output as data. All notification decisions remain in production code. */
public class Notification implements Cloneable,android.os.Parcelable {
    public static final int DEFAULT_SOUND=1,DEFAULT_VIBRATE=2,PRIORITY_HIGH=1;
    public static final String CATEGORY_MESSAGE="msg",EXTRA_LARGE_ICON="android.largeIcon",EXTRA_TITLE="android.title",
        EXTRA_TEXT="android.text",EXTRA_BIG_TEXT="android.bigText",EXTRA_TEXT_LINES="android.textLines",
        EXTRA_SUMMARY_TEXT="android.summaryText",EXTRA_SHOW_WHEN="android.showWhen",EXTRA_SHOW_CHRONOMETER="android.showChronometer",
        EXTRA_REMOTE_INPUT_HISTORY="android.remoteInputHistory";
    public android.graphics.Bitmap largeIcon;
    public android.graphics.drawable.Icon mLargeIcon;
    public android.os.Bundle extras=new android.os.Bundle();
    public String fixtureContent="native",channelId;
    public long when;
    public CharSequence tickerText;
    public PendingIntent contentIntent;
    public int number,defaults,flags;
    public Action[] actions;
    public boolean onlyOnce;
    public long[] vibrate;
    public Style style;
    public String getChannelId(){return channelId;}
    public Notification clone(){
        Notification n=new Notification();n.largeIcon=largeIcon;n.mLargeIcon=mLargeIcon;n.extras=new android.os.Bundle(extras);
        n.fixtureContent=fixtureContent;n.channelId=channelId;n.when=when;n.tickerText=tickerText;n.contentIntent=contentIntent;
        n.number=number;n.defaults=defaults;n.flags=flags;n.actions=actions==null?null:actions.clone();n.onlyOnce=onlyOnce;n.vibrate=vibrate;n.style=style;return n;
    }
    public static class Style{}
    public static class InboxStyle extends Style {
        public final java.util.List<String> lines=new java.util.ArrayList<>();public CharSequence title,summary;
        public InboxStyle setBigContentTitle(CharSequence s){title=s;return this;}
        public InboxStyle setSummaryText(CharSequence s){summary=s;return this;}
        public InboxStyle addLine(CharSequence s){lines.add(s.toString());return this;}
    }
    public static class BigTextStyle extends Style {
        public BigTextStyle bigText(CharSequence s){return this;}public BigTextStyle setBigContentTitle(CharSequence s){return this;}
    }
    public static class Action {
        public static final int SEMANTIC_ACTION_REPLY=1;
        public final CharSequence title;public final PendingIntent actionIntent;
        public final RemoteInput[] remoteInputs;public final boolean generatedReplies;public final int semanticAction;
        Action(Builder b){title=b.title;actionIntent=b.intent;remoteInputs=b.inputs.toArray(new RemoteInput[0]);generatedReplies=b.generated;semanticAction=b.semantic;}
        public static class Builder {
            private final CharSequence title;private final PendingIntent intent;
            private final java.util.List<RemoteInput> inputs=new java.util.ArrayList<>();private boolean generated;private int semantic;
            public Builder(int icon,CharSequence title,PendingIntent intent){this.title=title;this.intent=intent;}
            public Builder addRemoteInput(RemoteInput r){inputs.add(r);return this;}
            public Builder setAllowGeneratedReplies(boolean b){generated=b;return this;}
            public Builder setSemanticAction(int n){semantic=n;return this;}
            public Action build(){return new Action(this);}
        }
    }
    public static class Builder {
        private final Notification n;
        private final java.util.List<Action> actions=new java.util.ArrayList<>();
        public Builder(android.content.Context c){n=new Notification();}
        public Builder(android.content.Context c,String channel){this(c);n.channelId=channel;}
        private Builder(Notification source){n=source.clone();if(n.actions!=null)actions.addAll(java.util.Arrays.asList(n.actions));}
        public static Builder recoverBuilder(android.content.Context c,Notification n){return new Builder(n);}
        public Builder setSmallIcon(int v){return this;}
        public Builder setContentTitle(CharSequence v){n.extras.putCharSequence(EXTRA_TITLE,v);return this;}
        public Builder setContentText(CharSequence v){n.extras.putCharSequence(EXTRA_TEXT,v);return this;}
        public Builder setTicker(CharSequence v){n.tickerText=v;return this;}
        public Builder setNumber(int v){n.number=v;return this;}
        public Builder setWhen(long v){n.when=v;return this;}
        public Builder setShowWhen(boolean v){n.extras.putBoolean(EXTRA_SHOW_WHEN,v);return this;}
        public Builder setUsesChronometer(boolean v){n.extras.putBoolean(EXTRA_SHOW_CHRONOMETER,v);return this;}
        public Builder setAutoCancel(boolean v){return this;}
        public Builder setOnlyAlertOnce(boolean v){n.onlyOnce=v;return this;}
        public Builder setCategory(String v){return this;}public Builder setPriority(int v){return this;}
        public Builder setContentIntent(PendingIntent v){n.contentIntent=v;return this;}
        public Builder setDefaults(int v){n.defaults=v;return this;}public Builder setSound(android.net.Uri v){return this;}
        public Builder setVibrate(long[] v){n.vibrate=v;return this;}
        public Builder setStyle(Style v){n.style=v;return this;}
        public Builder setExtras(android.os.Bundle v){n.extras.putAll(v);return this;}
        public Builder addAction(Action a){actions.add(a);return this;}
        public Builder setRemoteInputHistory(CharSequence[] v){n.extras.putCharSequenceArray(EXTRA_REMOTE_INPUT_HISTORY,v);return this;}
        public Builder setLargeIcon(android.graphics.Bitmap b){return (Builder)com.nice.mm.runtime.NotificationJvmBridge.call(this,"setLargeIcon",new Class[]{android.graphics.Bitmap.class},new Object[]{b},a->{n.largeIcon=(android.graphics.Bitmap)a[0];return this;});}
        public Builder setLargeIcon(android.graphics.drawable.Icon i){n.mLargeIcon=i;return this;}
        public Notification build(){n.actions=actions.toArray(new Action[0]);return n;}
    }
    public void writeToParcel(android.os.Parcel p,int f){}public int describeContents(){return 0;}
}
