package org.y1helm.launcher;

import android.os.Environment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

/** Reads the wifi and scrobble settings from /sdcard/wifi.cfg */
public class WifiConfig {


    /** Path of the example file written when wifi.cfg is missing */
    public static final String WIFI_CFG_EXAMPLE_PATH = "/sdcard/wifi.cfg.example";

    /** Template written to wifi.cfg.example when wifi.cfg is absent */
    private static final String EXAMPLE_TEMPLATE =
            "###############\n"
            + "# WiFi Config #\n"
            + "###############\n"
            + "## WiFi is only connected when needed and deactivated afterwards\n"
            + "wifi-ssid: YOUR_WIFI_NETWORK_NAME\n"
            + "wifi-password: YOUR_WIFI_PASSWORD\n"
            + "\n"
            + "###################\n"
            + "# Scrobble Config #\n"
            + "###################\n"
            + "## For Maloja uncomment the following line and enter your preferred compatible endpoint.\n"
            + "# scrobble-url:\n"
            + "\n"
            + "## Scrobble Protocol\n"
            + "## - for Last.fm and Maloja use \"lastfm\"\n"
            + "## - for ListenBrainz (and compatible) use \"listenbrainz\"\n"
            + "scrobble-protocol: lastfm\n"
            + "\n"
            + "## Your Last.fm username and password\n"
            + "scrobble-user:\n"
            + "scrobble-password:\n"
            + "\n"
            + "## For Maloja and ListenBrainz you only need to enter your apiKey. Username, password, sharedSecret can be left empty.\n"
            + "scrobble-apiKey:\n"
            + "scrobble-sharedSecret:\n"
            + "\n"
            + "##################\n"
            + "# Podcast Config #\n"
            + "##################\n"
            + "## folder to download podcasts to\n"
            + "folder: /sdcard/Podcasts\n"
            + "## list of podcasts + rss feed urls\n"
            + "- name: Podcast Name 1\n"
            + "  url: https://example.com/feed.xml\n"
            + "- name: Podcast Name 2\n"
            + "  url: https://example.com/feed2.xml\n";

    public String wifiSsid;
    public String wifiPassword;
    public String scrobbleUrl;
    public String scrobbleProtocol;
    public String scrobbleUser;
    public String scrobblePassword;
    public String scrobbleApiKey;
    public String scrobbleSharedSecret;
    public String podcastFolder;
    public final List<String[]> podcasts = new ArrayList<String[]>();

    /** True when /sdcard/wifi.cfg exists and was read */
    private final boolean loaded;

    public WifiConfig() {
        loaded = load();
        if (!loaded) {
            writeExample();
        }
    }

    public boolean isLoaded() {
        return loaded;
    }

    public boolean hasWifiCredentials() {
        return wifiSsid != null && !wifiSsid.isEmpty()
                && !"YOUR_WIFI_NETWORK_NAME".equals(wifiSsid);
    }

    private boolean load() {
        List<String> paths = new ArrayList<String>();
        paths.add("/sdcard/wifi.cfg");
        paths.add("/storage/sdcard0/wifi.cfg");
        paths.add("/mnt/sdcard/wifi.cfg");
        String env = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (!"/sdcard".equals(env)) {
            paths.add(env + "/wifi.cfg");
        }
        for (String path : paths) {
            String content = null;
            File file = new File(path);
            if (file.exists()) {
                content = readDirect(file);
            }
            if (content == null) {
                content = RootShell.exec("cat \"" + path + "\"");
            }
            if (content == null) {
                continue;
            }
            parse(content);
            return true;
        }
        return false;
    }

    /** Whole text of a file, or null when the app cannot read it */
    private static String readDirect(File file) {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new FileReader(file));
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                text.append(line).append('\n');
            }
            return text.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void parse(String content) {
        BufferedReader reader = new BufferedReader(new StringReader(content));
        try {
            String line;
            String[] currentPodcast = null;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                if (line.startsWith("wifi-ssid:")) {
                    wifiSsid = value(line, "wifi-ssid:");
                } else if (line.startsWith("wifi-password:")) {
                    wifiPassword = value(line, "wifi-password:");
                } else if (line.startsWith("scrobble-url:")) {
                    scrobbleUrl = value(line, "scrobble-url:");
                } else if (line.startsWith("scrobble-protocol:")) {
                    scrobbleProtocol = value(line, "scrobble-protocol:");
                } else if (line.startsWith("scrobble-user:")) {
                    scrobbleUser = value(line, "scrobble-user:");
                } else if (line.startsWith("scrobble-password:")) {
                    scrobblePassword = value(line, "scrobble-password:");
                } else if (line.startsWith("scrobble-apiKey:")) {
                    scrobbleApiKey = value(line, "scrobble-apiKey:");
                } else if (line.startsWith("scrobble-sharedSecret:")) {
                    scrobbleSharedSecret = value(line, "scrobble-sharedSecret:");
                } else if (line.startsWith("folder:")) {
                    podcastFolder = value(line, "folder:");
                } else if (line.startsWith("- name:")) {
                    currentPodcast = new String[2];
                    currentPodcast[0] = value(line, "- name:");
                } else if (line.startsWith("url:") && currentPodcast != null) {
                    currentPodcast[1] = value(line, "url:");
                    podcasts.add(currentPodcast);
                    currentPodcast = null;
                }
            }
        } catch (Exception ignored) {
        } finally {
            try {
                reader.close();
            } catch (Exception ignored) {
            }
        }
    }

    /** Text after the key prefix, trimmed. Empty when nothing follows */
    private static String value(String line, String prefix) {
        return line.substring(prefix.length()).trim();
    }

    /** Write the template to wifi.cfg.example so the user can copy it */
    private static void writeExample() {
        FileWriter writer = null;
        try {
            writer = new FileWriter(WIFI_CFG_EXAMPLE_PATH);
            writer.write(EXAMPLE_TEMPLATE);
        } catch (Exception e) {
            RootShell.runWithInput("cat > " + WIFI_CFG_EXAMPLE_PATH, EXAMPLE_TEMPLATE);
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
