package org.y1helm.launcher;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.StringReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/** Uploads new rockbox playback log entries to Last.fm (compatible), ListenBrainz (compatible), or a Maloja instance */
public class ScrobbleUploader {

    private static final String TAG = "ScrobbleUploader";
    private static final String PLAYBACK_LOG = "/sdcard/.rockbox/playback.log";
    private static final String CACERT_PATH = "/data/data/cacert.pem";
    private static final int TIMEOUT_MS = 15000;
    private static final int SCROBBLE_RETRIES = 3;

    /** scrobble entry */
    private static class Entry {
        String path;
        long timestamp;
        long playedMs;
        long lengthMs;
        String artist;
        String album;
        String track;
    }

    /** Result of one upload run */
    public static class Result {
        public int total;
        public int uploaded;
        public int skipped;
    }

    /** Receives progress callbacks during an upload run */
    public interface ProgressListener {
        void onTotal(int total);
        void onProgress(int uploaded, int total);
    }

    private final Context context;
    private final WifiControl wifi;
    private final WifiConfig config;
    private final ConfigStore store;
    private ProgressListener progressListener;

    public ScrobbleUploader(Context context, WifiControl wifi, WifiConfig config,
            ConfigStore store) {
        this.context = context;
        this.wifi = wifi;
        this.config = config;
        this.store = store;
    }

    public void setProgressListener(ProgressListener listener) {
        this.progressListener = listener;
    }

    /** Run one upload pass. Reads the playback log, uploads every entry newer than the stored marker, and advances the marker to the newest successful timestamp. Wifi
     * is connected when it is off and closed again afterwards. When wifi was already on, it stays on. Returns how many entries were pending and how many were uploaded */
    public Result uploadNew() {
        Result result = new Result();
        long marker = store.getScrobbleLastUploaded();
        // filter scrobbles first (play time/excluded folders),
        // then calculate number of scrobbles
        List<Entry> pending = new ArrayList<Entry>();
        int minPlaySeconds = store.getScrobbleMinPlaySeconds();
        for (Entry entry : readPending(marker)) {
            if (isExcluded(entry.path)) {
                Log.d(TAG, "skip excluded " + entry.path);
                result.skipped++;
            } else if (!countsAsScrobble(entry, minPlaySeconds)) {
                Log.d(TAG, "skip short play " + entry.playedMs + "ms/" + entry.lengthMs + "ms " + entry.path);
                result.skipped++;
            } else {
                pending.add(entry);
            }
        }
        result.total = pending.size();
        Log.d(TAG, "playback log holds " + result.total + " new entries");
        if (progressListener != null) {
            progressListener.onTotal(result.total);
        }
        if (pending.isEmpty()) {
            return result;
        }
        if (config == null || !config.isLoaded()) {
            Log.e(TAG, "wifi.cfg missing, cannot upload");
            return result;
        }
        boolean wifiWasOn = wifi.isEnabled();
        if (!wifiWasOn) {
            int connectResult = wifi.connect(config);
            Log.d(TAG, "wifi connect result: " + connectResult);
            if (connectResult != WifiControl.RESULT_OK) {
                return result;
            }
        }
        try {
            String protocol = config.scrobbleProtocol == null
                    ? "lastfm" : config.scrobbleProtocol;
            String apiUrl = config.scrobbleUrl;
            if (apiUrl == null || apiUrl.isEmpty()) {
                if ("listenbrainz".equals(protocol)) {
                    apiUrl = "https://api.listenbrainz.org/1";
                } else {
                    apiUrl = "https://ws.audioscrobbler.com/2.0/";
                }
            }
            boolean listenbrainz = "listenbrainz".equals(protocol);
            Log.d(TAG, "protocol=" + protocol + " url=" + apiUrl);
            String sessionKey = null;
            if (!listenbrainz) {
                sessionKey = lastFmAuth(apiUrl, config);
                Log.d(TAG, "lastfm auth: " + (sessionKey == null ? "failed" : "ok"));
                if (sessionKey == null) {
                    return result;
                }
            }
            long newestHandled = marker;
            for (Entry entry : pending) {
                readMetadata(entry);
                // One attempt plus up to three retries while the wifi is still up, so a single hiccup does not fail the entry
                boolean ok = false;
                for (int attempt = 1; attempt <= 1 + SCROBBLE_RETRIES && !ok; attempt++) {
                    ok = listenbrainz
                            ? listenbrainzSubmit(apiUrl, config, entry)
                            : lastFmScrobble(apiUrl, config, sessionKey, entry);
                    if (!ok && attempt <= SCROBBLE_RETRIES) {
                        Log.d(TAG, "scrobble " + entry.artist + " - " + entry.track
                                + ": attempt " + attempt + " failed, retrying");
                    }
                }
                Log.d(TAG, "scrobble " + entry.artist + " - " + entry.track
                        + ": " + (ok ? "ok" : "failed"));
                if (ok) {
                    result.uploaded++;
                    if (entry.timestamp > newestHandled) {
                        newestHandled = entry.timestamp;
                    }
                }
                if (progressListener != null) {
                    progressListener.onProgress(result.uploaded, result.total);
                }
            }
            if (newestHandled > marker) {
                store.setScrobbleLastUploaded(newestHandled);
                Log.d(TAG, "marker advanced to " + newestHandled);
            }
            Log.d(TAG, "done: uploaded " + result.uploaded + " of " + result.total);
        } finally {
            if (!wifiWasOn) {
                wifi.disconnect();
            }
        }
        return result;
    }

    /** Read the playback log and return the entries newer than the marker */
    private List<Entry> readPending(long marker) {
        List<Entry> entries = new ArrayList<Entry>();
        String content = null;
        File file = new File(PLAYBACK_LOG);
        if (file.exists()) {
            content = readDirect(file);
        }
        if (content == null) {
            content = RootShell.exec("cat \"" + PLAYBACK_LOG + "\"");
        }
        if (content == null) {
            Log.d(TAG, "playback log not readable");
            return entries;
        }
        BufferedReader reader = new BufferedReader(new StringReader(content));
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                Entry entry = parseLine(line);
                if (entry != null && entry.timestamp > marker) {
                    entries.add(entry);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Cannot parse playback log: " + e.getMessage());
        }
        return entries;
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

    /** Parse one playback log line: timestamp:elapsed_ms:length_ms:path */
    private static Entry parseLine(String line) {
        String[] fields = line.split(":", 4);
        if (fields.length < 4) {
            return null;
        }
        try {
            Entry entry = new Entry();
            entry.timestamp = Long.parseLong(fields[0].trim());
            entry.playedMs = Long.parseLong(fields[1].trim());
            entry.lengthMs = Long.parseLong(fields[2].trim());
            entry.path = fields[3].trim();
            return entry;
        } catch (Exception e) {
            return null;
        }
    }

    private void readMetadata(Entry entry) {
        entry.artist = "<UNTAGGED>";
        entry.album = "";
        String name = entry.path;
        int slash = name.lastIndexOf('/');
        if (slash >= 0 && slash < name.length() - 1) {
            name = name.substring(slash + 1);
        }
        entry.track = name;

        android.media.MediaMetadataRetriever retriever =
                new android.media.MediaMetadataRetriever();
        File cache = null;
        try {
            File direct = new File(entry.path);
            if (direct.exists() && direct.canRead()) {
                retriever.setDataSource(direct.getAbsolutePath());
            } else {
                byte[] data = RootShell.execBytes("cat \"" + entry.path + "\"");
                if (data == null) {
                    Log.d(TAG, "cannot read " + entry.path);
                    return;
                }
                cache = new File(context.getFilesDir(), "meta_cache.bin");
                FileOutputStream out = new FileOutputStream(cache);
                out.write(data);
                out.close();
                retriever.setDataSource(cache.getAbsolutePath());
            }
            String artist = retriever.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST);
            String album = retriever.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM);
            String title = retriever.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_TITLE);
            if (artist != null && !artist.trim().isEmpty()) {
                entry.artist = artist.trim();
            }
            if (album != null) {
                entry.album = album.trim();
            }
            if (title != null && !title.trim().isEmpty()) {
                entry.track = title.trim();
            }
        } catch (Exception e) {
            Log.d(TAG, "metadata failed for " + entry.path + ": " + e.getMessage());
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
            if (cache != null) {
                cache.delete();
            }
        }
    }

    /** True when the path is one of the excluded folders or inside one */
    private boolean isExcluded(String path) {
        for (String prefix : store.getScrobbleExcludes()) {
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    /** minPlaySeconds:
     *   - 0 = every play counts
     *   - -1 = the full song must have played
     *   - >0 = minimum play time to count */
    private static boolean countsAsScrobble(Entry entry, int minPlaySeconds) {
        if (minPlaySeconds == 0) {
            return true;
        }
        if (minPlaySeconds < 0) {
            return entry.playedMs >= entry.lengthMs;
        }
        long minMs = minPlaySeconds * 1000L;
        if (entry.lengthMs <= minMs) {
            return true;
        }
        return entry.playedMs >= minMs;
    }

    // ---  Last.fm protocol ---

    private String lastFmAuth(String apiUrl, WifiConfig cfg) {
        String method = "auth.getMobileSession";
        String signBase = "api_key" + nvl(cfg.scrobbleApiKey)
                + "method" + method
                + "password" + nvl(cfg.scrobblePassword)
                + "username" + nvl(cfg.scrobbleUser)
                + nvl(cfg.scrobbleSharedSecret);
        String apiSig = md5(signBase);
        String body = "method=" + method
                + "&api_key=" + enc(nvl(cfg.scrobbleApiKey))
                + "&username=" + enc(nvl(cfg.scrobbleUser))
                + "&password=" + enc(nvl(cfg.scrobblePassword))
                + "&api_sig=" + apiSig
                + "&format=json";
        String response = post(apiUrl, body, "application/x-www-form-urlencoded");
        if (response == null) {
            return null;
        }
        return extractJsonString(response, "key");
    }

    private boolean lastFmScrobble(String apiUrl, WifiConfig cfg, String sessionKey,
            Entry entry) {
        String method = "track.scrobble";
        String signBase = "album" + nvl(entry.album)
                + "api_key" + nvl(cfg.scrobbleApiKey)
                + "artist" + entry.artist
                + "method" + method
                + "sk" + sessionKey
                + "timestamp" + entry.timestamp
                + "track" + entry.track
                + nvl(cfg.scrobbleSharedSecret);
        String apiSig = md5(signBase);
        String body = "method=" + method
                + "&api_key=" + enc(nvl(cfg.scrobbleApiKey))
                + "&sk=" + enc(sessionKey)
                + "&artist=" + enc(entry.artist)
                + "&track=" + enc(entry.track)
                + "&album=" + enc(nvl(entry.album))
                + "&timestamp=" + entry.timestamp
                + "&api_sig=" + apiSig
                + "&format=json";
        String response = post(apiUrl, body, "application/x-www-form-urlencoded");
        return response != null && response.contains("\"scrobbles\"");
    }

    // --- ListenBrainz protocol ---

    private boolean listenbrainzSubmit(String apiUrl, WifiConfig cfg, Entry entry) {
        String json = "{"
                + "\"listen_type\":\"single\","
                + "\"payload\":[{"
                + "\"listened_at\":" + entry.timestamp + ","
                + "\"track_metadata\":{"
                + "\"track_name\":\"" + jsonEscape(entry.track) + "\","
                + "\"artist_name\":\"" + jsonEscape(entry.artist) + "\","
                + "\"release_name\":\"" + jsonEscape(nvl(entry.album)) + "\","
                + "\"additional_info\":{\"duration_ms\":"
                + entry.lengthMs + "}"
                + "}}]}";
        String response = post(apiUrl + "/submit-listens", json,
                "application/json", "Token " + nvl(cfg.scrobbleApiKey));
        if (response == null) {
            return false;
        }
        // The API answers {"status": "ok"} with a space after the colon, so the check runs on the compacted response
        String compact = response.replace(" ", "").replace("\n", "");
        return compact.contains("\"status\":\"ok\"");
    }

    // --- HTTP ---

    /** gocurl binary of the rockbox build, the default transport */
    private static final String GOCURL = "/data/data/gocurl";

    /** POST a body and return the response text, or null on failure */
    private String post(String url, String body, String contentType) {
        return post(url, body, contentType, null);
    }

    private String post(String url, String body, String contentType, String authHeader) {
        if (new File(GOCURL).exists()) {
            // No Java retry after a gocurl failure: a scrobble that reached the server must not be sent twice
            return gocurlPost(url, body, contentType, authHeader);
        }
        return javaPost(url, body, contentType, authHeader);
    }

    /** POST through gocurl via root with the cacert.pem chain */
    private String gocurlPost(String url, String body, String contentType,
            String authHeader) {
        try {
            StringBuilder cmd = new StringBuilder(GOCURL)
                    .append(" --cacert ").append(CACERT_PATH)
                    .append(" -s --fail -X POST")
                    .append(" --url \"").append(url).append("\"");
            if (contentType != null) {
                cmd.append(" -H \"Content-Type: ").append(contentType).append("\"");
            }
            if (authHeader != null) {
                cmd.append(" -H \"Authorization: ").append(authHeader).append("\"");
            }
            cmd.append(" -d '").append(shellQuote(body)).append("'");
            Log.d(TAG, "gocurl POST " + url);
            byte[] response = RootShell.execBytes(cmd.toString());
            if (response == null) {
                Log.e(TAG, "gocurl POST failed: " + url);
                return null;
            }
            Log.d(TAG, "gocurl POST " + url + " -> " + response.length + " bytes");
            return new String(response, "UTF-8");
        } catch (Exception e) {
            Log.e(TAG, "gocurl POST error: " + e.getMessage());
            return null;
        }
    }

    private static String shellQuote(String text) {
        return text.replace("'", "'\\''");
    }

    /** POST in Java, in case the gocurl binary is missing */
    private String javaPost(String url, String body, String contentType,
            String authHeader) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            if (connection instanceof HttpsURLConnection) {
                applyCustomCerts((HttpsURLConnection) connection);
            }
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setDoOutput(true);
            if (contentType != null) {
                connection.setRequestProperty("Content-Type", contentType);
            }
            if (authHeader != null) {
                connection.setRequestProperty("Authorization", authHeader);
            }
            byte[] bytes = body.getBytes("UTF-8");
            OutputStream out = connection.getOutputStream();
            out.write(bytes);
            out.flush();
            out.close();
            int status = connection.getResponseCode();
            InputStream in = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String response = readAll(in);
            if (status >= 200 && status < 300) {
                return response;
            }
            Log.e(TAG, "HTTP " + status + ": " + response);
            return null;
        } catch (Exception e) {
            Log.e(TAG, "POST failed: " + e.getMessage());
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** Load the certificate chain from /data/data/cacert.pem
     * and install it as the trust store for this connection */
    private void applyCustomCerts(HttpsURLConnection connection) {
        File certFile = new File(CACERT_PATH);
        if (!certFile.exists()) {
            return;
        }
        FileInputStream certStream = null;
        try {
            certStream = new FileInputStream(certFile);
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            List<X509Certificate> certs = new ArrayList<X509Certificate>();
            try {
                for (java.security.cert.Certificate cert : factory.generateCertificates(certStream)) {
                    if (cert instanceof X509Certificate) {
                        certs.add((X509Certificate) cert);
                    }
                }
            } catch (Exception e) {
                // The stream may hold one cert only
                certStream.close();
                certStream = new FileInputStream(certFile);
                X509Certificate cert = (X509Certificate) factory.generateCertificate(certStream);
                certs.add(cert);
            }
            if (certs.isEmpty()) {
                return;
            }
            final X509Certificate[] chain = certs.toArray(new X509Certificate[0]);
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(
                    TrustManagerFactory.getDefaultAlgorithm());
            java.security.KeyStore keyStore = java.security.KeyStore.getInstance(
                    java.security.KeyStore.getDefaultType());
            keyStore.load(null, null);
            for (int i = 0; i < chain.length; i++) {
                keyStore.setCertificateEntry("ca" + i, chain[i]);
            }
            tmf.init(keyStore);
            TrustManager[] trustManagers = tmf.getTrustManagers();
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustManagers, null);
            connection.setSSLSocketFactory(sslContext.getSocketFactory());
        } catch (Exception e) {
            Log.e(TAG, "Cannot load cacert.pem: " + e.getMessage());
        } finally {
            if (certStream != null) {
                try {
                    certStream.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String readAll(InputStream in) {
        if (in == null) {
            return "";
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read = in.read(buffer);
            while (read > 0) {
                out.write(buffer, 0, read);
                read = in.read(buffer);
            }
            in.close();
            return new String(out.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    // --- Helpers ---

    private static String md5(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] hash = digest.digest(input.getBytes("UTF-8"));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) {
                    hex.append('0');
                }
                hex.append(h);
            }
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static String jsonEscape(String value) {
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private static String extractJsonString(String json, String key) {
        String needle = "\"" + key + "\"";
        int at = json.indexOf(needle);
        if (at < 0) {
            return null;
        }
        int colon = json.indexOf(':', at + needle.length());
        if (colon < 0) {
            return null;
        }
        int start = json.indexOf('"', colon + 1);
        if (start < 0) {
            return null;
        }
        int end = json.indexOf('"', start + 1);
        if (end < 0) {
            return null;
        }
        return json.substring(start + 1, end);
    }
}
