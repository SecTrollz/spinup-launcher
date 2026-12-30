package io.spinup;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.VpnService;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Server details, which apps use the tunnel, connect and disconnect. */
public final class TunnelActivity extends Activity {
    private static final int CONSENT = 1;
    private EditText endpoint, server, dns;
    private TextView status;
    private Button appsButton;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        root.setFitsSystemWindows(true);

        text(root, "Tunnel", 28);
        endpoint = field(root, "Server address (host:port)", Tunnels.prefs(this).getString("endpoint", ""));
        server = field(root, "Server public key", Tunnels.prefs(this).getString("server", ""));
        dns = field(root, "DNS server", Tunnels.prefs(this).getString("dns", "1.1.1.1"));
        text(root, "This phone's public key (put it on the server)", 14);
        TextView own = text(root, "", 14);
        own.setTextIsSelectable(true);
        try {
            own.setText(Tunnels.key(this).getPublicKey().toBase64());
        } catch (Exception e) {
            own.setText(e.getMessage());
        }
        appsButton = button(root, "", new View.OnClickListener() {
            @Override public void onClick(View v) { chooseApps(); }
        });
        button(root, "Connect", new View.OnClickListener() {
            @Override public void onClick(View v) { connect(); }
        });
        button(root, "Disconnect", new View.OnClickListener() {
            @Override public void onClick(View v) { change(false); }
        });
        button(root, "Always-on and block without VPN (Android settings)", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(Settings.ACTION_VPN_SETTINGS)); }
        });
        status = text(root, "", 14);
        showApps();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        try {
            status.setText(Tunnels.isUp(this) ? "Tunnel is up" : "Tunnel is down");
        } catch (Exception e) {
            status.setText(e.getMessage());
        }
    }

    private void connect() {
        Tunnels.prefs(this).edit()
                .putString("endpoint", endpoint.getText().toString().trim())
                .putString("server", server.getText().toString().trim())
                .putString("dns", dns.getText().toString().trim())
                .apply();
        Intent consent = VpnService.prepare(this);
        if (consent != null) startActivityForResult(consent, CONSENT);
        else change(true);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != CONSENT) return;
        if (result == RESULT_OK) change(true);
        else status.setText("VPN permission was not granted");
    }

    private void change(final boolean up) {
        status.setText(up ? "Connecting..." : "Disconnecting...");
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                try {
                    if (up) Tunnels.up(getApplicationContext());
                    else Tunnels.down(getApplicationContext());
                    // "Up" means the interface exists; it does not prove the server answered.
                    message = up ? "Tunnel is up. Open a web page to confirm the server answers."
                            : "Tunnel is down";
                } catch (Exception e) {
                    message = "Failed: " + (e.getMessage() != null ? e.getMessage() : e.toString());
                }
                final String shown = message;
                runOnUiThread(new Runnable() {
                    @Override public void run() { status.setText(shown); }
                });
            }
        }).start();
    }

    private void showApps() {
        int n = Tunnels.apps(this).size();
        appsButton.setText(n == 0 ? "Apps: all" : "Apps: " + n + " chosen");
    }

    private void chooseApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String, String> byName = new TreeMap<>(); // "label (package)" -> package
        for (ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            String pkg = r.activityInfo.packageName;
            if (!pkg.equals(getPackageName())) byName.put(r.loadLabel(pm) + " (" + pkg + ")", pkg);
        }
        final List<String> packages = new ArrayList<>(byName.values());
        final Set<String> chosen = new HashSet<>(Tunnels.apps(this));
        chosen.retainAll(packages); // drop uninstalled apps
        boolean[] checked = new boolean[packages.size()];
        for (int i = 0; i < checked.length; i++) checked[i] = chosen.contains(packages.get(i));
        new AlertDialog.Builder(this)
                .setTitle("Apps in the tunnel (none = all)")
                .setMultiChoiceItems(byName.keySet().toArray(new String[0]), checked,
                        new DialogInterface.OnMultiChoiceClickListener() {
                            @Override public void onClick(DialogInterface d, int i, boolean on) {
                                if (on) chosen.add(packages.get(i));
                                else chosen.remove(packages.get(i));
                            }
                        })
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        Tunnels.prefs(TunnelActivity.this).edit().putStringSet("apps", chosen).apply();
                        showApps();
                        status.setText("Reconnect to apply");
                    }
                })
                .show();
    }

    private TextView text(LinearLayout parent, String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        parent.addView(t);
        return t;
    }

    private EditText field(LinearLayout parent, String label, String value) {
        text(parent, label, 14);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(value);
        parent.addView(e);
        return e;
    }

    private Button button(LinearLayout parent, String s, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(s);
        b.setOnClickListener(click);
        parent.addView(b);
        return b;
    }
}
