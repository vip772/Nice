package com.nice.mm.runtime;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import com.nice.mm.runtime.host.forward.ForwardShareProvider;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Production Provider + real disk. Binder identity and Android grants are explicit JVM doubles. */
public final class ForwardShareProviderChecks {
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    private interface Work { void run() throws Exception; }
    private static void denied(Work work) throws Exception {
        try { work.run(); throw new AssertionError("Expected caller denial"); }
        catch (SecurityException expected) { }
    }
    private static void missing(Work work) throws Exception {
        try { work.run(); throw new AssertionError("Expected unavailable file"); }
        catch (FileNotFoundException expected) { }
    }
    private static Bundle metadata() {
        Bundle value=new Bundle();value.putLong("bytes",4L);value.putString("extension","jpg");return value;
    }
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("nice-share-provider-");
        try {
            Context context=new Context(root.toFile());
            context.pm.packages.put(200,new String[]{"com.tencent.mm"});
            context.pm.packages.put(201,new String[]{"other.app"});
            context.pm.packages.put(202,new String[]{"com.tencent.mm","shared.uid.app"});
            ForwardShareProvider provider=new ForwardShareProvider();provider.attach(context);check(provider.onCreate(),"Provider created");
            for(int uid:new int[]{201,202,999}) {Binder.callingUid=uid;denied(()->provider.call("stage",null,metadata()));}
            Binder.callingUid=200;Bundle staged=provider.call("stage",null,metadata());
            check(staged.getBoolean("ok"),"Host stage admitted");String token=staged.getString("token");Uri uri=Uri.parse(staged.getString("uri"));
            Binder.callingUid=201;denied(()->provider.openFile(uri,"w"));denied(()->provider.openFile(uri,"r"));
            denied(()->provider.query(uri,null,null,null,null));denied(()->provider.call("commit",token,null));denied(()->provider.call("abort",token,null));
            Binder.callingUid=200;denied(()->provider.openFile(uri,"r"));
            check(!provider.call("commit",token,null).getBoolean("ok"),"Incomplete publication refused");
            check(context.grants.isEmpty(),"Failed commit grants no read access");
            try(var fd=provider.openFile(uri,"w")) {new FileOutputStream(fd.getFileDescriptor()).write(new byte[]{1,2,3,4});}
            check(provider.call("commit",token,null).getBoolean("ok"),"Exact completed payload published");
            check(context.grants.contains("200:"+uri),"Commit explicitly grants host read");
            try(var fd=provider.openFile(uri,"r")) {check(new FileInputStream(fd.getFileDescriptor()).read()==1,"Granted host reads real bytes");}
            Binder.callingUid=201;denied(()->provider.openFile(uri,"r"));denied(()->provider.query(uri,null,null,null,null));
            context.grant(201,uri);
            try(var fd=provider.openFile(uri,"r")) {check(new FileInputStream(fd.getFileDescriptor()).read()==1,"Explicitly granted external reader admitted");}
            try(Cursor cursor=provider.query(uri,null,null,null,null)) {
                check(cursor.moveToFirst(),"Granted metadata row");check(cursor.getString(0).equals("forward.jpg")&&cursor.getLong(1)==4,"Safe name and actual size");
            }
            denied(()->provider.openFile(uri,"w"));missing(()->provider.openFile(uri,"rw"));
            context.revokeUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            denied(()->provider.openFile(uri,"r"));denied(()->provider.query(uri,null,null,null,null));
            Binder.callingUid=100;
            try(var fd=provider.openFile(uri,"r")) {check(new FileInputStream(fd.getFileDescriptor()).read()==1,"Provider's own UID may read without grant");}
            missing(()->provider.openFile(Uri.parse("content://wrong/"+token),"r"));
            missing(()->provider.openFile(Uri.parse("content://"+ForwardShareProvider.AUTHORITY+"/a/b"),"r"));
            check(provider.call("abort",token,null).getBoolean("ok"),"Own UID abort admitted");missing(()->provider.openFile(uri,"r"));
            check(context.revocations>0&&context.grants.isEmpty(),"Abort removes payload and revokes URI grants");
            check(provider.call("abort",token,null).getBoolean("ok"),"Repeated abort safe");
            System.out.println("PASS production Provider unauthorized UID/shared UID/write/read/query denial, exact publication and explicit grants, revocation, own UID, invalid URI and idempotent abort; Binder/grant enforcement are JVM doubles");
        } finally {
            try(var paths=Files.walk(root)) {for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}
        }
    }
}
