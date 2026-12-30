package io.spinup.launcher;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Which apps this launcher will open.
 *
 * Android's compatibility document requires functions (phone, messages, settings,
 * files, browser and so on) but names no packages, so the names are listed here for
 * AOSP, Google and Motorola builds. A listed name counts only for an app that is part
 * of the phone's system image, so an installed app cannot borrow it.
 *
 * Anything else must be signed with the same key as Android itself on this phone
 * (the firmware maker's platform key). Device management apps are always refused.
 */
public final class Allowlist {
    private Allowlist() {}

    static final String SETTINGS = "com.android.settings";

    private static final Set<String> REQUIRED = new HashSet<>(Arrays.asList(
            SETTINGS,
            // phone, messages, contacts
            "com.android.dialer", "com.google.android.dialer",
            "com.android.messaging", "com.google.android.apps.messaging",
            "com.android.contacts", "com.google.android.contacts",
            // camera and photos
            "com.android.camera2", "com.google.android.GoogleCamera",
            "com.motorola.camera2", "com.motorola.camera3",
            "com.android.gallery3d", "com.google.android.apps.photos",
            // clock, calendar, calculator
            "com.android.deskclock", "com.google.android.deskclock",
            "com.android.calendar", "com.google.android.calendar",
            "com.android.calculator2", "com.google.android.calculator",
            // files and browser
            "com.android.documentsui", "com.google.android.documentsui",
            "com.android.browser", "com.android.chrome"));

    public static boolean allows(String pkg, boolean systemApp, boolean platformSigned, boolean deviceManager) {
        if (systemApp && SETTINGS.equals(pkg)) return true;
        if (deviceManager) return false;
        return platformSigned || systemApp && REQUIRED.contains(pkg);
    }
}
