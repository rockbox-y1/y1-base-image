package org.y1helm.launcher;

import android.content.Context;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;

import java.util.List;

/** Drives the wifi adapter for the short windows when the
 * launcher needs a connection, for example to upload scrobbles */
public class WifiControl {

    /** Result of a connect attempt */
    public static final int RESULT_OK = 0;
    public static final int RESULT_NO_CONFIG = 1;
    public static final int RESULT_FAILED = 3;

    private final WifiManager wifiManager;

    public WifiControl(Context context) {
        wifiManager = (WifiManager) context.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
    }

    public boolean isAvailable() {
        return wifiManager != null;
    }

    public boolean isEnabled() {
        return wifiManager != null && wifiManager.isWifiEnabled();
    }

    public int connect(WifiConfig config) {
        if (wifiManager == null) {
            return 2;
        }
        if (config == null || !config.hasWifiCredentials()) {
            return RESULT_NO_CONFIG;
        }
        try {
            if (!wifiManager.isWifiEnabled()) {
                wifiManager.setWifiEnabled(true);
            }
            int networkId = findOrAddNetwork(config.wifiSsid, config.wifiPassword);
            if (networkId == -1) {
                return RESULT_FAILED;
            }
            wifiManager.enableNetwork(networkId, true);
            wifiManager.saveConfiguration();
            wifiManager.reconnect();
            long deadline = System.currentTimeMillis() + 8000L;
            while (System.currentTimeMillis() < deadline) {
                if (isOnline()) {
                    return RESULT_OK;
                }
                try {
                    Thread.sleep(200L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return RESULT_FAILED;
                }
            }
            return RESULT_FAILED;
        } catch (Exception e) {
            return RESULT_FAILED;
        }
    }

    public void disconnect() {
        if (wifiManager == null) {
            return;
        }
        try {
            wifiManager.disconnect();
            wifiManager.setWifiEnabled(false);
        } catch (Exception ignored) {
        }
    }

    private int findOrAddNetwork(String ssid, String password) {
        List<WifiConfiguration> configured = wifiManager.getConfiguredNetworks();
        if (configured != null) {
            for (WifiConfiguration network : configured) {
                if (network.SSID != null && network.SSID.equals("\"" + ssid + "\"")) {
                    return network.networkId;
                }
            }
        }
        WifiConfiguration network = new WifiConfiguration();
        network.SSID = "\"" + ssid + "\"";
        if (password != null && !password.isEmpty()) {
            network.preSharedKey = "\"" + password + "\"";
            network.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK);
            network.allowedProtocols.set(WifiConfiguration.Protocol.RSN);
            network.allowedProtocols.set(WifiConfiguration.Protocol.WPA);
            network.allowedPairwiseCiphers.set(WifiConfiguration.PairwiseCipher.CCMP);
            network.allowedPairwiseCiphers.set(WifiConfiguration.PairwiseCipher.TKIP);
            network.allowedGroupCiphers.set(WifiConfiguration.GroupCipher.CCMP);
            network.allowedGroupCiphers.set(WifiConfiguration.GroupCipher.TKIP);
        } else {
            network.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
        }
        int networkId = wifiManager.addNetwork(network);
        int attempts = 0;
        while (networkId == -1 && attempts < 100) {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return -1;
            }
            networkId = wifiManager.addNetwork(network);
            attempts++;
        }
        return networkId;
    }

    /** True when a ping to a public address succeeds */
    private static boolean isOnline() {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec("ping -c 1 -W 2 1.1.1.1");
            return process.waitFor() == 0;
        } catch (Exception e) {
            return false;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }
}
