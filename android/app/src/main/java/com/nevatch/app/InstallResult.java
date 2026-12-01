package com.nevatch.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

/**
 * Android's answers about an update (see Updates.install): first "the person must confirm", which opens Android's
 * install prompt, then the result. After the new version is in place (MY_PACKAGE_REPLACED) it connects the VPN
 * again if it was on when the update started.
 */
public class InstallResult extends BroadcastReceiver {
    static final String ACTION_RESULT = "com.nevatch.app.INSTALL_RESULT";

    @Override
    public void onReceive(Context c, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            Updates.cleanUp(c);
            if (Updates.takeReconnect(c) && android.net.VpnService.prepare(c) == null) {
                Intent connect = new Intent(c, NevatchVpnService.class).setAction(NevatchVpnService.ACTION_CONNECT);
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(connect);
                else c.startService(connect);
            }
            return;
        }
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = Build.VERSION.SDK_INT >= 33
                ? intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                : intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(confirm);
            }
            return;
        }
        if (status == PackageInstaller.STATUS_SUCCESS) return; // the app is replaced; MY_PACKAGE_REPLACED follows
        Updates.takeReconnect(c);
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED) return; // they tapped Cancel
        String why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        failed(c, status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
            ? "This update was signed differently from the Nevatch on this phone. Ask the person who runs your server for the APK, uninstall Nevatch and install that."
            : why);
    }

    static void failed(Context c, String why) {
        Log.w(NevatchVpnService.TAG, "update not installed: " + why);
        new Handler(Looper.getMainLooper()).post(() ->
            Toast.makeText(c, "The update wasn't installed" + (why == null ? "." : ": " + why), Toast.LENGTH_LONG).show());
    }
}
