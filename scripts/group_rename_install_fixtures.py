"""Explicit host boundaries for the real rename installer, not ART or native sending evidence."""
def build():
    out = {
'android/app/Application.java': '''package android.app;
public final class Application { public ClassLoader getClassLoader(){return getClass().getClassLoader();} }''',
'com/nice/mm/runtime/host/HostDomains.java': '''package com.nice.mm.runtime.host;
import com.nice.mm.core.host.CapabilityKey;
public final class HostDomains {public static final CapabilityKey<HostDirectory> DIRECTORY=new CapabilityKey<>("host.directory.v1",HostDirectory.class);}''',
'com/nice/mm/runtime/host/grouprename/InstallBoundary.kt': '''package com.nice.mm.runtime.host.grouprename
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.grouprename.GroupRenameMonitor
import com.nice.mm.runtime.host.HostDirectory
internal object InstallBoundary {
 val events = java.util.concurrent.CopyOnWriteArrayList<String>()
 var failSender = false
}
internal class GroupRenameVariables(app: Application, rooms: GroupRenameDirectory, directory: HostDirectory) {
 fun values(room: String, rename: GroupRenameMonitor.Rename, sources: List<String>) = GroupRenameText.variables.associateWith { "fixture" }
 fun mentionName(room: String, member: String) = member
}
internal class GroupRenameNotices(feature: FeatureContext, loader: ClassLoader) {
 fun insert(room: String, text: String, current: () -> Boolean) { if (current()) InstallBoundary.events.add("notice") }
}
internal class GroupRenameSender(feature: FeatureContext, loader: ClassLoader, current: () -> Boolean, mention: (String,String) -> String) {
 init { check(!InstallBoundary.failSender) { "fixture sender install" } }
 fun sendText(room: String, text: String) { InstallBoundary.events.add("text") }
 fun sendCard(room: String, title: String, description: String, avatar: String) { InstallBoundary.events.add("card") }
 fun close() { }
}''',
    }
    for backend in ('android.database.sqlite','com.tencent.wcdb.database','com.tencent.wcdb.compat'):
        out[backend.replace('.','/')+'/SQLiteDatabase.java'] = '''package %s;
import android.content.ContentValues;
public final class SQLiteDatabase {
 public long insertWithOnConflict(String t,String n,ContentValues v,int c){return 1;}
 public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){return 1;}
}''' % backend
    return out
