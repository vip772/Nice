package android.content.pm;
/** Test fixture for reading version information returned by PackageManager. */
public class PackageInfo {
    public int versionCode;
    public String versionName, packageName;
    public long lastUpdateTime;
    public long getLongVersionCode() { return versionCode; }
}
