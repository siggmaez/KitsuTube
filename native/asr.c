/* KitsuTube (GPL-3.0). The JNI side of tinyasr (Apache-2.0) for cat.kitsune.tube.Asr. */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

static jbyteArray bytes(JNIEnv *env, const char *text) {
    if (!text) return NULL;
    jsize n = (jsize) strlen(text);
    jbyteArray out = (*env)->NewByteArray(env, n);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, n, (const jbyte *) text);
    return out;
}

JNIEXPORT jlong JNICALL Java_cat_kitsune_tube_Asr_load(JNIEnv *env, jclass c, jstring asr, jstring vad, jint threads) {
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL);
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    char err[256] = "";
    tinyasr_models *m = (a && v) ? tinyasr_load_file(a, v, err, sizeof err) : NULL;
    if (a) (*env)->ReleaseStringUTFChars(env, asr, a);
    if (v) (*env)->ReleaseStringUTFChars(env, vad, v);
    if (m) tinyasr_set_threads(m, (uint32_t) threads);
    return (jlong) (intptr_t) m;
}

JNIEXPORT jlong JNICALL Java_cat_kitsune_tube_Asr_start(JNIEnv *env, jclass c, jlong models, jstring lang) {
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    char err[256] = "";
    tinyasr_session *s = l
            ? tinyasr_session_new((const tinyasr_models *) (intptr_t) models, l, NULL, 0, 0, err, sizeof err) : NULL;
    if (l) (*env)->ReleaseStringUTFChars(env, lang, l);
    return (jlong) (intptr_t) s;
}

JNIEXPORT jbyteArray JNICALL Java_cat_kitsune_tube_Asr_push(JNIEnv *env, jclass c, jlong session, jshortArray pcm, jint n) {
    float samples[4096];
    jshort raw[4096];
    if (n < 0 || n > 4096 || n > (*env)->GetArrayLength(env, pcm)) return NULL;
    (*env)->GetShortArrayRegion(env, pcm, 0, n, raw);
    for (int i = 0; i < n; i++) samples[i] = raw[i] / 32768.0f;
    return bytes(env, tinyasr_session_push((tinyasr_session *) (intptr_t) session, samples, (size_t) n));
}

JNIEXPORT jbyteArray JNICALL Java_cat_kitsune_tube_Asr_finish(JNIEnv *env, jclass c, jlong session) {
    return bytes(env, tinyasr_session_finish((tinyasr_session *) (intptr_t) session));
}

JNIEXPORT void JNICALL Java_cat_kitsune_tube_Asr_free(JNIEnv *env, jclass c, jlong models) {
    tinyasr_free((tinyasr_models *) (intptr_t) models);
}

JNIEXPORT void JNICALL Java_cat_kitsune_tube_Asr_end(JNIEnv *env, jclass c, jlong session) {
    tinyasr_session_free((tinyasr_session *) (intptr_t) session);
}
