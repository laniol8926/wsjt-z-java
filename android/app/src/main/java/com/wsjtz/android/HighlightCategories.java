package com.wsjtz.android;

/**
 * Settings/Colors' per-category highlight definitions -- one entry per row in
 * DecodeHighlightingModel::defaults_'s own declared order, each with its own user-overridable
 * foreground and background color (StationSettings' "highlight_&lt;key&gt;_bg"/"_fg", 0 meaning "no
 * override/none"). {@code defaultBg}/{@code defaultFg} are what a never-customized row falls back
 * to -- the real app's own colors where it sets one, 0 (no color) otherwise, matching this port's
 * pre-existing behavior for the categories that predate per-row color pickers.
 *
 * <p>Shared between MainActivity's renderDecodeList cascade (which decides WHICH category wins a
 * given decode line) and SettingsActivity's Colors page (which lets the user repaint any of them)
 * so the two stay in lockstep instead of maintaining two separately hand-written lists.
 */
final class HighlightCategories {
    static final class Category {
        final String key;
        final String label;
        final int defaultBg;
        final int defaultFg;

        Category(String key, String label, int defaultBg, int defaultFg) {
            this.key = key;
            this.label = label;
            this.defaultBg = defaultBg;
            this.defaultFg = defaultFg;
        }
    }

    static final Category MY_CALL = new Category("my_call", "My Call in message", 0xFFFFCDD2, 0);
    static final Category CONTINENT = new Category("continent", "New Continent", 0xFFFF0063, 0);
    static final Category CONTINENT_BAND = new Category("continent_band", "New Continent on Band", 0xFFFF99C2, 0);
    static final Category CQ_ZONE = new Category("cq_zone", "New CQ Zone", 0xFFFFBF00, 0);
    static final Category CQ_ZONE_BAND = new Category("cq_zone_band", "New CQ Zone on Band", 0xFFFFE499, 0);
    static final Category ITU_ZONE = new Category("itu_zone", "New ITU Zone", 0xFFA6FF00, 0);
    static final Category ITU_ZONE_BAND = new Category("itu_zone_band", "New ITU Zone on Band", 0xFFDDFF99, 0);
    static final Category DXCC = new Category("dxcc", "New DXCC", 0xFFFF00FF, 0);
    static final Category DXCC_BAND = new Category("dxcc_band", "New DXCC on Band", 0xFFFFAAFF, 0);
    static final Category NEW_GRID = new Category("new_grid", "New Grid", 0xFFFFF9C4, 0);
    static final Category NEW_GRID_BAND = new Category("new_grid_band", "New Grid on Band", 0xFFFFCC99, 0);
    static final Category NEW_CALL = new Category("new_call", "New Call", 0xFFC8E6C9, 0);
    static final Category NEW_CALL_BAND = new Category("new_call_band", "New Call on Band", 0xFF99FFFF, 0);
    // Real app default: LoTW User sets only a foreground color, no background -- it's meant to
    // layer with CQ's background below it, not replace it (see MainActivity's renderDecodeList).
    static final Category LOTW = new Category("lotw", "LoTW User", 0, 0xFF990000);
    static final Category CQ = new Category("cq", "CQ in message", 0xFFB3E5FC, 0);
    static final Category TRANSMITTED = new Category("tx", "Transmitted message", 0xFFFFFF00, 0);
    static final Category WORKED_B4 = new Category("worked_b4", "Worked B4", 0xFFE0E0E0, 0);
    static final Category DX = new Category("dx", "Highlight current DX", 0xFFFFE0B2, 0);

    static final Category[] ALL = {
            MY_CALL, CONTINENT, CONTINENT_BAND, CQ_ZONE, CQ_ZONE_BAND, ITU_ZONE, ITU_ZONE_BAND,
            DXCC, DXCC_BAND, NEW_GRID, NEW_GRID_BAND, NEW_CALL, NEW_CALL_BAND, LOTW, CQ,
            TRANSMITTED, WORKED_B4, DX,
    };

    private HighlightCategories() {}
}
