package com.wsjtz.wspr;

import java.util.HashMap;
import java.util.Map;

/**
 * WSPR's own per-batch callsign hash table (populated from successful
 * Type-1/2 decodes, consulted for Type-3 hashed-callsign messages), kept
 * as instance state scoped to one batch decode -- the same deliberate
 * deviation from the original's module-level globals that phase 2's
 * {@code CallsignHashTable} made, and for the same reason: the original's
 * {@code hashtab}/{@code loctab} are backed by a file
 * ({@code hashtable.txt}) for persistence across invocations of the
 * standalone {@code wsprd} program, which is out of scope here (see
 * README).
 */
final class WsprHashTable {
    private final Map<Integer, String> callsignByHash = new HashMap<>();
    private final Map<Integer, String> gridByHash = new HashMap<>();

    void put(int hash, String callsign, String grid) {
        callsignByHash.put(hash, callsign);
        if (grid != null) {
            gridByHash.put(hash, grid);
        }
    }

    String getCallsign(int hash) {
        return callsignByHash.get(hash);
    }
}
