"""Exercise production HostSession against controlled Binder/lifecycle boundaries, not Android tasks."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
fixtures = {
'android/os/RemoteException.java': 'package android.os; public class RemoteException extends Exception {}',
'android/os/IBinder.java': '''package android.os; public interface IBinder { interface DeathRecipient { void binderDied(); }
 void linkToDeath(DeathRecipient d,int flags) throws RemoteException; boolean unlinkToDeath(DeathRecipient d,int flags); boolean isBinderAlive(); }''',
'android/os/Looper.java': 'package android.os; public class Looper { public static Looper getMainLooper(){return new Looper();} }',
'android/os/Handler.java': '''package android.os; public class Handler { public static final java.util.List<Runnable> tasks=new java.util.ArrayList<>();
 public Handler(Looper l){} public boolean post(Runnable r){tasks.add(r);return true;} public void removeCallbacksAndMessages(Object o){tasks.clear();}
 public static void drain(){while(!tasks.isEmpty())tasks.remove(0).run();} }''',
'android/os/Bundle.java': 'package android.os; public class Bundle { public IBinder binder; public IBinder getBinder(String key){return binder;} }',
'android/content/Intent.java': 'package android.content; public class Intent { public android.os.Bundle extras=new android.os.Bundle(); public android.os.Bundle getExtras(){return extras;} }',
'android/app/Activity.java': '''package android.app; public class Activity { public boolean root=true; public int removed,finished;
 public boolean isTaskRoot(){return root;} public void finishAndRemoveTask(){removed++;} public void finish(){finished++;} }''',
'SessionCheck.java': '''import android.os.*; import android.app.*; import android.content.*; import com.nice.mm.HostSession;
public class SessionCheck {
 static void check(boolean v){if(!v)throw new AssertionError();}
 static class Token implements IBinder { boolean alive=true; int links,unlinks; DeathRecipient death;
 public void linkToDeath(DeathRecipient d,int f)throws RemoteException{if(!alive)throw new RemoteException();death=d;links++;}
 public boolean unlinkToDeath(DeathRecipient d,int f){check(death==d);death=null;unlinks++;return true;}
 public boolean isBinderAlive(){return alive;} void die(){alive=false;if(death!=null)death.binderDied();} }
 static Intent intent(Token token){var i=new Intent();i.extras.binder=token;return i;}
 public static void main(String[] args){
 var activity=new Activity();int[] ended={0};var session=new HostSession(activity,()->ended[0]++);
 check(!session.attach(new Intent())&&activity.removed==1&&ended[0]==1);
 var dead=new Token();dead.alive=false;check(!session.attach(intent(dead))&&activity.removed==2);
 for(int n=0;n<20;n++){
 var live=new Token();check(session.attach(intent(live))&&session.check());live.die();
 // Resume/touch before death message dispatch must already deny the operation.
 check(!session.check());Handler.drain();check(live.unlinks==1);
 }
 var old=new Token();check(session.attach(intent(old)));var late=old.death;
 var current=new Token();check(session.attach(intent(current)));late.binderDied();Handler.drain();check(session.check());
 session.close();session.close();check(current.unlinks==1&&!session.check());
 activity.root=false;var choice=new Token();check(session.attach(intent(choice)));choice.die();Handler.drain();check(activity.finished==1);
 var rotate=new Token();check(session.attach(intent(rotate)));session.close();check(rotate.alive&&rotate.unlinks==1);
 check(session.attach(intent(rotate))&&session.check());session.close();
 System.out.println("PASS: production host session missing/dead/restart token, 20 death cycles, early resume/touch rejection, stale callback isolation, idempotent unlink, task-root removal vs child finish, recreation");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='nice-host-session-') as output:
    directory = Path(output)
    for name, text in fixtures.items():
        path = directory/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
    sources = list(directory.rglob('*.java')) + [root/'app/src/main/java/com/nice/mm/HostSession.java']
    subprocess.run(['javac', '--release', '17', '-d', output, *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', output, 'SessionCheck'], check=True)
