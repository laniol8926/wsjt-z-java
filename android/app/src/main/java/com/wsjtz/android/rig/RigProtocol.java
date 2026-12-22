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

    /**
     * RF output power, 0-100%. Default throws: neither hand-rolled dialect
     * (Yaesu FT-817-style binary, Kenwood TS-480-style ASCII) has a
     * power-level command in its real CAT spec -- only {@link
     * HamlibRigProtocol} overrides this, via Hamlib's own {@code
     * RIG_LEVEL_RFPOWER}, and even there a specific backend may not
     * implement it either.
     */
    default void setPowerPercent(int percent) throws IOException {
        throw new IOException("This rig's CAT dialect has no power-level command");
    }

    /** @see #setPowerPercent */
    default int getPowerPercent() throws IOException {
        throw new IOException("This rig's CAT dialect has no power-level command");
    }

    /** Releases any resources beyond the serial port itself (which the caller owns and closes separately). No-op by default since the hand-rolled protocols don't own anything extra. */
    default void close() {
    }
}
