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
 * Updates from the Nevatch server, like Nevatch.exe gets them: the app asks update.nevatch/android/check once when the
 * VPN connects after the app starts, and again when the person taps Check for updates. A newer version is only offered
 * ("Install update 1.5.8"); tapping that downloads it through the VPN, checks it against the server's SHA-256, and
 * hands it to Android, which always asks before installing. Android only accepts it when it's signed with the same
 * key as the installed app (see android/README.md).
 */
final class Updates {
    private static final String TAG = NevatchVpnService.TAG;
    private static final String PREFS = "nevatch";
    private static final String FILE_CODE = "update_code"; // the versionCode of the downloaded update.apk
    private static final String RECONNECT_AFTER = "update_reconnect";
    private static final int NOTIFICATION_ID = 2;
    private static final long MAX_APK = 200L * 1024 * 1024;

    /** What the server offers when it's newer than this app. */
    static final class Offer {
        final String version, sha256;
        final int code;
        final long size;
        Offer(String version, int code, String sha256, long size) {
            this.version = version; this.code = code; this.sha256 = sha256; this.size = size;
        }
    }

    // The running VPN's local SOCKS port and key id (set by the service while connected; 0 / null otherwise).
    private static volatile int socksPort;
    private static volatile String keyId;
    private static volatile boolean checkedThisRun; // asked once since the app started
    private static volatile Offer offer;
    private static volatile String status; // a line for the screen ("Nevatch is up to date."), or null
    private static final AtomicBoolean busy = new AtomicBoolean();

    private Updates() { }

    static Offer offer() { return offer; }
    static String status() { return status; }
    static boolean busy() { return busy.get(); }

    /** The service, once the VPN works: remembers how to reach the server, and asks once after the app started. */
    static void connected(Context c, int port, String id) {
        socksPort = port;
        keyId = id;
        if (!checkedThisRun) check(c, false);
    }

    /** The service, when the VPN stops. */
    static void disconnected() {
        socksPort = 0;
        keyId = null;
    }

    /** From the Check for updates button. */
    static void checkNow(Context c) {
        if (socksPort == 0 || keyId == null) {
            setStatus("Connect first: updates come from your server, through the VPN.");
            return;
        }
        check(c, true);
    }

    /** asked: they tapped the button, so they hear the answer either way; otherwise only an update is announced. */
    private static void check(Context c, boolean asked) {
        int port = socksPort;
        String id = keyId;
        if (port == 0 || id == null || !busy.compareAndSet(false, true)) return;
        Context app = c.getApplicationContext();
        if (asked) setStatus("Asking your server…");
        new Thread(() -> {
            try {
                ByteArrayOutputStream answer = new ByteArrayOutputStream();
                get(port, "/android/check?id=" + Uri.encode(id), answer, 64 * 1024);
                JSONObject info = new JSONObject(answer.toString("UTF-8"));
                Offer found = new Offer(info.getString("version"), info.getInt("versionCode"),
                    info.getString("sha256").toLowerCase(Locale.ROOT), info.getLong("size"));
                checkedThisRun = true;
                if (found.code <= ownVersionCode(app)) {
                    offer = null;
                    forgetFile(app);
                    status = asked ? "Nevatch is up to date (" + ownVersionName(app) + ")." : null;
                } else {
                    offer = found;
                    status = null;
                    Log.i(TAG, "update check: Nevatch " + found.version + " is available");
                    if (!asked) announce(app, found.version);
                }
            } catch (NotOffered e) {
                checkedThisRun = true;
                offer = null;
                status = asked ? "Your server doesn't offer Android updates yet." : null;
            } catch (Exception e) {
                Log.w(TAG, "update check: " + e);
                status = asked ? "Couldn't ask your server. Try again in a moment." : null;
            } finally {
                busy.set(false);
                NevatchVpnService.changed();
            }
        }, "nevatch-update").start();
    }

    private static void setStatus(String s) {
        status = s;
        NevatchVpnService.changed();
    }

    private static final class NotOffered extends IOException {
        NotOffered() { super("not offered"); }
    }

    /** A notification that opens the app, for the check after starting. */
    private static void announce(Context c, String version) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(c, NevatchVpnService.CHANNEL_ID) : new Notification.Builder(c);
        PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(NOTIFICATION_ID, b.setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Nevatch " + version + " is available")
            .setContentText("Open Nevatch and tap Install update.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build());
    }

    // ---------- installing ----------

    /** From the screen's "Install update" button: downloads the offered version, then asks Android to install it. */
    static void install(Activity a) {
        Offer o = offer;
        if (o == null || busy.get()) return;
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
        int port = socksPort;
        String id = keyId;
        File apk = apkFile(a);
        boolean haveIt = readCode(a) == o.code && apk.length() == o.size;
        if (!haveIt && (port == 0 || id == null)) {
            setStatus("Connect first: the update comes from your server, through the VPN.");
            return;
        }
        if (!busy.compareAndSet(false, true)) return;
        Context app = a.getApplicationContext();
        // The VPN stops while Android replaces the app; InstallResult connects again afterwards if it was on.
        prefs(app).edit().putBoolean(RECONNECT_AFTER, NevatchVpnService.state() != NevatchVpnService.State.OFF).apply();
        setStatus(haveIt ? "Installing…" : "Downloading Nevatch " + o.version + "…");
        new Thread(() -> {
            try {
                if (!haveIt || !sha256(apk).equals(o.sha256)) download(app, port, id, o);
                status = null;
                commit(app, apk);
            } catch (Exception e) {
                Log.w(TAG, "install update", e);
                status = null;
                InstallResult.failed(app, e.getMessage());
            } finally {
                busy.set(false);
                NevatchVpnService.changed();
            }
        }, "nevatch-install").start();
    }

    /**
     * Downloads the offered APK, showing how far it got. On a slow or shaky link it doesn't start over: when no data
     * comes for 20 s, or the connection breaks, it asks the server for the rest (servers from 1.5.9 on).
     */
    private static void download(Context c, int port, String id, Offer o) throws Exception {
        if (port == 0 || id == null) throw new IOException("connect first");
        if (o.size > MAX_APK) throw new IOException("too big");
        File temp = new File(c.getCacheDir(), "update.apk.tmp");
        temp.delete();
        int failuresWithoutProgress = 0;
        int[] shownPercent = { -1 };
        while (temp.length() < o.size) {
            long before = temp.length();
            try (OutputStream out = new FileOutputStream(temp, true)) {
                long[] got = { before };
                get(port, "/android/download?id=" + Uri.encode(id), out, o.size, before, n -> {
                    got[0] += n;
                    int percent = (int) (got[0] * 100 / o.size);
                    if (percent != shownPercent[0]) {
                        shownPercent[0] = percent;
                        setStatus("Downloading Nevatch " + o.version + "… " + percent + "%");
                    }
                });
            } catch (CantResume e) {
                temp.delete(); // an older server: start over (it didn't send anything for this try)
                failuresWithoutProgress++;
                if (failuresWithoutProgress >= 3) throw e;
            } catch (IOException e) {
                if (e instanceof NotOffered) throw e;
                failuresWithoutProgress = temp.length() > before ? 0 : failuresWithoutProgress + 1;
                if (failuresWithoutProgress >= 3) throw e;
                Log.i(TAG, "update download: " + e.getMessage() + ", resuming at " + temp.length());
            }
        }
        if (temp.length() != o.size || !sha256(temp).equals(o.sha256)) {
            temp.delete();
            throw new IOException("the downloaded update was damaged");
        }
        if (!temp.renameTo(apkFile(c))) throw new IOException("couldn't save the update");
        prefs(c).edit().putInt(FILE_CODE, o.code).apply();
    }

    private static void commit(Context c, File apk) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        params.setSize(apk.length());
        int session = installer.createSession(params);
        try (PackageInstaller.Session s = installer.openSession(session)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("nevatch.apk", 0, apk.length())) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                s.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent result = PendingIntent.getBroadcast(c, session,
                new Intent(c, InstallResult.class).setAction(InstallResult.ACTION_RESULT), flags);
            s.commit(result.getIntentSender());
        }
    }

    /** Removes a downloaded update that is installed by now. */
    static void cleanUp(Context c) {
        int code = readCode(c);
        if (code != 0 && code <= ownVersionCode(c)) forgetFile(c);
    }

    private static void forgetFile(Context c) {
        apkFile(c).delete();
        prefs(c).edit().remove(FILE_CODE).apply();
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(NOTIFICATION_ID);
    }

    /** After Android replaced the app: was the VPN on when the update started? (Asked once.) */
    static boolean takeReconnect(Context c) {
        boolean on = prefs(c).getBoolean(RECONNECT_AFTER, false);
        prefs(c).edit().remove(RECONNECT_AFTER).apply();
        return on;
    }

    // ---------- helpers ----------

    private static final Pattern CONTENT_LENGTH = Pattern.compile("Content-Length:\\s*(\\d+)", Pattern.CASE_INSENSITIVE);

    interface Progress { void got(int bytes); }

    /** GET http://update.nevatch<path> through the VPN into out. Throws NotOffered for a 404. */
    private static void get(int port, String path, OutputStream out, long limit) throws IOException {
        get(port, path, out, limit, 0, null);
    }

    /**
     * The same from byte `from` on (asking with Range); returns true when the server sent just that part (206).
     * Reads time out after 20 s without data, so a stalled download is resumed soon instead of hanging.
     */
    private static boolean get(int port, String path, OutputStream out, long limit, long from, Progress progress) throws IOException {
        try (Socket s = NevatchVpnService.openTunnel(port)) {
            s.setSoTimeout(20_000);
            String req = "GET " + path + " HTTP/1.1\r\nHost: update.nevatch\r\n"
                + (from > 0 ? "Range: bytes=" + from + "-\r\n" : "") + "Connection: close\r\n\r\n";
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
            boolean partial = from > 0 && h.startsWith("HTTP/1.1 206");
            if (!partial && !h.startsWith("HTTP/1.1 200")) throw new IOException("server answered " + h.split("\r\n", 2)[0]);
            if (from > 0 && !partial) throw new CantResume(); // an older server sends the whole file again
            Matcher m = CONTENT_LENGTH.matcher(h);
            if (!m.find()) throw new IOException("no length");
            long length = Long.parseLong(m.group(1));
            if (from + length > limit) throw new IOException("too big");
            byte[] buf = new byte[65536];
            for (long got = 0; got < length; ) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, length - got));
                if (n < 0) throw new IOException("closed early");
                out.write(buf, 0, n);
                got += n;
                if (progress != null) progress.got(n);
            }
            return partial;
        }
    }

    private static final class CantResume extends IOException {
        CantResume() { super("the server can't resume downloads"); }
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

    static String ownVersionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private static int readCode(Context c) { return prefs(c).getInt(FILE_CODE, 0); }

    private static File apkFile(Context c) { return new File(c.getCacheDir(), "update.apk"); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
}
