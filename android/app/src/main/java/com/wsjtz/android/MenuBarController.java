package com.wsjtz.android;

import android.content.Context;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.PopupMenu;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Generic renderer for the real mainwindow.ui's menu bar (File/Configurations/View/Mode/Decode/
 * Save/Tools/Help): a literal row of tappable labels, each opening a popup directly below it --
 * "a popup in Linux is a popup in Android" per the user's direction, not Android's usual hidden
 * 3-dot overflow. MainActivity owns the actual WSJT-Z-specific item lists (see its build*Menu
 * methods); this class only knows how to turn an {@link Entry} list into a real popup, including
 * a real app submenu (e.g. Decode > Parameters > Decoder sensitivity) becoming a follow-up popup
 * anchored to the same label -- the closest Android equivalent to a desktop flyout.
 */
final class MenuBarController {

    /** One item: a one-shot action, a checkable toggle, a submenu, or a separator. */
    static final class Entry {
        final String title;
        final boolean separator;
        final boolean checkable;
        final boolean radio;
        final boolean checked;
        final boolean enabled;
        final Runnable action;
        final List<Entry> submenu;

        private Entry(String title, boolean separator, boolean checkable, boolean radio, boolean checked, boolean enabled, Runnable action, List<Entry> submenu) {
            this.title = title;
            this.separator = separator;
            this.checkable = checkable;
            this.radio = radio;
            this.checked = checked;
            this.enabled = enabled;
            this.action = action;
            this.submenu = submenu;
        }

        static Entry action(String title, Runnable action) {
            return new Entry(title, false, false, false, false, true, action, null);
        }

        static Entry disabled(String title) {
            return new Entry(title, false, false, false, false, false, null, null);
        }

        static Entry checkable(String title, boolean checked, Runnable onToggle) {
            return new Entry(title, false, true, false, checked, true, onToggle, null);
        }

        static Entry checkable(String title, boolean enabled, boolean checked, Runnable onToggle) {
            return new Entry(title, false, true, false, checked, enabled, onToggle, null);
        }

        /** One member of a mutually-exclusive set (Mode, Configurations, a radioGroup(...)): the
         * real app renders these as a QActionGroup, a left-side bullet marking the active one, not
         * an independent checkbox. Android's own exclusive menu group is the closest native match
         * (a right-side radio dot instead of a checkbox) -- see MenuBarController.show(). */
        static Entry radio(String title, boolean checked, Runnable onSelect) {
            return new Entry(title, false, true, true, checked, true, onSelect, null);
        }

        static Entry submenu(String title, List<Entry> items) {
            return new Entry(title, false, false, false, false, true, null, items);
        }

        static Entry separator() {
            return new Entry("", true, false, false, false, false, null, null);
        }
    }

    static void show(Context context, View anchor, List<Entry> entries) {
        PopupMenu popup = new PopupMenu(context, anchor);
        Menu menu = popup.getMenu();
        Map<MenuItem, Entry> byItem = new HashMap<>();
        int id = 0;
        final int plainGroup = 0;
        final int radioGroup = 1;
        for (Entry entry : entries) {
            if (entry.separator) {
                // PopupMenu has no divider primitive -- a disabled dashed row is the closest stand-in.
                menu.add(plainGroup, id++, Menu.NONE, "\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500").setEnabled(false);
                continue;
            }
            String title = entry.submenu != null ? entry.title + "  \u25B8" : entry.title;
            MenuItem item = menu.add(entry.radio ? radioGroup : plainGroup, id++, Menu.NONE, title);
            item.setEnabled(entry.enabled);
            if (entry.checkable) {
                item.setCheckable(true);
                item.setChecked(entry.checked);
            }
            byItem.put(item, entry);
        }
        // Real app's QActionGroup-exclusive sets (Mode, Configurations, a radioGroup(...)) render
        // as a single-select radio button, not an independent checkbox for each item.
        menu.setGroupCheckable(radioGroup, true, true);
        popup.setOnMenuItemClickListener(item -> {
            Entry entry = byItem.get(item);
            if (entry == null) {
                return false;
            }
            if (entry.submenu != null) {
                show(context, anchor, entry.submenu);
                return true;
            }
            if (entry.action != null) {
                entry.action.run();
            }
            return true;
        });
        popup.show();
    }

    private MenuBarController() {
    }
}
