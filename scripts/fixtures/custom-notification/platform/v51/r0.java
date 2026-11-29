package v51;
public final class r0 extends com.tencent.mm.modelbase.m1 {
    public final String talker,text;
    public r0(String talker,String text,int type,int flags,long id,String source){
        if(type!=1||flags!=0||id!=0||!source.isEmpty())throw new AssertionError("native plain text signature");
        this.talker=talker;this.text=text;
        com.nice.mm.runtime.NotificationActionFixture.boundary("text-prepare");
    }
    public r0(String talker,String text,int type,int flags,Object users,String source){throw new AssertionError("notification reply must not manufacture mentions");}
}
