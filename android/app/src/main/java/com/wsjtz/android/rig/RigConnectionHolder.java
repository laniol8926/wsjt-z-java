package com.wsjtz.android.rig;

import android.content.Context;

/**
 * One {@link RigManager} shared by {@code SettingsActivity}'s Radio tab and
 * {@code MainActivity}'s Tx engine, so connecting a rig in Settings and
 * then returning to the main screen keeps the same live serial connection
 * instead of disconnecting it -- previously each Activity made its own
 * {@code RigManager} and disconnected it in {@code onDestroy()}, so a rig
 * connection never outlived the Settings screen it was opened from.
 */
public final class RigConnectionHolder {
    private static volatile RigManager instance;

    private RigConnectionHolder() {}

    public static synchronized RigManager get(Context context) {
        if (instance == null) {
            instance = new RigManager(context.getApplicationContext());
        }
        return instance;
    }
}
