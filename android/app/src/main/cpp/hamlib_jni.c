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
#include <hamlib/rig.h>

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
