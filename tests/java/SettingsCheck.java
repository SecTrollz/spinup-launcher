import io.spinup.launcher.Allowlist;
import io.spinup.launcher.Settings;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Backup import must accept real settings and reject everything else. */
public final class SettingsCheck {
    static Map<String, Object> one(String k, Object v) {
        Map<String, Object> m = new HashMap<>();
        m.put(k, v);
        return m;
    }

    static void ok(String k, Object v) { Settings.validate(one(k, v)); }

    static void no(String k, Object v) {
        try {
            Settings.validate(one(k, v));
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("accepted " + k + "=" + v);
    }

    static void allow(boolean want, String pkg, boolean system, boolean platform, boolean manager) {
        if (Allowlist.allows(pkg, system, platform, manager) != want) throw new AssertionError(pkg);
    }

    public static void main(String[] args) {
        ok("SHOW_TIME", true);
        ok("HOME_APPS_NUM", 15);
        ok("text_size", 18);
        ok("SWIPE_UP_ACTION", "ShowAppList");
        if (!"Disabled".equals(Settings.validate(one("DOUBLE_TAP_ACTION", "LockScreen")).get("DOUBLE_TAP_ACTION"))) {
            throw new AssertionError("retired action not turned off");
        }
        ok("APP_PACKAGE_0", "com.example.app");
        ok("APP_USER_CLICK_DATE", "UserHandle{0}");
        ok("com.example.app", "My alias");
        ok("HIDDEN_APPS", Arrays.asList("com.example.app|UserHandle{0}"));

        no("SHOW_TIME", "yes");
        no("HOME_APPS_NUM", 1000000);
        no("HOME_APPS_NUM", -1);
        no("text_size", 1.5);
        no("SWIPE_UP_ACTION", "Wipe");
        no("app_language", "Klingon");
        no("APP_PACKAGE_15", "com.example.app");
        no("APP_NAME_0", new String(new char[257]));
        no("HIDDEN_APPS", "com.example.app");
        no("HIDDEN_APPS", Arrays.asList("../x"));
        no("unknown", "value");
        // pkg, system app, platform-signed, device manager
        allow(true, "com.android.dialer", true, false, false);
        allow(false, "com.android.dialer", false, false, false); // sideloaded under a listed name
        allow(true, "com.vendor.tool", true, true, false);
        allow(false, "com.vendor.tool", true, false, false);
        allow(false, "com.example.game", false, false, false);
        allow(false, "com.vendor.mdm", true, true, true);
        allow(false, "com.android.chrome", true, false, true);
        allow(true, "com.android.settings", true, false, true);
        System.out.println("SettingsCheck passed");
    }
}
