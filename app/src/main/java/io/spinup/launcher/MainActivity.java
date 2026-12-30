package io.spinup.launcher;

import android.os.Build;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** The home screen. Reads nothing from the intents that open it. */
public final class MainActivity extends Activity {
    static final int HOME = 0, DRAWER = 1, SETTINGS = 2;
    private static final int SAVE_BACKUP = 1, LOAD_BACKUP = 2;
    private static final int MAX_BACKUP_BYTES = 64 * 1024;

    Prefs prefs;
    private FrameLayout root;
    private int screen = HOME, drawerFrom = HOME;
    private String drawerMode = DrawerScreen.LAUNCH;

    @Override
    protected void attachBaseContext(Context base) {
        Prefs p = new Prefs(base);
        Configuration c = new Configuration(base.getResources().getConfiguration());
        if (p.language() != Settings.Language.System) c.setLocale(Locale.forLanguageTag(p.language().tag));
        if (p.theme() != Settings.Theme.System) {
            int night = p.theme() == Settings.Theme.Dark
                    ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
            c.uiMode = (c.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
        }
        super.attachBaseContext(base.createConfigurationContext(c));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = new Prefs(this);
        root = new FrameLayout(this);
        // Ignore taps while another app draws over the screen.
        root.setFilterTouchesWhenObscured(true);
        setContentView(root);
        setupWindow();
        registerBack();
        if (getResources().getConfiguration().smallestScreenWidthDp < 600) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        if (saved != null && saved.getInt("screen", HOME) == SETTINGS) showSettings();
        else showHome();
    }

    private void setupWindow() {
        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        // Newer than the compile stubs, so reached by name.
        try {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.getClass().getField("layoutInDisplayCutoutMode").setInt(lp, 1);
            window.setAttributes(lp);
            View.class.getMethod("setForceDarkAllowed", boolean.class).invoke(window.getDecorView(), false);
            Window.class.getMethod("setNavigationBarContrastEnforced", boolean.class).invoke(window, false);
        } catch (ReflectiveOperationException ignored) {
            // Android 9 lacks the last two.
        }
    }

    @SuppressWarnings("deprecation")
    void applyStatusBar() {
        int flags = prefs.is("STATUS_BAR", false)
                ? View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                : View.SYSTEM_UI_FLAG_IMMERSIVE | View.SYSTEM_UI_FLAG_FULLSCREEN;
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (night != Configuration.UI_MODE_NIGHT_YES) {
            // Dark system icons on a light theme; 0x10 is the navigation bar (API 27).
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x10;
        }
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    @Override protected void onResume() {
        super.onResume();
        applyStatusBar();
        if (screen == HOME) { // only refresh the button, so first-run tips stay
            View button = root.findViewById(R.id.setDefaultLauncher);
            View tips = root.findViewById(R.id.firstRunTips);
            if (button != null && tips.getVisibility() != View.VISIBLE) {
                button.setVisibility(isDefaultHome() ? View.GONE : View.VISIBLE);
            }
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("screen", screen);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        recreate();
    }

    @Override protected void onStop() {
        if (!isChangingConfigurations() && screen != HOME) showHome();
        super.onStop();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        showHome();
    }

    /** Android 16 no longer calls onBackPressed. The new callback is reached by name. */
    private void registerBack() {
        if (Build.VERSION.SDK_INT < 33) return;
        try {
            Class<?> type = Class.forName("android.window.OnBackInvokedCallback");
            Object callback = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                    new InvocationHandler() {
                        @Override public Object invoke(Object proxy, Method method, Object[] args) {
                            switch (method.getName()) {
                                case "onBackInvoked": onBackPressed(); return null;
                                case "equals": return proxy == args[0];
                                case "hashCode": return System.identityHashCode(proxy);
                                case "toString": return "SpinupBack";
                                default: return null;
                            }
                        }
                    });
            Object dispatcher = Activity.class.getMethod("getOnBackInvokedDispatcher").invoke(this);
            Class.forName("android.window.OnBackInvokedDispatcher")
                    .getMethod("registerOnBackInvokedCallback", int.class, type)
                    .invoke(dispatcher, 0, callback);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override public void onBackPressed() {
        if (screen == DRAWER && drawerFrom == SETTINGS) showSettings();
        else if (screen != HOME) showHome();
    }

    private void show(View v, int which) {
        hideKeyboard();
        screen = which;
        root.removeAllViews();
        root.addView(v);
    }

    void showHome() { show(new HomeScreen(this).view(), HOME); }

    void showSettings() { show(new SettingsScreen(this).view(), SETTINGS); }

    /** mode is DrawerScreen.LAUNCH, DrawerScreen.HIDDEN, or the slot being assigned. */
    void showDrawer(String mode, boolean includeHidden) {
        drawerFrom = screen == DRAWER ? drawerFrom : screen;
        drawerMode = mode;
        DrawerScreen drawer = new DrawerScreen(this, drawerMode, includeHidden);
        show(drawer.view(), DRAWER);
        drawer.focusSearch();
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus == null) return;
        focus.clearFocus();
        DrawerScreen.keyboard(focus, false);
    }

    void toast(CharSequence message) {
        Toast t = Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT);
        t.setGravity(Gravity.CENTER, 0, 0);
        t.show();
    }

    void launch(AppInfo app) { launch(app.pkg, app.activity, app.user); }

    void launchSlot(String id) {
        launch(prefs.slot("PACKAGE", id), prefs.slot("ACTIVITY", id),
                AppInfo.profile(this, prefs.slot("USER", id)));
    }

    private void launch(String pkg, String activity, UserHandle user) {
        try {
            ComponentName component = AppInfo.component(this, pkg, activity, user);
            if (component == null) {
                toast("App not found");
                return;
            }
            if (!AppInfo.allowed(this, pkg, user)) {
                toast("Blocked app");
                return;
            }
            LauncherApps launcher = (LauncherApps) getSystemService(LAUNCHER_APPS_SERVICE);
            launcher.startMainActivity(component, user, null, null);
        } catch (RuntimeException e) {
            toast("Unable to launch app"); // never retried in another profile
        }
    }

    /** Runs the action bound to a gesture slot. */
    void gesture(String slot) {
        switch (prefs.action(slot)) {
            case OpenApp: openSlot(slot); break;
            case ShowAppList: showDrawer(DrawerScreen.LAUNCH, false); break;
            default: break;
        }
    }

    private void openSlot(String slot) {
        if (!prefs.slot("PACKAGE", slot).isEmpty()) {
            launchSlot(slot);
        } else if (slot.equals("SWIPE_UP")) {
            showDrawer(DrawerScreen.LAUNCH, false);
        } else if (slot.equals("SWIPE_RIGHT") || slot.equals("SWIPE_DOWN")) {
            openAllowed(new Intent(Intent.ACTION_DIAL));
        } else if (slot.equals("CLICK_CLOCK")) {
            openClock();
        } else if (slot.equals("CLICK_DATE")) {
            Uri now = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
                    .appendPath(String.valueOf(System.currentTimeMillis())).build();
            if (!openAllowed(new Intent(Intent.ACTION_VIEW, now))) {
                openAllowed(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR));
            }
        } else {
            openAllowed(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        }
    }

    /** Sends a gesture's request straight to an allowed app, never to a chooser. */
    private boolean openAllowed(Intent intent) {
        Policy policy = new Policy(this);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)) {
            if (policy.allows(r.activityInfo.applicationInfo)) {
                return open(new Intent(intent).setClassName(r.activityInfo.packageName, r.activityInfo.name));
            }
        }
        toast("No allowed app for this");
        return false;
    }

    /** Opens the clock app's own icon, which needs no alarm permission. */
    private void openClock() {
        Policy policy = new Policy(this);
        Intent alarms = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(alarms, 0)) {
            if (policy.allows(r.activityInfo.applicationInfo)) {
                launch(r.activityInfo.packageName, "", android.os.Process.myUserHandle());
                return;
            }
        }
        toast("No allowed app for this");
    }

    boolean open(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    boolean isDefaultHome() {
        ResolveInfo home = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        return home != null && home.activityInfo != null
                && getPackageName().equals(home.activityInfo.packageName);
    }

    /** The system's own picker; no second home activity is needed. */
    void chooseHome() {
        if (!open(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS))) {
            open(new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"));
        }
    }

    void openAppInfo(String pkg, UserHandle user) {
        ComponentName component = AppInfo.component(this, pkg, "", user);
        if (component == null) {
            // This launcher is not in its own list.
            open(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + pkg)));
            return;
        }
        ((LauncherApps) getSystemService(LAUNCHER_APPS_SERVICE)).startAppDetailsActivity(component, user, null, null);
    }

    void saveBackup() {
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE, "backup.txt"), SAVE_BACKUP);
    }

    void loadBackup() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain"), LOAD_BACKUP);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (request == SAVE_BACKUP) {
                try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    out.write(prefs.export().getBytes(StandardCharsets.UTF_8));
                }
            } else if (request == LOAD_BACKUP) {
                prefs.restore(read(data.getData()));
                recreate();
            }
        } catch (Exception e) {
            toast("Backup failed: " + e.getMessage());
        }
    }

    private String read(Uri uri) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) {
                all.write(buf, 0, n);
                if (all.size() > MAX_BACKUP_BYTES) throw new IOException("file is too large");
            }
        }
        return new String(all.toByteArray(), StandardCharsets.UTF_8);
    }

    static int gravity(Settings.Align a) {
        return a == Settings.Align.Left ? Gravity.LEFT : a == Settings.Align.Right ? Gravity.RIGHT : Gravity.CENTER;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
