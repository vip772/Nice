package com.nice.mm.runtime.config;
/** Explicit provider transport substitute. No production storage or Android authorization claim. */
public final class ConfigStore {
 public static final com.nice.mm.core.config.ConfigSchema SCHEMA=com.nice.mm.core.config.ConfigSchema.standard();
 public static final android.net.Uri URI=android.net.Uri.parse("content://com.nice.mm.config/settings");
}
