package io.spinup;

import android.content.Context;
import android.content.SharedPreferences;

import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;
import com.wireguard.crypto.KeyPair;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.Set;

/** The one tunnel, using the official WireGuard library. Call up and down off the main thread. */
final class Tunnels {
    private static GoBackend backend;

    private static final Tunnel TUNNEL = new Tunnel() {
        @Override public String getName() { return "spinup"; }
        @Override public void onStateChange(State newState) {}
    };

    static synchronized GoBackend backend(Context c) {
        if (backend == null) backend = new GoBackend(c.getApplicationContext());
        return backend;
    }

    /** App-private; backups are disabled in the manifest. */
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("tunnel", Context.MODE_PRIVATE);
    }

    /** The phone's key is generated here on first use and is never shown or sent. */
    static synchronized KeyPair key(Context c) throws Exception {
        String saved = prefs(c).getString("private", null);
        if (saved != null) return new KeyPair(com.wireguard.crypto.Key.fromBase64(saved));
        KeyPair k = new KeyPair();
        if (!prefs(c).edit().putString("private", k.getPrivateKey().toBase64()).commit()) {
            throw new IllegalStateException("could not save the phone key");
        }
        return k;
    }

    static Set<String> apps(Context c) {
        return prefs(c).getStringSet("apps", Collections.<String>emptySet());
    }

    static void up(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        String text = TunnelConfig.build(key(c).getPrivateKey().toBase64(), p.getString("server", ""),
                p.getString("endpoint", ""), p.getString("dns", "1.1.1.1"), apps(c));
        Config config = Config.parse(new ByteArrayInputStream(text.getBytes("UTF-8")));
        backend(c).setState(TUNNEL, Tunnel.State.UP, config);
    }

    static void down(Context c) throws Exception {
        backend(c).setState(TUNNEL, Tunnel.State.DOWN, null);
    }

    static boolean isUp(Context c) throws Exception {
        return backend(c).getState(TUNNEL) == Tunnel.State.UP;
    }
}
