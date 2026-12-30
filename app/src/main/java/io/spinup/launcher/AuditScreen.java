package io.spinup.launcher;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Read-only: who holds the powers most often abused, with a button to the setting
 * that takes each one away. Uses only what Android tells an app with no permissions.
 */
final class AuditScreen {
    private final MainActivity main;
    private final PackageManager pm;
    private LinearLayout page;

    AuditScreen(MainActivity main) {
        this.main = main;
        this.pm = main.getPackageManager();
    }

    View view() {
        ScrollView scroll = new ScrollView(main);
        scroll.setBackgroundResource(R.drawable.settings_background);
        page = new LinearLayout(main);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(main.dp(16), main.dp(48), main.dp(16), main.dp(32));
        scroll.addView(page);
        text("Security check", R.style.TextSmallBold);

        Set<String> on = new LinkedHashSet<>();
        AccessibilityManager accessibility = (AccessibilityManager) main.getSystemService(Context.ACCESSIBILITY_SERVICE);
        for (AccessibilityServiceInfo s : accessibility.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            on.add(label(s.getResolveInfo().serviceInfo.packageName));
        }
        list("Can read your screen and tap for you", on, "None", "android.settings.ACCESSIBILITY_SETTINGS");

        notifications();

        Set<String> admins = new LinkedHashSet<>();
        DevicePolicyManager devices = (DevicePolicyManager) main.getSystemService(Context.DEVICE_POLICY_SERVICE);
        List<ComponentName> active = devices.getActiveAdmins();
        if (active != null) for (ComponentName c : active) admins.add(label(c.getPackageName()));
        list("Can manage this phone", admins, "None", "android.settings.SECURITY_SETTINGS");

        certificates();

        list("Installed apps that ask to draw over other apps", asking("android.permission.SYSTEM_ALERT_WINDOW"),
                "None found", "android.settings.action.MANAGE_OVERLAY_PERMISSION");
        list("Installed apps that ask to install other apps", asking("android.permission.REQUEST_INSTALL_PACKAGES"),
                "None found", "android.settings.MANAGE_UNKNOWN_APP_SOURCES");

        Set<String> vpn = new LinkedHashSet<>();
        for (ResolveInfo r : pm.queryIntentServices(new Intent("android.net.VpnService"), 0)) {
            vpn.add(label(r.serviceInfo.packageName));
        }
        list("Apps that can run a VPN", vpn, "None found", "android.net.vpn.SETTINGS");

        String proxy = System.getProperty("http.proxyHost");
        line("Network proxy", proxy == null || proxy.isEmpty() ? "None" : proxy,
                "android.settings.WIRELESS_SETTINGS");

        boolean usb = global("adb_enabled"), wireless = global("adb_wifi_enabled");
        line("Debugging", "USB " + (usb ? "ON" : "off") + ", wireless " + (wireless ? "ON" : "off"),
                "android.settings.APPLICATION_DEVELOPMENT_SETTINGS");

        KeyguardManager keyguard = (KeyguardManager) main.getSystemService(Context.KEYGUARD_SERVICE);
        line("Screen lock", keyguard.isDeviceSecure() ? "Set" : "NOT SET", "android.settings.SECURITY_SETTINGS");
        line("Security update", Build.VERSION.SECURITY_PATCH, "android.settings.DEVICE_INFO_SETTINGS");

        text("A listed item is not proof of harm. Turn off what you do not recognise or need. "
                + "Apps with no icon may be missing from these lists.", R.style.TextSmall);
        return scroll;
    }

    private void notifications() {
        String title = "Can read your notifications", action = "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS";
        try {
            String value = Settings.Secure.getString(main.getContentResolver(), "enabled_notification_listeners");
            Set<String> apps = new LinkedHashSet<>();
            if (value != null) {
                for (String entry : value.split(":")) {
                    ComponentName c = ComponentName.unflattenFromString(entry);
                    if (c != null) apps.add(label(c.getPackageName()));
                }
            }
            list(title, apps, "None", action);
        } catch (SecurityException e) {
            line(title, "Android will not say. Open the setting to check.", action);
        }
    }

    /** Certificates someone added. Each can let its owner read traffic from apps that trust it. */
    private void certificates() {
        String title = "Added certificates (can expose your traffic)", action = "android.settings.SECURITY_SETTINGS";
        try {
            KeyStore store = KeyStore.getInstance("AndroidCAStore");
            store.load(null);
            Set<String> added = new LinkedHashSet<>();
            for (String alias : Collections.list(store.aliases())) {
                if (!alias.startsWith("user:")) continue;
                added.add(((X509Certificate) store.getCertificate(alias)).getSubjectX500Principal().getName());
            }
            list(title, added, "None", action);
        } catch (Exception e) {
            line(title, "Could not be read", action);
        }
    }

    /** Apps the owner installed whose manifest asks for the permission. */
    private Set<String> asking(String permission) {
        Set<String> out = new LinkedHashSet<>();
        for (PackageInfo p : pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
            if (p.requestedPermissions == null || p.packageName.equals(main.getPackageName())) continue;
            if ((p.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            if (Arrays.asList(p.requestedPermissions).contains(permission)) out.add(label(p.packageName));
        }
        return out;
    }

    private boolean global(String key) {
        return Settings.Global.getInt(main.getContentResolver(), key, 0) == 1;
    }

    /** The app's name with its package, since a name alone can be borrowed. */
    private String label(String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)) + " (" + pkg + ")";
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private void list(String title, Set<String> items, String none, String action) {
        List<String> sorted = new ArrayList<>(items);
        Collections.sort(sorted);
        line(title, sorted.isEmpty() ? none : android.text.TextUtils.join("\n", sorted), action);
    }

    private void line(String title, String value, final String action) {
        LinearLayout box = new LinearLayout(main);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.rounded_rect_shade_color);
        box.setPadding(main.dp(8), main.dp(8), main.dp(8), main.dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = main.dp(12);
        page.addView(box, lp);
        box.addView(view(title, R.style.TextSmallBold));
        box.addView(view(value, R.style.TextSmall));
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!main.open(new Intent(action))) main.toast("This phone has no such setting page");
            }
        });
    }

    private void text(String s, int style) { page.addView(view(s, style)); }

    private TextView view(String s, int style) {
        TextView t = new TextView(main, null, 0, style);
        t.setText(s);
        t.setTextSize(Math.max(io.spinup.launcher.Settings.TEXT_MIN, main.prefs.textSize() - 5));
        t.setPadding(main.dp(8), main.dp(4), main.dp(8), main.dp(4));
        return t;
    }
}
