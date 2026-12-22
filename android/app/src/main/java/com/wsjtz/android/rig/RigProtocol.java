package com.wsjtz.android.rig;

import java.io.IOException;

/**
 * One CAT command set, reduced to the three operations the Radio tab
 * actually needs: read the dial frequency/mode, set it, and key/unkey PTT.
 * Not an attempt at Hamlib-scale rig coverage -- two concrete protocol
 * families (Yaesu FT-817-style binary, Kenwood TS-480-style ASCII) between
 * them cover every rig this project's user has on hand (mcHF, FT-857D, QMX,
 * (tr)uSDX), and a third family is just another implementation of this
 * interface away.
 */
public interface RigProtocol {
    void setFrequencyHz(long hz) throws IOException;

    FreqAndMode readFrequencyAndMode() throws IOException;

    void setPtt(boolean on) throws IOException;

    /** Releases any resources beyond the serial port itself (which the caller owns and closes separately). No-op by default since the hand-rolled protocols don't own anything extra. */
    default void close() {
    }
}
