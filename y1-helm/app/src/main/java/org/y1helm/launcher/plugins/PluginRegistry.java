package org.y1helm.launcher.plugins;

import org.y1helm.launcher.MenuItem;
import org.y1helm.launcher.MenuScreen;

import java.util.ArrayList;
import java.util.List;

/** Holds every plugin the launcher knows */
public final class PluginRegistry {

    private final List<HelmPlugin> plugins = new ArrayList<HelmPlugin>();

    public void register(HelmPlugin plugin) {
        plugins.add(plugin);
    }

    public List<HelmPlugin> all() {
        return plugins;
    }

    public HelmPlugin find(String menuId) {
        if (menuId == null) {
            return null;
        }
        for (HelmPlugin plugin : plugins) {
            if (plugin.ownsMenu(menuId)) {
                return plugin;
            }
        }
        return null;
    }

    public MenuScreen buildScreen(String menuId) {
        HelmPlugin plugin = find(menuId);
        return plugin == null ? null : plugin.buildScreen(menuId);
    }

    public void decorate(MenuScreen screen) {
        HelmPlugin plugin = find(screen.menuId);
        if (plugin != null) {
            plugin.decorate(screen);
        }
    }

    public boolean activate(MenuItem item, String menuId) {
        HelmPlugin plugin = find(menuId);
        return plugin != null && plugin.activate(item);
    }

    public Runnable longPressAction(MenuScreen screen) {
        HelmPlugin plugin = find(screen.menuId);
        return plugin == null ? null : plugin.longPressAction(screen);
    }
}
