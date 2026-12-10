package android.content;public class Context{public static final String NOTIFICATION_SERVICE="notification";public Object getSystemService(String name){return null;}public static final int BIND_AUTO_CREATE=1;public java.io.File getFilesDir(){return new java.io.File(System.getProperty("nice.plugin.test.files",System.getProperty("java.io.tmpdir")),"files");}
public java.io.File getCodeCacheDir(){return new java.io.File(System.getProperty("nice.plugin.test.files",System.getProperty("java.io.tmpdir")),"cache");}
public android.content.Context getApplicationContext(){return this;}
public java.io.File[] getExternalMediaDirs(){return new java.io.File[]{new java.io.File(System.getProperty("nice.plugin.test.files",System.getProperty("java.io.tmpdir")),"Android/media/com.tencent.mm")};}
public java.io.File getCacheDir(){return getCodeCacheDir();}
public android.content.ContentResolver getContentResolver(){return new android.content.ContentResolver();}
public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}
public String getPackageName(){return "com.tencent.mm";}
public android.content.pm.ApplicationInfo getApplicationInfo(){return new android.content.pm.ApplicationInfo();}
public android.content.res.Resources getResources(){return new android.content.res.Resources();}public ClassLoader getClassLoader(){return getClass().getClassLoader();}}
