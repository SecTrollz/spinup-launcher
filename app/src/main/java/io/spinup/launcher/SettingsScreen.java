package io.spinup.launcher;

import android.content.pm.PackageManager;
import android.os.Process;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.spinup.launcher.Settings.Action;
import io.spinup.launcher.Settings.Align;
import io.spinup.launcher.Settings.Language;
import io.spinup.launcher.Settings.Theme;

/** All preferences. A row opens its choices underneath it. */
final class SettingsScreen {
    private interface Pick { void pick(int index); }
    private interface Count { void save(int value); }

    private static final String[] LANGUAGE_NAMES = {
        null, "العربية", "中文", "Hrvatski", "Nederlands", "English", "Eesti keel", "Français", "Deutsch",
        "Ελληνική", "Bahasa Indonesia", "Italiano", "日本", "한국어", "Lietuvių", "فارسی", "Português",
        "Русский", "Español", "Svenska", "ไทย", "Türkçe", "Tiếng Việt"
    };

    private final MainActivity main;
    private final Prefs prefs;
    private LinearLayout page, section;
    private View open;

    SettingsScreen(MainActivity main) {
        this.main = main;
        this.prefs = main.prefs;
    }

    View view() {
        ScrollView scroll = new ScrollView(main);
        scroll.setBackgroundResource(R.drawable.settings_background);
        page = new LinearLayout(main);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(main.dp(16), main.dp(48), main.dp(16), main.dp(32));
        scroll.addView(page);

        section(main.getString(R.string.app_name)).getChildAt(0).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { main.openAppInfo(main.getPackageName(), Process.myUserHandle()); }
        });
        button(R.string.hidden_apps, new Runnable() {
            @Override public void run() { main.showDrawer(DrawerScreen.HIDDEN, true); }
        });
        button(R.string.blocked_apps, new Runnable() {
            @Override public void run() { main.showDrawer(DrawerScreen.BLOCKED, true); }
        });
        button(main.isDefaultHome() ? R.string.change_default_launcher : R.string.set_as_default_launcher,
                new Runnable() {
                    @Override public void run() { main.chooseHome(); }
                });

        section(main.getString(R.string.appearance));
        toggle(R.string.status_bar, "STATUS_BAR", false, new Runnable() {
            @Override public void run() { main.applyStatusBar(); }
        });
        choice(R.string.theme_mode, "APP_THEME", new Theme[] {Theme.System, Theme.Light, Theme.Dark},
                new String[] {s(R.string.lang_system), s(R.string.light), s(R.string.dark)}, prefs.theme(), true);
        String[] languages = LANGUAGE_NAMES.clone();
        languages[0] = s(R.string.lang_system);
        choice(R.string.app_language, "app_language", Language.values(), languages, prefs.language(), true);
        number(R.string.app_text_size, prefs.textSize(), Settings.TEXT_MIN, Settings.TEXT_MAX, new Count() {
            @Override public void save(int v) { prefs.textSize(v); main.showSettings(); }
        });

        section(main.getString(R.string.behavior));
        toggle(R.string.auto_show_keyboard, "AUTO_SHOW_KEYBOARD", true, null);
        toggle(R.string.auto_open_apps, "AUTO_OPEN_APP", true, null);

        section(main.getString(R.string.homescreen));
        number(R.string.apps_on_home_screen, prefs.homeAppsNum(), 0, Settings.MAX_HOME_APPS, new Count() {
            @Override public void save(int v) { prefs.homeAppsNum(v); }
        });
        toggle(R.string.show_time, "SHOW_TIME", true, null);
        toggle(R.string.show_date, "SHOW_DATE", true, null);
        toggle(R.string.lock_home_apps, "HOME_LOCKED", false, null);
        toggle(R.string.extend_home_apps_area, "HOME_CLICK_AREA", false, null);

        section(main.getString(R.string.alignment));
        align(R.string.home_alignment, "HOME_ALIGNMENT", prefs.homeAlign());
        toggle(R.string.home_alignment_bottom, "HOME_ALIGNMENT_BOTTOM", false, null);
        align(R.string.clock_alignment, "TIME_ALIGNMENT", prefs.clockAlign());
        align(R.string.drawer_alignment, "DRAWER_ALIGNMENT", prefs.drawerAlign());

        section(main.getString(R.string.gestures));
        gesture(R.string.swipe_left_app, "SWIPE_LEFT", "Camera");
        gesture(R.string.swipe_right_app, "SWIPE_RIGHT", "Phone");
        gesture(R.string.swipe_up_app, "SWIPE_UP", "");
        gesture(R.string.swipe_down_app, "SWIPE_DOWN", "");
        gesture(R.string.clock_click_app, "CLICK_CLOCK", "Clock");
        gesture(R.string.date_click_app, "CLICK_DATE", "Calendar");
        gesture(R.string.double_tap, "DOUBLE_TAP", "");

        section(main.getString(R.string.backup));
        button(R.string.load_backup, new Runnable() {
            @Override public void run() { main.loadBackup(); }
        });
        button(R.string.store_backup, new Runnable() {
            @Override public void run() { main.saveBackup(); }
        });

        TextView version = text(R.style.TextSmall);
        version.setGravity(Gravity.END);
        try {
            version.setText("Version: " + main.getPackageManager().getPackageInfo(main.getPackageName(), 0).versionName);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
        page.addView(version);
        return scroll;
    }

    private String s(int id) { return main.getString(id); }

    private TextView text(int style) {
        TextView t = new TextView(main, null, 0, style);
        t.setTextSize(Math.max(Settings.TEXT_MIN, prefs.textSize() - 5));
        t.setPadding(main.dp(8), main.dp(8), main.dp(8), main.dp(8));
        return t;
    }

    private LinearLayout section(String title) {
        section = new LinearLayout(main);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setBackgroundResource(R.drawable.rounded_rect_shade_color);
        section.setPadding(main.dp(8), main.dp(8), main.dp(8), main.dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = main.dp(12);
        page.addView(section, lp);
        TextView heading = text(R.style.TextSmallBold);
        heading.setText(title);
        section.addView(heading);
        return section;
    }

    private void button(int label, final Runnable action) {
        TextView t = text(R.style.TextSmall);
        t.setText(label);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        section.addView(t);
    }

    /** A title on the left and the current value on the right; returns the value view. */
    private TextView row(String title, String value) {
        LinearLayout row = new LinearLayout(main);
        TextView name = text(R.style.TextSmall), current = text(R.style.TextSmall);
        name.setText(title);
        current.setText(value);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(current);
        section.addView(row);
        return current;
    }

    private void expands(TextView value, final View panel) {
        panel.setVisibility(View.GONE);
        section.addView(panel);
        ((View) value.getParent()).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean show = panel.getVisibility() != View.VISIBLE;
                if (open != null) open.setVisibility(View.GONE);
                panel.setVisibility(show ? View.VISIBLE : View.GONE);
                open = panel;
            }
        });
    }

    private void toggle(int title, final String key, final boolean def, final Runnable after) {
        final TextView value = row(s(title), s(prefs.is(key, def) ? R.string.on : R.string.off));
        ((View) value.getParent()).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean now = !prefs.is(key, def);
                prefs.set(key, now);
                value.setText(now ? R.string.on : R.string.off);
                if (after != null) after.run();
            }
        });
    }

    private LinearLayout options(String[] labels, final Pick pick) {
        LinearLayout panel = new LinearLayout(main);
        panel.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView option = text(R.style.TextSmall);
            option.setText(labels[i]);
            option.setGravity(Gravity.END);
            option.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { pick.pick(index); }
            });
            panel.addView(option);
        }
        return panel;
    }

    private void choice(int title, final String key, final Enum<?>[] values, final String[] labels,
            Enum<?> current, final boolean restart) {
        int at = Settings.names(values).indexOf(current.name());
        final TextView value = row(s(title), labels[at]);
        expands(value, options(labels, new Pick() {
            @Override public void pick(int i) {
                prefs.set(key, values[i]);
                value.setText(labels[i]);
                open.setVisibility(View.GONE);
                if (restart) main.recreate();
            }
        }));
    }

    private void align(int title, String key, Align current) {
        choice(title, key, Align.values(),
                new String[] {s(R.string.left), s(R.string.center), s(R.string.right)}, current, false);
    }

    private void number(int title, final int start, final int min, final int max, final Count done) {
        final TextView value = row(s(title), String.valueOf(start));
        LinearLayout panel = new LinearLayout(main);
        panel.setGravity(Gravity.END);
        final int[] n = {start};
        for (final String label : new String[] {"−", "+", s(R.string.save)}) {
            TextView t = text(R.style.TextSmall);
            t.setText(label);
            t.setPadding(main.dp(20), main.dp(8), main.dp(20), main.dp(8));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (label.equals("−")) n[0] = Math.max(min, n[0] - 1);
                    else if (label.equals("+")) n[0] = Math.min(max, n[0] + 1);
                    value.setText(String.valueOf(n[0]));
                    if (!label.equals("−") && !label.equals("+")) {
                        open.setVisibility(View.GONE);
                        done.save(n[0]);
                    }
                }
            });
            panel.addView(t);
        }
        expands(value, panel);
    }

    private String actionLabel(Action a) {
        switch (a) {
            case OpenApp: return s(R.string.open_app);
            case LockScreen: return s(R.string.lock_screen);
            case ShowNotification: return s(R.string.show_notifications);
            case ShowAppList: return s(R.string.show_app_list);
            case OpenQuickSettings: return s(R.string.open_quick_settings);
            case ShowRecents: return s(R.string.show_recents);
            default: return s(R.string.disabled);
        }
    }

    private void gesture(int title, final String slot, String fallback) {
        String app = prefs.slot("NAME", slot);
        Action current = prefs.action(slot);
        final TextView value = row(s(title), current == Action.OpenApp
                ? actionLabel(current) + " " + (app.isEmpty() ? fallback : app) : actionLabel(current));
        final Action[] actions = Action.values();
        String[] labels = new String[actions.length];
        for (int i = 0; i < actions.length; i++) labels[i] = actionLabel(actions[i]);
        expands(value, options(labels, new Pick() {
            @Override public void pick(int i) {
                prefs.set(slot + "_ACTION", actions[i]);
                value.setText(actionLabel(actions[i]));
                open.setVisibility(View.GONE);
                if (actions[i] == Action.OpenApp) main.showDrawer(slot, false);
            }
        }));
    }
}
