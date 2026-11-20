package com.nice.mm.runtime;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.snsfake.SnsFakeFeatureKt;
import com.nice.mm.runtime.host.forward.ForwardContact;
import com.nice.mm.runtime.host.snsfake.*;
import org.json.JSONObject;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.*;
/** Production shared lifecycle and wire merge; Android/host execution is a JVM boundary. */
public final class SnsFakeSharedChecks {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static byte[] target(){return null;}
 static Object call(FeatureInterceptor hook, AtomicInteger count, Throwable failure)throws Throwable {
  return hook.invoke(new FeatureInvocation(){
   public Object receiver(){return null;}public Object argument(int n){throw new IndexOutOfBoundsException();}
   public int argumentCount(){return 0;}public void argument(int n,Object v){throw new IndexOutOfBoundsException();}
   public Object result(){return null;}public Object proceed()throws Throwable{count.incrementAndGet();if(failure!=null)throw failure;return new byte[]{8,1};}
   public Object proceedWith(Object r,Object[] a)throws Throwable{return proceed();}
  });
 }
 static void commentAppend() throws org.json.JSONException {
  var post = new JSONObject();
  var a = contact("a");
  var b = contact("b");
  var c = contact("c");
  var d = contact("d");
  var e = contact("e");
  SnsFakeFeatureKt.appendFakeComments(post, List.of(a, b, c), "第一批", 100000L);
  var firstBatch = post.getJSONArray("comments").toString();
  var saved = new JSONObject(post.toString());
  SnsFakeFeatureKt.appendFakeComments(saved, List.of(a, b, c, d, e, e), "第二批", 200000L);
  var comments = saved.getJSONArray("comments");
  check(comments.length() == 5);
  var ids = new HashSet<String>();
  var firstThree = new org.json.JSONArray();
  for (int i = 0; i < comments.length(); i++) {
   var comment = comments.getJSONObject(i);
   check(ids.add(comment.getString("id")));
   check(comment.getString("author").equals(List.of("a", "b", "c", "d", "e").get(i)));
   check(comment.getString("text").equals(i < 3 ? "第一批" : "第二批"));
   check(comment.getLong("time") == (i < 3 ? 100000L : 200000L));
   if (i < 3) firstThree.put(comment);
  }
  check(firstBatch.equals(firstThree.toString()));
  var snapshot = comments.toString();
  SnsFakeFeatureKt.appendFakeComments(saved, List.of(d, e), "不应覆盖", 300000L);
  check(snapshot.equals(saved.getJSONArray("comments").toString()));
 }
 static ForwardContact contact(String id) {
  return new ForwardContact(id, id, false, false, List.of(), "");
 }
 public static void main(String[] args)throws Throwable {
   commentAppend();
  Method method=im.t6.class.getMethod("p0");
  for(boolean reverse:new boolean[]{false,true})for(int cycle=0;cycle<20;cycle++){
   var errors=new ArrayList<Throwable>();var installed=new AtomicReference<FeatureInterceptor>();var closes=new AtomicInteger();
   var budget=new ResourceBudget(20,10,2);
   var adapter=new SharedSnsTargets((m,c)->{installed.set(c);return ()->{closes.incrementAndGet();};},budget,errors::add);
   FeatureInterceptor bad=c->{c.proceed();throw new IllegalStateException();};
   AutoCloseable a=adapter.subscribe(method,reverse?"sns_fake_comment":"sns_fake_like",bad);
   AutoCloseable b=adapter.subscribe(method,reverse?"sns_fake_like":"sns_fake_comment",FeatureInvocation::proceed);
   var count=new AtomicInteger();check(call(installed.get(),count,null) instanceof byte[]);check(count.get()==1&&errors.size()==1);
   Throwable nativeFailure=new IllegalArgumentException();try{call(installed.get(),count,nativeFailure);throw new AssertionError();}catch(Throwable f){check(f==nativeFailure);}
   a.close();a.close();check(closes.get()==0);count.set(0);call(installed.get(),count,null);check(count.get()==1);
   b.close();check(closes.get()==1&&budget.used()==0);
  }
  {
   var budget=new ResourceBudget(20,10,2);var installed=new AtomicReference<FeatureInterceptor>();
   var failClose=new AtomicBoolean(true);var errors=new ArrayList<Throwable>();
   var adapter=new SharedSnsTargets((m,c)->{installed.set(c);return ()->{if(failClose.get())throw new IllegalStateException();};},budget,errors::add);
   var handle=adapter.subscribe(method,"sns_fake_like",FeatureInvocation::proceed);
   try{handle.close();throw new AssertionError();}catch(IllegalStateException expected){}
   check(budget.used()==1);
   try{adapter.subscribe(method,"sns_fake_comment",FeatureInvocation::proceed);throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
   check(budget.used()==1);failClose.set(false);handle.close();check(budget.used()==0);
   var survivor=adapter.subscribe(method,"sns_fake_comment",FeatureInvocation::proceed);
   survivor.close();check(budget.used()==0);
  }
  var codec=new FakeInteractionCodec(()->100000L);
  var like=new FakeEntry(List.of(new FakeLike("like-user","Like")),List.of(),List.of(),List.of());
  var comment=new FakeEntry(List.of(),List.of(new FakeComment("comment-id","comment-user","Comment","text",100000L)),List.of(),List.of());
  byte[] source={8,1};
  for(boolean reverse:new boolean[]{false,true}){
   byte[] merged=source;
   for(int i=0;i<20;i++){
    merged=reverse?codec.merge(codec.merge(merged,comment,comment,false,true),like,like,true,false):codec.merge(codec.merge(merged,like,like,true,false),comment,comment,false,true);
    check(Arrays.equals(merged,codec.merge(merged,like,like,true,false)));
    check(Arrays.equals(merged,codec.merge(merged,comment,comment,false,true)));
   }
   check(codec.matchesFakeCommentId(codec.commentNodeId("comment-id"),comment));
   byte[] onlyComments=codec.merge(merged,new FakeEntry(),like,false,false);
   check(Arrays.equals(onlyComments,codec.merge(source,comment,comment,false,true)));
  }
  System.out.println("PASS SNS shared 20 cycles both orders: native once/errors/independent close; production codec refresh idempotence and owner-type isolation");
 }
}
