package io.spinup;

import android.app.Application;
import android.util.Log;

import com.wireguard.android.backend.GoBackend;

/** Brings the saved tunnel up when Android starts it as the Always-on VPN. */
public final class SpinupApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        GoBackend.setAlwaysOnCallback(new GoBackend.AlwaysOnCallback() {
            @Override public void alwaysOnTriggered() {
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            Tunnels.up(SpinupApp.this);
                        } catch (Exception e) {
                            Log.e("Spinup", "always-on tunnel failed", e);
                        }
                    }
                }).start();
            }
        });
    }
}
