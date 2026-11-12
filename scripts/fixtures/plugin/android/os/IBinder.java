package android.os;
public interface IBinder {interface DeathRecipient{void binderDied();}void linkToDeath(DeathRecipient death,int flags)throws RemoteException;boolean unlinkToDeath(DeathRecipient death,int flags);}
