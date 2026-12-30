package io.spinup.launcher;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Gathers from the phone what Allowlist needs to decide. */
final class Policy {
    private final PackageManager packages;
    private final DevicePolicyManager devices;
    private final Set<String> managers = new HashSet<>();

    Policy(Context c) {
        packages = c.getPackageManager();
        devices = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        List<ComponentName> active = devices.getActiveAdmins();
        if (active != null) {
            for (ComponentName admin : active) managers.add(admin.getPackageName());
        }
        // Also apps that could ask to become one.
        for (ResolveInfo r : packages.queryBroadcastReceivers(
                new Intent("android.app.action.DEVICE_ADMIN_ENABLED"), PackageManager.GET_DISABLED_COMPONENTS)) {
            managers.add(r.activityInfo.packageName);
        }
    }

    boolean allows(ApplicationInfo app) {
        String pkg = app.packageName;
        boolean system = (app.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean platform = packages.checkSignatures("android", pkg) == PackageManager.SIGNATURE_MATCH;
        boolean manager = managers.contains(pkg) || devices.isDeviceOwnerApp(pkg) || devices.isProfileOwnerApp(pkg);
        return Allowlist.allows(pkg, system, platform, manager);
    }
}
