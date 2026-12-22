/*
 * JNI shim over real Hamlib (cross-compiled separately, see
 * android/app/src/main/cpp/hamlib/ for the prebuilt static lib + headers).
 *
 * Hamlib wants a real serial port; Android has no raw device node for a
 * USB-serial chip without root. HamlibNative.nativeOpen instead points
 * Hamlib's own rig_pathname at a "host:port" string -- rig_open()'s frontend
 * auto-detects that shape and switches to its RIG_PORT_NETWORK transport
 * (a plain TCP client connect) regardless of the backend's native port
 * type, transparently to every CAT backend (confirmed by reading
 * src/rig.c/src/iofunc.c: write_block/read_block dispatch on port type at
 * the lowest I/O layer only). The Java side (HamlibLoopbackBridge) listens
 * on that loopback port and relays bytes to/from the real UsbSerialPort, so
 * this native code never touches USB itself.
 */
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <hamlib/rig.h>

// rig_list_foreach() only sees backends that have actually registered their
// rig_caps -- on this static build (no dlopen plugins) that means calling
// rig_load_all_backends() once first. Guarded so repeat Settings visits
// don't keep clearing/rebuilding Hamlib's internal model hash table.
static int g_backends_loaded = 0;

#define MAX_RIG_MODELS 600

struct model_entry
{
    int id;
    char label[96];
};

static struct model_entry g_models[MAX_RIG_MODELS];
static int g_model_count;

static int collect_model_cb(const struct rig_caps *caps, rig_ptr_t data)
{
    (void) data;
    if (g_model_count >= MAX_RIG_MODELS)
    {
        return 0; // stop
    }
    struct model_entry *e = &g_models[g_model_count++];
    e->id = (int) caps->rig_model;
    snprintf(e->label, sizeof(e->label), "%s %s", caps->mfg_name, caps->model_name);
    return 1; // continue
}

JNIEXPORT jobjectArray JNICALL
Java_com_wsjtz_android_rig_HamlibNative_nativeListRigs(JNIEnv *env, jclass clazz)
{
    if (!g_backends_loaded)
    {
        rig_load_all_backends();
        g_backends_loaded = 1;
    }

    g_model_count = 0;
    rig_list_foreach(collect_model_cb, NULL);

    jclass stringClass = (*env)->FindClass(env, "java/lang/String");
    jobjectArray result = (*env)->NewObjectArray(env, g_model_count, stringClass, NULL);
    for (int i = 0; i < g_model_count; i++)
    {
        char buf[112];
        snprintf(buf, sizeof(buf), "%d|%s", g_models[i].id, g_models[i].label);
        jstring s = (*env)->NewStringUTF(env, buf);
        (*env)->SetObjectArrayElement(env, result, i, s);
        (*env)->DeleteLocalRef(env, s);
    }
    return result;
}

JNIEXPORT jlong JNICALL
Java_com_wsjtz_android_rig_HamlibNative_nativeOpen(JNIEnv *env, jclass clazz,
        jint model, jstring jhost, jint port)
{
    const char *host = (*env)->GetStringUTFChars(env, jhost, NULL);
    char pathname[64];
    snprintf(pathname, sizeof(pathname), "%s:%d", host, (int) port);
    (*env)->ReleaseStringUTFChars(env, jhost, host);

    RIG *rig = rig_init((rig_model_t) model);
    if (!rig)
    {
        return 0;
    }

    hamlib_token_t tok = rig_token_lookup(rig, "rig_pathname");
    if (rig_set_conf(rig, tok, pathname) != RIG_OK)
    {
        rig_cleanup(rig);
        return 0;
    }

    if (rig_open(rig) != RIG_OK)
    {
        rig_cleanup(rig);
        return 0;
    }

    return (jlong) (intptr_t) rig;
}

JNIEXPORT void JNICALL
Java_com_wsjtz_android_rig_HamlibNative_nativeClose(JNIEnv *env, jclass clazz, jlong handle)
{
    RIG *rig = (RIG *) (intptr_t) handle;
    if (rig)
    {
        rig_close(rig);
        rig_cleanup(rig);
    }
}

JNIEXPORT jint JNICALL
Java_com_wsjtz_android_rig_HamlibNative_nativeSetPtt(JNIEnv *env, jclass clazz, jlong handle, jboolean on)
{
    RIG *rig = (RIG *) (intptr_t) handle;
    if (!rig)
    {
        return -1;
    }
    return rig_set_ptt(rig, RIG_VFO_CURR, on ? RIG_PTT_ON : RIG_PTT_OFF);
}

JNIEXPORT jint JNICALL
Java_com_wsjtz_android_rig_HamlibNative_nativeSetFreqHz(JNIEnv *env, jclass clazz, jlong handle, jlong hz)
{
    RIG *rig = (RIG *) (intptr_t) handle;
    if (!rig)
    {
        return -1;
    }
    return rig_set_freq(rig, RIG_VFO_CURR, (freq_t) hz);
}

JNIEXPORT jlong JNICALL
Java_com_wsjtz_android_rig_HamlibNative_nativeGetFreqHz(JNIEnv *env, jclass clazz, jlong handle)
{
    RIG *rig = (RIG *) (intptr_t) handle;
    if (!rig)
    {
        return -1;
    }
    freq_t freq = 0;
    if (rig_get_freq(rig, RIG_VFO_CURR, &freq) != RIG_OK)
    {
        return -1;
    }
    return (jlong) freq;
}

JNIEXPORT jstring JNICALL
Java_com_wsjtz_android_rig_HamlibNative_nativeGetMode(JNIEnv *env, jclass clazz, jlong handle)
{
    RIG *rig = (RIG *) (intptr_t) handle;
    if (!rig)
    {
        return (*env)->NewStringUTF(env, "");
    }
    rmode_t mode = RIG_MODE_NONE;
    pbwidth_t width = 0;
    if (rig_get_mode(rig, RIG_VFO_CURR, &mode, &width) != RIG_OK)
    {
        return (*env)->NewStringUTF(env, "");
    }
    return (*env)->NewStringUTF(env, rig_strrmode(mode));
}
