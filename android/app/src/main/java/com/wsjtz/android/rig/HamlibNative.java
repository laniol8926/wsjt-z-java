package com.wsjtz.android.rig;

/**
 * Thin JNI wrapper over real Hamlib 4.7.2 (cross-compiled separately; see
 * android/app/src/main/cpp/hamlib_jni.c and android/app/src/main/cpp/hamlib/
 * for the prebuilt static lib + headers this was built against).
 *
 * <p>Model numbers aren't hand-picked here -- {@link #nativeListRigs} asks
 * Hamlib's own {@code rig_list_foreach} for every backend it was actually
 * built with (~300+), so the full catalog shows up in Settings rather than
 * whichever few this project's own authors anticipated (the mcHF/RS-978's
 * dedicated "M0NKA mcHF QRP" entry, the QMX, or anything else).
 */
final class HamlibNative {
    static {
        System.loadLibrary("hamlib_jni");
    }

    private HamlibNative() {
    }

    /** Every registered rig as {@code "<RIG_MODEL_id>|<mfg> <model_name>"} strings -- see {@link RigManager#listHamlibRigs}, which is the public entry point for this. */
    static native String[] nativeListRigs();

    /** Returns an opaque RIG* handle (0 on failure). Blocks on the TCP connect + rig_open()'s handshake -- call off the main thread. */
    static native long nativeOpen(int model, String host, int port);

    static native void nativeClose(long handle);

    /** Returns Hamlib's RIG_OK (0) on success, a negative rig_errcode_e otherwise. */
    static native int nativeSetPtt(long handle, boolean on);

    static native int nativeSetFreqHz(long handle, long hz);

    /** Returns the frequency in Hz, or -1 on failure. */
    static native long nativeGetFreqHz(long handle);

    /** Returns Hamlib's mode name (e.g. "USB", "LSB"), or "" on failure. */
    static native String nativeGetMode(long handle);

    /** {@code modeName} is Hamlib's own mode vocabulary (e.g. "USB", "PKTUSB") -- {@code
     * rig_parse_mode}'s own strings. Returns RIG_OK (0) on success, negative otherwise. */
    static native int nativeSetMode(long handle, String modeName);

    /** RIG_LEVEL_RFPOWER, normalized 0-100 (%) at this boundary -- Hamlib itself works in 0.0-1.0 float. Returns RIG_OK (0) on success, negative otherwise. */
    static native int nativeSetPowerPercent(long handle, int percent);

    /** Returns 0-100 (%), or -1 on failure/unsupported (e.g. a rig backend with no RFPOWER level, or a hand-rolled non-Hamlib protocol never reaches this at all). */
    static native int nativeGetPowerPercent(long handle);
}
