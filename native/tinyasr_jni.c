#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#include <sys/mman.h>
#include <time.h>
#include <android/log.h>
#include "tinyasr.h"
#include "tinylid.h"

#define LOG_TAG "SayTypeJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static double monotonic_clock(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double)ts.tv_sec + (double)ts.tv_nsec * 1e-9;
}

static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (max > 0 && cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big;
}

static uint8_t *mmap_file(const char *path, size_t *out_len) {
    int fd = open(path, O_RDONLY);
    if (fd < 0) return NULL;
    struct stat st;
    if (fstat(fd, &st) != 0 || st.st_size <= 0) {
        close(fd);
        return NULL;
    }
    void *ptr = mmap(NULL, (size_t)st.st_size, PROT_READ, MAP_PRIVATE, fd, 0);
    close(fd);
    if (ptr == MAP_FAILED) return NULL;
    *out_len = (size_t)st.st_size;
    return (uint8_t *)ptr;
}

static jbyteArray cstr_to_jbytes(JNIEnv *env, const char *s) {
    if (!s) return NULL;
    size_t len = strlen(s);
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)len);
    if (arr && len > 0) {
        (*env)->SetByteArrayRegion(env, arr, 0, (jsize)len, (const jbyte *)s);
    }
    return arr;
}

JNIEXPORT jint JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeVersion(JNIEnv *env, jobject thiz) {
    (void)env; (void)thiz;
    return (jint)tinyasr_version();
}

JNIEXPORT jint JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativePinToBigCores(JNIEnv *env, jobject thiz) {
    (void)env; (void)thiz;
    return (jint)pin_to_big_cores();
}

JNIEXPORT jlong JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeLoadFromFiles(
        JNIEnv *env, jobject thiz, jstring jAsrPath, jstring jVadPath, jstring jParaPath, jint threads, jobjectArray errOut) {
    (void)thiz;
    if (!jAsrPath || !jVadPath) return 0;
    const char *asrPath = (*env)->GetStringUTFChars(env, jAsrPath, NULL);
    const char *vadPath = (*env)->GetStringUTFChars(env, jVadPath, NULL);
    const char *paraPath = jParaPath ? (*env)->GetStringUTFChars(env, jParaPath, NULL) : NULL;

    char err[512] = {0};
    tinyasr_models *m = tinyasr_load_file(asrPath, vadPath, err, sizeof err);
    if (m) {
        if (threads > 1) {
            tinyasr_set_threads(m, (uint32_t)threads);
        }
        if (paraPath && paraPath[0] != '\0') {
            char paraErr[256] = {0};
            if (!tinyasr_set_para_file(m, paraPath, paraErr, sizeof paraErr)) {
                LOGE("tinyasr_set_para_file skipped: %s", paraErr);
            }
        }
    }

    (*env)->ReleaseStringUTFChars(env, jAsrPath, asrPath);
    (*env)->ReleaseStringUTFChars(env, jVadPath, vadPath);
    if (paraPath) (*env)->ReleaseStringUTFChars(env, jParaPath, paraPath);

    if (!m && errOut && (*env)->GetArrayLength(env, errOut) > 0) {
        LOGE("tinyasr_load_file failed: %s", err);
        (*env)->SetObjectArrayElement(env, errOut, 0, (*env)->NewStringUTF(env, err));
    }
    return (jlong)(uintptr_t)m;
}

JNIEXPORT void JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeFreeModel(JNIEnv *env, jobject thiz, jlong ptr) {
    (void)env; (void)thiz;
    if (ptr) tinyasr_free((tinyasr_models *)(uintptr_t)ptr);
}

JNIEXPORT jint JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeGetChunkMs(JNIEnv *env, jobject thiz, jlong ptr) {
    (void)env; (void)thiz;
    return (jint)tinyasr_chunk_ms((const tinyasr_models *)(uintptr_t)ptr);
}

JNIEXPORT jobjectArray JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeGetLanguages(JNIEnv *env, jobject thiz, jlong ptr) {
    (void)thiz;
    const tinyasr_models *m = (const tinyasr_models *)(uintptr_t)ptr;
    uint32_t n = tinyasr_lang_count(m);
    jclass strCls = (*env)->FindClass(env, "java/lang/String");
    jobjectArray arr = (*env)->NewObjectArray(env, (jsize)n, strCls, NULL);
    for (uint32_t i = 0; i < n; i++) {
        const char *lang = tinyasr_lang(m, i);
        if (lang) (*env)->SetObjectArrayElement(env, arr, (jsize)i, (*env)->NewStringUTF(env, lang));
    }
    return arr;
}

JNIEXPORT jlong JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeSessionNew(
        JNIEnv *env, jobject thiz, jlong modelPtr, jstring jLang, jint beam, jobjectArray errOut) {
    (void)thiz;
    const tinyasr_models *m = (const tinyasr_models *)(uintptr_t)modelPtr;
    if (!m || !jLang) return 0;
    const char *lang = (*env)->GetStringUTFChars(env, jLang, NULL);
    char err[512] = {0};
    tinyasr_session *s = tinyasr_session_new(
        m, lang, monotonic_clock, (uint32_t)(beam < 0 ? 0 : beam), 0, err, sizeof err
    );
    (*env)->ReleaseStringUTFChars(env, jLang, lang);
    if (!s && errOut && (*env)->GetArrayLength(env, errOut) > 0) {
        LOGE("tinyasr_session_new failed: %s", err);
        (*env)->SetObjectArrayElement(env, errOut, 0, (*env)->NewStringUTF(env, err));
    }
    return (jlong)(uintptr_t)s;
}

JNIEXPORT void JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeSessionSetContext(
        JNIEnv *env, jobject thiz, jlong sessionPtr, jstring jTitle, jstring jDesc, jstring jCaption, jfloat score) {
    (void)thiz;
    tinyasr_session *s = (tinyasr_session *)(uintptr_t)sessionPtr;
    if (!s) return;
    const char *title = jTitle ? (*env)->GetStringUTFChars(env, jTitle, NULL) : NULL;
    const char *desc = jDesc ? (*env)->GetStringUTFChars(env, jDesc, NULL) : NULL;
    const char *cap = jCaption ? (*env)->GetStringUTFChars(env, jCaption, NULL) : NULL;
    tinyasr_session_set_context(s, title, desc, cap, (float)score);
    if (title) (*env)->ReleaseStringUTFChars(env, jTitle, title);
    if (desc) (*env)->ReleaseStringUTFChars(env, jDesc, desc);
    if (cap) (*env)->ReleaseStringUTFChars(env, jCaption, cap);
}

JNIEXPORT jbyteArray JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeSessionPush(
        JNIEnv *env, jobject thiz, jlong sessionPtr, jfloatArray pcm, jint length) {
    (void)thiz;
    tinyasr_session *s = (tinyasr_session *)(uintptr_t)sessionPtr;
    if (!s || !pcm || length <= 0) return NULL;
    jfloat *buf = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!buf) return NULL;
    const char *json = tinyasr_session_push(s, (const float *)buf, (size_t)length);
    (*env)->ReleaseFloatArrayElements(env, pcm, buf, JNI_ABORT);
    return cstr_to_jbytes(env, json);
}

JNIEXPORT jbyteArray JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeSessionFinish(JNIEnv *env, jobject thiz, jlong sessionPtr) {
    (void)thiz;
    tinyasr_session *s = (tinyasr_session *)(uintptr_t)sessionPtr;
    if (!s) return NULL;
    const char *json = tinyasr_session_finish(s);
    return cstr_to_jbytes(env, json);
}

JNIEXPORT jstring JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeSessionLang(JNIEnv *env, jobject thiz, jlong sessionPtr) {
    (void)thiz;
    const tinyasr_session *s = (const tinyasr_session *)(uintptr_t)sessionPtr;
    if (!s) return NULL;
    const char *lang = tinyasr_session_lang(s);
    return lang ? (*env)->NewStringUTF(env, lang) : NULL;
}

JNIEXPORT void JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeSessionFree(JNIEnv *env, jobject thiz, jlong sessionPtr) {
    (void)env; (void)thiz;
    if (sessionPtr) tinyasr_session_free((tinyasr_session *)(uintptr_t)sessionPtr);
}

/* --- tinylid (Spoken Language Identification for Auto Mode) --- */

JNIEXPORT jlong JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeLidLoad(
        JNIEnv *env, jobject thiz, jstring jLidPath, jstring jVadPath, jint threads) {
    (void)thiz;
    if (!jLidPath) return 0;
    const char *lidPath = (*env)->GetStringUTFChars(env, jLidPath, NULL);
    size_t lidLen = 0;
    uint8_t *lidBuf = mmap_file(lidPath, &lidLen);
    (*env)->ReleaseStringUTFChars(env, jLidPath, lidPath);
    if (!lidBuf) return 0;

    TinylidModel *m = tinylid_load(lidBuf, lidLen);
    munmap(lidBuf, lidLen);
    if (!m) return 0;

    if (threads > 1) {
        tinylid_set_threads(m, (uint32_t)threads);
    }

    if (jVadPath) {
        const char *vadPath = (*env)->GetStringUTFChars(env, jVadPath, NULL);
        size_t vadLen = 0;
        uint8_t *vadBuf = mmap_file(vadPath, &vadLen);
        (*env)->ReleaseStringUTFChars(env, jVadPath, vadPath);
        if (vadBuf) {
            tinylid_set_vad(m, vadBuf, vadLen);
            munmap(vadBuf, vadLen);
        }
    }
    return (jlong)(uintptr_t)m;
}

JNIEXPORT jstring JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeLidDetect(
        JNIEnv *env, jobject thiz, jlong lidPtr, jfloatArray pcm, jint length, jstring jCandidates) {
    (void)thiz;
    const TinylidModel *m = (const TinylidModel *)(uintptr_t)lidPtr;
    if (!m || !pcm || length <= 0) return NULL;
    jfloat *buf = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!buf) return NULL;
    const char *cands = jCandidates ? (*env)->GetStringUTFChars(env, jCandidates, NULL) : NULL;

    char langOut[32] = {0};
    float prob = 0.0f;
    int32_t rc = tinylid_detect(m, (const float *)buf, (size_t)length, cands, langOut, sizeof langOut, &prob);

    if (cands) (*env)->ReleaseStringUTFChars(env, jCandidates, cands);
    (*env)->ReleaseFloatArrayElements(env, pcm, buf, JNI_ABORT);

    if (rc == 1 && langOut[0] != '\0') {
        return (*env)->NewStringUTF(env, langOut);
    }
    return NULL;
}

JNIEXPORT void JNICALL
Java_com_saytype_ime_asr_TinyAsrNative_nativeLidFree(JNIEnv *env, jobject thiz, jlong lidPtr) {
    (void)env; (void)thiz;
    if (lidPtr) tinylid_free((TinylidModel *)(uintptr_t)lidPtr);
}