package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The Cat page's updates, fetched from the server instead of shipped in the APK.
 *
 * <p>Why this exists: the page is a React bundle inside {@code assets/cat-react},
 * so every copy edit used to mean a new build and a new install. The server
 * publishes the archive as a zip ({@code /catpage/bundle.zip}) and names it in a
 * manifest ({@code /catpage/api/bundle}); the app polls the manifest,
 * downloads only when its digest differs from the one it holds, verifies the
 * bytes, and installs them over the APK assets. A menu can therefore be added,
 * removed or reworded without touching the app.
 *
 * <p>Three rules make this safe rather than fragile:
 *
 * <ul>
 *   <li><b>A downloaded bundle is only used if it has the shell.</b> An archive
 *       with no {@code index.html} is not a page; installing it would leave a
 *       blank tab with no way back, because the download survives restarts.</li>
 *   <li><b>The APK bundle is always recoverable.</b> The zip is stored beside
 *       the APK assets and read at boot; deleting it returns the app to the page
 *       it shipped with. Nothing here can brick the tab.</li>
 *   <li><b>One download per launch, only when the digest differs.</b> The
 *       manifest is a small JSON and the archive is a few hundred KB, so this
 *       is cheap; polling in a loop would not be.</li>
 * </ul>
 */
final class CatPageBundle {

    /** The routes the server publishes the page's archive under (internal/web/catpage). */
    private static final String MANIFEST_PATH = "/catpage/api/bundle";
    private static final String ARCHIVE_PATH = "/catpage/bundle.zip";

    private static final String PREFS = "cat_page_bundle";
    private static final String KEY_DIGEST = "digest";
    private static final String KEY_SOURCE = "source";
    private static final String KEY_AT = "at";

    /** The installed files, once read off disk. Null until then. */
    private static volatile HashMap<String, byte[]> files;
    private static final AtomicBoolean loading = new AtomicBoolean();

    private CatPageBundle() {
    }

    /** Where the public web listener is, dev builds included. */
    private static String base() {
        return ApplicationLoader.isDevServerBuildStatic()
                ? "https://public.dev.cr0.ir" : "https://cr0.ir";
    }

    /**
     * Reads the installed bundle off disk, if there is one. This is what makes a
     * download survive a restart: the zip sits beside the APK assets, so it can
     * be read before the page loads.
     *
     * <p>{@code whenLoaded} runs on the UI thread once the read is over, whether
     * or not anything was found. The caller waits for it before the first
     * {@code loadUrl}: the installed page and the APK page name their scripts
     * by different hashes, so a swap that lands while the renderer is parsing
     * the shell leaves it asking for a script the bundle it just switched to
     * does not have — a blank tab with a spinner, which clears only on the next
     * open. That is the intermittent "sometimes nothing loads".
     */
    static void loadInstalled(Context context, Runnable whenLoaded) {
        if (files != null) {
            if (whenLoaded != null) {
                AndroidUtilities.runOnUIThread(whenLoaded);
            }
            return;
        }
        if (!loading.compareAndSet(false, true)) {
            // Another read is in flight. Wait for it rather than loading a page
            // whose bundle is still being decided.
            Utilities.globalQueue.postRunnable(() -> {
                for (int i = 0; i < 200 && loading.get(); i++) {
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                if (whenLoaded != null) {
                    AndroidUtilities.runOnUIThread(whenLoaded);
                }
            });
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            try {
                final File zip = zipFile(context);
                if (zip != null && zip.exists()) {
                    final byte[] data = readFile(zip);
                    if (data != null) {
                        final HashMap<String, byte[]> unpacked = CatWebFragment.PageAssetsAccess.unpack(data);
                        if (unpacked != null) {
                            // Install through the fragment's own switch so the
                            // per-file cache that still holds the APK shell is
                            // dropped in the same step.
                            CatWebFragment.PageAssetsAccess.install(unpacked);
                            files = unpacked;
                        }
                    }
                }
            } catch (Throwable t) {
                FileLog.e(t);
            } finally {
                loading.set(false);
                if (whenLoaded != null) {
                    AndroidUtilities.runOnUIThread(whenLoaded);
                }
            }
        });
    }

    /** The installed bundle, or null when the app is running what it shipped. */
    static HashMap<String, byte[]> installed() {
        return files;
    }

    /**
     * One update check. It is called on the UI thread's own background queue, so
     * a slow network never blocks the tab.
     *
     * @param onInstalled run when a new bundle was installed, so the tab can
     *                    reload into it; never called when nothing changed.
     */
    static void refresh(Context context, Runnable onInstalled) {
        Utilities.globalQueue.postRunnable(() -> {
            try {
                final JSONObject manifest = fetchJSON(base() + MANIFEST_PATH);
                if (manifest == null) {
                    return;
                }
                final String digest = manifest.optString("digest", "");
                final String url = manifest.optString("url", ARCHIVE_PATH);
                if (digest.isEmpty()) {
                    return;
                }
                if (digest.equals(prefs(context).getString(KEY_DIGEST, ""))) {
                    // Already holding this exact archive: nothing to install,
                    // and downloading it again would be a few hundred KB for
                    // no change.
                    return;
                }
                final byte[] zip = fetchBytes(base() + (url.startsWith("/") ? url : ARCHIVE_PATH));
                if (zip == null || zip.length == 0) {
                    return;
                }
                final String actual = sha256(zip);
                if (actual == null || !digest.equalsIgnoreCase(actual)) {
                    FileLog.e("CatPageBundle: digest mismatch, keeping the installed page");
                    return;
                }
                final HashMap<String, byte[]> unpacked = CatWebFragment.PageAssetsAccess.unpack(zip);
                if (unpacked == null) {
                    FileLog.e("CatPageBundle: archive has no index.html, keeping the installed page");
                    return;
                }
                writeFile(zipFile(context), zip);
                files = unpacked;
                prefs(context).edit()
                        .putString(KEY_DIGEST, digest)
                        .putString(KEY_SOURCE, manifest.optString("source", ""))
                        .putString(KEY_AT, manifest.optString("built_at", ""))
                        .apply();
                if (onInstalled != null) {
                    AndroidUtilities.runOnUIThread(onInstalled);
                }
            } catch (Throwable t) {
                FileLog.e(t);
            }
        });
    }

    /** What the tab reports as its running page: digest, source and upload time. */
    static String status(Context context) {
        final SharedPreferences prefs = prefs(context);
        try {
            final JSONObject json = new JSONObject();
            json.put("digest", prefs.getString(KEY_DIGEST, ""));
            json.put("source", prefs.getString(KEY_SOURCE, ""));
            json.put("at", prefs.getString(KEY_AT, ""));
            json.put("updated", files != null);
            return json.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    /** Drops the installed bundle; the app returns to the page it shipped with. */
    static void clear(Context context) {
        files = null;
        final File zip = zipFile(context);
        if (zip != null) {
            zip.delete();
        }
        prefs(context).edit().clear().apply();
    }

    private static SharedPreferences prefs(Context context) {
        return MessagesController.getGlobalMainSettings();
    }

    /** The archive sits in app-private storage, next to the app's own data. */
    private static File zipFile(Context context) {
        final File dir = new File(context.getFilesDir(), PREFS);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, "cat-page.zip");
    }

    private static JSONObject fetchJSON(String url) {
        try {
            final byte[] body = fetchBytes(url);
            if (body == null) {
                return null;
            }
            return new JSONObject(new String(body, "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] fetchBytes(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "*/*");
            final int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                return null;
            }
            try (InputStream in = conn.getInputStream()) {
                final ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
                final byte[] buffer = new byte[16384];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                }
                return out.toByteArray();
            }
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static byte[] readFile(File file) {
        try (InputStream in = new java.io.FileInputStream(file)) {
            final ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
            final byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void writeFile(File file, byte[] data) {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private static String sha256(byte[] data) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final byte[] sum = md.digest(data);
            final StringBuilder sb = new StringBuilder(sum.length * 2);
            for (byte b : sum) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
