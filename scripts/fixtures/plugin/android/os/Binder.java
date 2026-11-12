package android.os;
import java.util.*;
public class Binder implements IBinder {public final java.util.List<DeathRecipient> recipients=new ArrayList<>();public boolean alive=true;
 public void linkToDeath(DeathRecipient death,int flags)throws RemoteException{if(!alive)throw new RemoteException();recipients.add(death);}
 public boolean unlinkToDeath(DeathRecipient death,int flags){return recipients.remove(death);}
 public void die(){alive=false;for(var death:List.copyOf(recipients))death.binderDied();recipients.clear();}
}
