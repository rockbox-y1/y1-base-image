package org.y1helm.launcher;

import java.util.ArrayList;
import java.util.List;

public class MenuScreen {

    public final String title;
    public final int titleIconRes;
    public final List<MenuItem> items;
    public int selected;

    public String menuId;

    /** True when the rows of this screen keep the room for a leading glyph */
    public boolean iconSlotReserved = true;

    /** Rows below this index can never be selected (e.g. the current-folder header row) */
    public int minSelectable = 0;

    public MenuScreen(String title, int titleIconRes) {
        this(title, titleIconRes, new ArrayList<MenuItem>());
    }

    public MenuScreen(String title, int titleIconRes, List<MenuItem> items) {
        this.title = title;
        this.titleIconRes = titleIconRes;
        this.items = items;
        this.selected = 0;
    }

    public MenuItem current() {
        if (items.isEmpty()) {
            return null;
        }
        return items.get(selected);
    }

    /** Keep the selection inside the list and wrap around, skipping rows below minSelectable */
    public void move(int delta) {
        if (items.isEmpty()) {
            return;
        }
        int size = items.size();
        if (size <= minSelectable) {
            selected = 0;
            return;
        }
        selected = ((selected + delta) % size + size) % size;
        if (selected < minSelectable) {
            selected = delta >= 0 ? minSelectable : size - 1;
        }
    }
}
