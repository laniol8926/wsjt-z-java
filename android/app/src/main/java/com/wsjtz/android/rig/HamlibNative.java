package com.wsjtz.android.rig;

/**
 * Thin JNI wrapper over real Hamlib 4.7.2 (cross-compiled separately; see
 * android/app/src/main/cpp/hamlib_jni.c and android/app/src/main/cpp/hamlib/
 * for the prebuilt static lib + headers this was built against). Model
 * numbers are Hamlib's own {@code RIG_MAKE_MODEL(backend, model)} values,
 * computed by hand from include/hamlib/riglist.h since nothing exposes them
 * to Java directly: {@code RIG_MAKE_MODEL(a,b) = 1000*a + b}, with
 * {@code RIG_YAESU=1} and {@code RIG_KENWOOD=2}.
 */
final class HamlibNative {
    static {
        System.loadLibrary("hamlib_jni");
    }

    /** RIG_MODEL_FT817 -- the generic FT-817 backend. Not what the mcHF/RS-978 actually wants (see RIG_MODEL_MCHFQRP); kept as a fallback for genuine FT-817/FT-818 rigs. */
    static final int RIG_MODEL_FT817 = 1000 * 1 + 20;

    /** RIG_MODEL_MCHFQRP ("mcHF QRP" / mfg "M0NKA") -- the real, dedicated mcHF/RS-978 backend, confirmed from Hamlib's own rigs/yaesu/ft847.c: it speaks FT-847 CAT framing throughout (set_freq/set_mode/set_ptt/get_ptt are all ft847_*), not FT-817 -- this is the model the user's own real desktop WSJT-Z/Hamlib setup actually selects. */
    static final int RIG_MODEL_MCHFQRP = 1000 * 1 + 45;

    /** RIG_MODEL_TS480 -- the generic Kenwood TS-480 backend; Hamlib 4.7.2's release tarball has no dedicated QMX backend (rigs/kenwood/qmx.c exists only in a newer, unreleased git checkout). */
    static final int RIG_MODEL_TS480 = 1000 * 2 + 28;

    private HamlibNative() {
    }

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
}
