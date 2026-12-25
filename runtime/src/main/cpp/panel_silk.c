// Only private, mono PCM16 files from the voice panel worker enter this encoder.
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "SKP_Silk_SDK_API.h"
#include "SKP_Silk_SigProc_FIX.h"
#include "SKP_Silk_main.h"

enum { RATE = 24000, FRAME = RATE / 50, TARGET_BPS = 80000, PACKET_MAX = 1024 };

static int encode(JNIEnv *env, jobject active, jmethodID poll, FILE *pcm, FILE *silk,
                  void *state, int hz, int limit) {
    SKP_SILK_SDK_EncControlStruct status;
    SKP_SILK_SDK_EncControlStruct control = {
        .API_sampleRate = RATE, .maxInternalSampleRate = RATE, .packetSize = FRAME,
        .bitRate = TARGET_BPS, .complexity = 2
    };
    SKP_Silk_resampler_state_struct converter;
    if (SKP_Silk_SDK_InitEncoder(state, &status) ||
        SKP_Silk_resampler_init(&converter, hz, RATE)) return -1;
    if (fwrite("\002#!SILK_V3", 1, 10, silk) != 10) return -1;
    int left = limit - 12;
    // 40 ms contains an integral number of samples even at 11.025/22.05 kHz.
    const size_t block = hz / 25;
    SKP_int16 input[192000 / 25], samples[2 * FRAME];
    SKP_uint8 packet[PACKET_MAX + 2];
    int frames = 0;
    for (;;) {
        if (frames % 50 == 0) {
            jboolean live = (*env)->CallBooleanMethod(env, active, poll);
            if ((*env)->ExceptionCheck(env) || !live) return -1;
        }
        size_t n = fread(input, sizeof(*input), block, pcm);
        if (ferror(pcm)) return -1;
        if (!n) break;
        memset(input + n, 0, (block - n) * sizeof(*input));
        if (SKP_Silk_resampler(&converter, samples, input, (int)block)) return -1;
        const int count = n * 2 > block ? 2 : 1;
        for (int i = 0; i < count; ++i) {
            SKP_int16 length = PACKET_MAX;
            if (SKP_Silk_SDK_Encode(state, &control, samples + i * FRAME, FRAME,
                                    packet + 2, &length) || length < 1 || length > PACKET_MAX ||
                length + 2 > left) return -1;
            packet[0] = length & 255;
            packet[1] = length >> 8;
            if (fwrite(packet, 1, length + 2, silk) != (size_t)length + 2) return -1;
            left -= length + 2;
            ++frames;
        }
    }
    return frames && fwrite("\xff\xff", 1, 2, silk) == 2 ? 0 : -1;
}

JNIEXPORT jint JNICALL Java_me_yun_silk_SilkCodec_encodePanel(
        JNIEnv *env, jclass clazz, jstring source, jstring target, jint hz, jint limit, jobject active) {
    // Standard audio rates for which the SDK's 10/40 ms resampler batches close exactly.
    switch (hz) {
        case 8000: case 11025: case 12000: case 16000: case 22050: case 24000:
        case 32000: case 44100: case 48000: case 64000: case 88200: case 96000:
        case 176400: case 192000: break;
        default: return -1;
    }
    if (!source || !target || !active || limit <= 12) return -1;
    jclass supplier = (*env)->GetObjectClass(env, active);
    if (!supplier) return -1;
    jmethodID poll = (*env)->GetMethodID(env, supplier, "getAsBoolean", "()Z");
    if (!poll) return -1;
    const char *in = (*env)->GetStringUTFChars(env, source, NULL);
    if (!in) return -1;
    const char *out = (*env)->GetStringUTFChars(env, target, NULL);
    int result = -1;
    if (out) {
        SKP_int32 bytes = 0;
        FILE *pcm = fopen(in, "rb");
        FILE *silk = pcm ? fopen(out, "wb") : NULL;
        if (silk && !SKP_Silk_SDK_Get_Encoder_Size(&bytes) && bytes > 0) {
            void *state = malloc(bytes);
            if (state) {
                result = encode(env, active, poll, pcm, silk, state, hz, limit);
                free(state);
            }
        }
        if (silk && fclose(silk)) result = -1;
        if (pcm) fclose(pcm);
        (*env)->ReleaseStringUTFChars(env, source, in);
    }
    return result;
}

// Read only packet parameters (no synthesis, resampling or MP3 encoding). Bound
// the decoder loop before reading another frame; do not assume one frame/packet.
JNIEXPORT jint JNICALL Java_me_yun_silk_SilkCodec_countFrames(
        JNIEnv *env, jclass type, jbyteArray packet, jint length) {
    if (!packet || length < 4 || length > MAX_ARITHM_BYTES ||
        length > (*env)->GetArrayLength(env, packet)) return 0;
    SKP_uint8 data[MAX_ARITHM_BYTES];
    (*env)->GetByteArrayRegion(env, packet, 0, length, (jbyte *)data);
    if ((*env)->ExceptionCheck(env)) return 0;
    SKP_Silk_decoder_state state = {0};
    SKP_Silk_decoder_control control = {0};
    SKP_int pulses[MAX_FRAME_LENGTH];
    SKP_Silk_range_dec_init(&state.sRC, data, length);
    for (; state.nFramesDecoded < SILK_MAX_FRAMES_PER_PACKET; ++state.nFramesDecoded) {
        SKP_Silk_decode_parameters(&state, &control, pulses, 0);
        if (state.sRC.error) return 0;
        if (state.FrameTermination != SKP_SILK_MORE_FRAMES) return state.nFramesDecoded + 1;
        if (state.nBytesLeft <= 0) return 0;
    }
    return 0;
}
