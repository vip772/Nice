#include <jni.h>
extern "C" JNIEXPORT jint JNICALL
Java_sample_nice_plugin_NativeBridge_value(JNIEnv*, jclass) { return 42; }
JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) { return JNI_VERSION_1_6; }
