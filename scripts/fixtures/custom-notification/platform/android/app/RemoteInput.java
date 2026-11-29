package android.app;

public final class RemoteInput {
    public final String key;
    public final CharSequence label;
    public final boolean freeForm;
    private RemoteInput(String key,CharSequence label,boolean freeForm){this.key=key;this.label=label;this.freeForm=freeForm;}
    public static android.os.Bundle getResultsFromIntent(android.content.Intent i){return i.extras.getBundle("results");}
    public static final class Builder {
        private final String key;private CharSequence label;private boolean freeForm;
        public Builder(String key){this.key=key;}
        public Builder setLabel(CharSequence label){this.label=label;return this;}
        public Builder setAllowFreeFormInput(boolean value){freeForm=value;return this;}
        public RemoteInput build(){return new RemoteInput(key,label,freeForm);}
    }
}
