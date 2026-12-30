package io.spinup.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.os.UserHandle;
import android.os.UserManager;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** A launchable app in one user profile. */
final class AppInfo {
    final String label, pkg, activity;
    final UserHandle user;
    String alias;

    AppInfo(String label, String pkg, String activity, UserHandle user, String alias) {
        this.label = label;
        this.pkg = pkg;
        this.activity = activity;
        this.user = user;
        this.alias = alias;
    }

    String name() { return alias.isEmpty() ? label : alias; }

    String hiddenKey() { return pkg + "|" + user; }

    /**
     * Allowed apps: the visible ones, only the hidden ones, or all of them.
     * With blocked set, the apps this launcher refuses to open instead.
     */
    static List<AppInfo> list(Context c, Prefs prefs, boolean hiddenOnly, boolean includeHidden, boolean blocked) {
        Policy policy = new Policy(c);
        LauncherApps launcher = (LauncherApps) c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        UserManager users = (UserManager) c.getSystemService(Context.USER_SERVICE);
        Set<String> hidden = prefs.hidden();
        List<AppInfo> out = new ArrayList<>();
        for (UserHandle user : users.getUserProfiles()) {
            for (LauncherActivityInfo a : launcher.getActivityList(null, user)) {
                String pkg = a.getApplicationInfo().packageName;
                if (pkg.equals(c.getPackageName())) continue;
                if (policy.allows(a.getApplicationInfo()) == blocked) continue;
                boolean isHidden = hidden.contains(pkg + "|" + user);
                if (hiddenOnly ? !isHidden : isHidden && !includeHidden) continue;
                out.add(new AppInfo(a.getLabel().toString(), pkg, a.getComponentName().getClassName(),
                        user, prefs.alias(pkg)));
            }
        }
        final Collator collator = Collator.getInstance();
        Collections.sort(out, new Comparator<AppInfo>() {
            @Override public int compare(AppInfo a, AppInfo b) { return collator.compare(a.name(), b.name()); }
        });
        return out;
    }

    /** Whether this launcher may open the app in that profile. */
    static boolean allowed(Context c, String pkg, UserHandle user) {
        LauncherApps launcher = (LauncherApps) c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        List<LauncherActivityInfo> entries = launcher.getActivityList(pkg, user);
        return !entries.isEmpty() && new Policy(c).allows(entries.get(0).getApplicationInfo());
    }

    /** The saved profile, or null if it is gone. Never substitutes another profile. */
    static UserHandle profile(Context c, String saved) {
        UserManager users = (UserManager) c.getSystemService(Context.USER_SERVICE);
        for (UserHandle user : users.getUserProfiles()) {
            if (user.toString().equals(saved)) return user;
        }
        return null;
    }

    /**
     * The component to start: the saved one if the system still lists it as a launcher
     * entry, else the app's last entry. Null if the app is not in that profile.
     */
    static ComponentName component(Context c, String pkg, String activity, UserHandle user) {
        if (user == null || pkg.isEmpty()) return null;
        LauncherApps launcher = (LauncherApps) c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        List<LauncherActivityInfo> entries = launcher.getActivityList(pkg, user);
        if (entries.isEmpty()) return null;
        for (LauncherActivityInfo a : entries) {
            if (a.getComponentName().getClassName().equals(activity)) return a.getComponentName();
        }
        return entries.get(entries.size() - 1).getComponentName();
    }
}
