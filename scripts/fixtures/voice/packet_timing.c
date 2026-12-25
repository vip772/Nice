// Test-only input generator, linked only into the Linux test library.
#include <jni.h>
#include <stdlib.h>
#include "SKP_Silk_SDK_API.h"

JNIEXPORT jbyteArray JNICALL Java_PacketTiming_packet(
        JNIEnv *env, jclass type, jint hz, jint frames, jint seed) {
    int bytes = 0;
    if (SKP_Silk_SDK_Get_Encoder_Size(&bytes) || bytes <= 0) return NULL;
    void *state = malloc(bytes);
    if (!state) return NULL;
    SKP_SILK_SDK_EncControlStruct status, cfg = {
        .API_sampleRate = hz, .maxInternalSampleRate = hz, .packetSize = frames * hz / 50,
        .bitRate = 25000, .complexity = 2
    };
    SKP_int16 pcm[5 * 480], n = 1024;
    SKP_uint8 data[1024];
    unsigned x = seed;
    for (int i = 0; i < cfg.packetSize; ++i) {
        x = x * 1664525u + 1013904223u;
        pcm[i] = seed ? (int)(x >> 18) - 8192 : 0;
    }
    int error = SKP_Silk_SDK_InitEncoder(state, &status) ||
        SKP_Silk_SDK_Encode(state, &cfg, pcm, cfg.packetSize, data, &n);
    free(state);
    if (error || n <= 0) return NULL;
    jbyteArray result = (*env)->NewByteArray(env, n);
    if (result) (*env)->SetByteArrayRegion(env, result, 0, n, (jbyte *)data);
    return result;
}
