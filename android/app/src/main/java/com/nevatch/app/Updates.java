package com.nevatch.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Updates from the Nevatch server, like Nevatch.exe gets them: once when the VPN connects after the app starts, then
 * once a day while it stays connected. The server answers update.nevatch/android/check with the version it has; when
 * that's newer, the APK is downloaded through the VPN and checked against the server's SHA-256. Android always asks
 * before installing, so the app shows "Install update" (and a notification) and installs when that's tapped.
 * Android only accepts it when it's signed with the same key as the installed app (see android/README.md).
 */
final class Updates {
    private static final String TAG = NevatchVpnService.TAG;
    private static final String PREFS = "nevatch";
    private static final String READY_CODE = "update_code", READY_VERSION = "update_version";
    private static final String RECONNECT_AFTER = "update_reconnect";
    private static final long DAY_MS = 24L * 60 * 60 * 1000, RETRY_MS = 60L * 60 * 1000;
    private static final int NOTIFICATION_ID = 2;
    private static final long MAX_APK = 200L * 1024 * 1024;

    // elapsedRealtime of the next check; 0 = at the first chance after the app starts.
    private static volatile long nextCheck;
    private static final AtomicBoolean busy = new AtomicBoolean();

    private Updates() { }

    /** Called about once a second while connected; starts a check in the background when one is due. */
    static void maybeCheck(Context c, int socksPort, String id) {
        if (SystemClock.elapsedRealtime() < nextCheck || !busy.compareAndSet(false, true)) return;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                check(app, socksPort, id);
                nextCheck = SystemClock.elapsedRealtime() + DAY_MS;
            } catch (NotOffered e) {
                nextCheck = SystemClock.elapsedRealtime() + DAY_MS; // this server has no Android app to offer
            } catch (Exception e) {
                Log.w(TAG, "update check: " + e);
                nextCheck = SystemClock.elapsedRealtime() + RETRY_MS;
            } finally {
                busy.set(false);
            }
        }, "nevatch-update").start();
    }

    private static final class NotOffered extends IOException {
        NotOffered() { super("not offered"); }
    }

    private static void check(Context c, int socksPort, String id) throws Exception {
        String query = "?id=" + Uri.encode(id);
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        get(socksPort, "/android/check" + query, answer, 64 * 1024);
        JSONObject info = new JSONObject(answer.toString("UTF-8"));
        int code = info.getInt("versionCode");
        String version = info.getString("version");
        String sha256 = info.getString("sha256").toLowerCase(Locale.ROOT);
        long size = info.getLong("size");
        if (code <= ownVersionCode(c)) {
            Log.i(TAG, "update check: up to date (server has " + version + ")");
            forget(c);
            return;
        }
        File apk = apkFile(c);
        if (readyCode(c) == code && apk.length() == size && sha256(apk).equals(sha256)) {
            announce(c, version); // downloaded before; still waiting to be installed
            return;
        }
        Log.i(TAG, "update check: downloading Nevatch " + version);
        File temp = new File(c.getCacheDir(), "update.apk.tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            get(socksPort, "/android/download" + query, out, Math.min(size, MAX_APK));
        }
        if (temp.length() != size || !sha256(temp).equals(sha256)) {
            temp.delete();
            throw new IOException("the downloaded update was damaged");
        }
        if (!temp.renameTo(apk)) throw new IOException("couldn't save the update");
        prefs(c).edit().putInt(READY_CODE, code).putString(READY_VERSION, version).apply();
        Log.i(TAG, "update check: Nevatch " + version + " is ready to install");
        announce(c, version);
    }

    /** The version waiting to be installed ("1.5.7"), or null. */
    static String readyVersion(Context c) {
        if (readyCode(c) <= ownVersionCode(c) || !apkFile(c).isFile()) return null;
        return prefs(c).getString(READY_VERSION, null);
    }

    /** Removes a downloaded update that is installed by now (or no longer wanted). */
    static void cleanUp(Context c) {
        if (readyCode(c) != 0 && readyCode(c) <= ownVersionCode(c)) forget(c);
    }

    private static void forget(Context c) {
        apkFile(c).delete();
        prefs(c).edit().remove(READY_CODE).remove(READY_VERSION).apply();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.cancel(NOTIFICATION_ID);
    }

    /** Tells the screen (if it's open) and puts up a notification that opens the app. */
    private static void announce(Context c, String version) {
        NevatchVpnService.changed();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(c, NevatchVpnService.CHANNEL_ID) : new Notification.Builder(c);
        PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(NOTIFICATION_ID, b.setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Nevatch " + version + " is ready")
            .setContentText("Tap to install the update.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build());
    }

    // ---------- installing ----------

    /** From the screen's "Install update" button: asks Android to install the downloaded APK. */
    static void install(Activity a) {
        String version = readyVersion(a);
        if (version == null) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a)
                .setTitle("Allow updates")
                .setMessage("Android needs your permission for Nevatch to install its own updates. "
                    + "Turn on \"Allow from this source\" on the next screen, come back, and tap Install update again.")
                .setPositiveButton("Continue", (d, w) -> a.startActivity(new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))))
                .setNegativeButton("Cancel", null)
                .show();
            return;
        }
        // The VPN stops while Android replaces the app; InstallResult connects again afterwards if it was on.
        prefs(a).edit().putBoolean(RECONNECT_AFTER, NevatchVpnService.state() != NevatchVpnService.State.OFF).apply();
        Context app = a.getApplicationContext();
        new Thread(() -> {
            try {
                PackageInstaller installer = app.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(app.getPackageName());
                File apk = apkFile(app);
                params.setSize(apk.length());
                int session = installer.createSession(params);
                try (PackageInstaller.Session s = installer.openSession(session)) {
                    try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("nevatch.apk", 0, apk.length())) {
                        byte[] buf = new byte[65536];
                        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    PendingIntent result = PendingIntent.getBroadcast(app, session,
                        new Intent(app, InstallResult.class).setAction(InstallResult.ACTION_RESULT), flags);
                    s.commit(result.getIntentSender());
                }
            } catch (Exception e) {
                Log.w(TAG, "install update", e);
                InstallResult.failed(app, e.getMessage());
            }
        }, "nevatch-install").start();
    }

    /** After Android replaced the app: was the VPN on when the update started? (Asked once.) */
    static boolean takeReconnect(Context c) {
        boolean on = prefs(c).getBoolean(RECONNECT_AFTER, false);
        prefs(c).edit().remove(RECONNECT_AFTER).apply();
        return on;
    }

    // ---------- helpers ----------

    private static final Pattern CONTENT_LENGTH = Pattern.compile("Content-Length:\\s*(\\d+)", Pattern.CASE_INSENSITIVE);

    /** GET http://update.nevatch<path> through the VPN into out. Throws NotOffered for a 404. */
    private static void get(int socksPort, String path, OutputStream out, long limit) throws IOException {
        try (Socket s = NevatchVpnService.openTunnel(socksPort)) {
            s.setSoTimeout(30_000);
            String req = "GET " + path + " HTTP/1.1\r\nHost: update.nevatch\r\nConnection: close\r\n\r\n";
            s.getOutputStream().write(req.getBytes(StandardCharsets.US_ASCII));
            InputStream in = s.getInputStream();
            StringBuilder head = new StringBuilder();
            while (head.length() < 4 || !head.substring(head.length() - 4).equals("\r\n\r\n")) {
                int ch = in.read();
                if (ch < 0) throw new IOException("closed");
                head.append((char) ch);
                if (head.length() > 8192) throw new IOException("bad answer");
            }
            String h = head.toString();
            if (h.startsWith("HTTP/1.1 404")) throw new NotOffered();
            if (!h.startsWith("HTTP/1.1 200")) throw new IOException("server answered " + h.split("\r\n", 2)[0]);
            Matcher m = CONTENT_LENGTH.matcher(h);
            if (!m.find()) throw new IOException("no length");
            long length = Long.parseLong(m.group(1));
            if (length > limit) throw new IOException("too big");
            byte[] buf = new byte[65536];
            for (long got = 0; got < length; ) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, length - got));
                if (n < 0) throw new IOException("closed early");
                out.write(buf, 0, n);
                got += n;
            }
        }
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return sb.toString();
    }

    @SuppressWarnings("deprecation")
    static long ownVersionCode(Context c) {
        try {
            android.content.pm.PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
        } catch (Exception e) {
            return Long.MAX_VALUE; // unknown: never offer an update
        }
    }

    private static int readyCode(Context c) { return prefs(c).getInt(READY_CODE, 0); }

    private static File apkFile(Context c) { return new File(c.getCacheDir(), "update.apk"); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
}
