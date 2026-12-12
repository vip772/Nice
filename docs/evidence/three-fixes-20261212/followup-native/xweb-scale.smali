# file_id=0 method_idx=15715 source="/sdcard/Download/Operit/xweb1560039-static.apk" entry="classes.dex" descriptor="Lorg/chromium/ui/display/PhysicalDisplayAndroid;->getForcedDIPScale()F"
.method public static getForcedDIPScale()F
    .registers 4

    sget-object v0, Lorg/chromium/ui/display/PhysicalDisplayAndroid;->sForcedDIPScale:Ljava/lang/Float;
    if-nez v0, :label_0039
    sget-object v0, Lorg/chromium/base/CommandLine;->sInstance:Lorg/chromium/base/CommandLine;
    const-string v1, "force-device-scale-factor"
    invoke-virtual {v0, v1}, Lorg/chromium/base/CommandLine;->getSwitchValue(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    const/4 v1, 0x0
    if-eqz v0, :label_0033
    :label_000f
    invoke-static {v0}, Ljava/lang/Float;->valueOf(Ljava/lang/String;)Ljava/lang/Float;
    move-result-object v2
    invoke-virtual {v2}, Ljava/lang/Float;->floatValue()F
    move-result v2
    :label_0017
    goto :label_0019
    :label_0018
    move v2, v1
    :label_0019
    cmpg-float v3, v2, v1
    if-gtz v3, :label_0032
    const-string v2, "Ignoring invalid forced DIP scale: "
    invoke-virtual {v2, v0}, Ljava/lang/String;->concat(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    sget-object v2, Lorg/chromium/base/Log;->sCallbackLog:Lcom/tencent/xweb/XWebLog$1;
    const-string v3, "DisplayAndroid"
    if-eqz v2, :label_002e
    const/4 v2, 0x1
    invoke-static {v3, v2, v0}, Lcom/tencent/xweb/XWebCommJni;->Xlog(Ljava/lang/String;ILjava/lang/String;)V
    goto :label_0033
    :label_002e
    invoke-static {v3, v0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I
    goto :label_0033
    :label_0032
    move v1, v2
    :label_0033
    invoke-static {v1}, Ljava/lang/Float;->valueOf(F)Ljava/lang/Float;
    move-result-object v0
    sput-object v0, Lorg/chromium/ui/display/PhysicalDisplayAndroid;->sForcedDIPScale:Ljava/lang/Float;
    :label_0039
    invoke-virtual {v0}, Ljava/lang/Float;->floatValue()F
    move-result v0
    return v0
    .catch Ljava/lang/NumberFormatException; {:label_000f .. :label_0017} :label_0018
.end method
