package org.y1helm.launcher.plugins;

import org.y1helm.launcher.MenuItem;
import org.y1helm.launcher.MenuScreen;

import java.util.List;

public interface HelmPlugin {
    String id();
    String menuLabel();
    int menuIconRes();
    MenuScreen buildScreen(String menuId);
    boolean ownsMenu(String menuId);
    void decorate(MenuScreen screen);
    boolean activate(MenuItem item);
    Runnable longPressAction(MenuScreen screen);
}
