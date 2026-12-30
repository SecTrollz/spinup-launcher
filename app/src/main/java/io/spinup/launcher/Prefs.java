package io.spinup.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import io.spinup.launcher.Settings.Action;
import io.spinup.launcher.Settings.Align;
import io.spinup.launcher.Settings.Language;
import io.spinup.launcher.Settings.Theme;

/** Stored under the same names as before, so older backups still load. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context context) { p = context.getSharedPreferences("io.spinup.launcher", Context.MODE_PRIVATE); }

    boolean is(String key, boolean def) { return p.getBoolean(key, def); }
    void set(String key, boolean v) { p.edit().putBoolean(key, v).apply(); }

    /** True on the first call only. */
    boolean first(String key) {
        boolean first = is(key, true);
        if (first) set(key, false);
        return first;
    }

    int homeAppsNum() { return p.getInt("HOME_APPS_NUM", 4); }
    void homeAppsNum(int v) { p.edit().putInt("HOME_APPS_NUM", v).apply(); }
    int textSize() { return p.getInt("text_size", 18); }
    void textSize(int v) { p.edit().putInt("text_size", v).apply(); }

    private <E extends Enum<E>> E choice(String key, E def) {
        try {
            return Enum.valueOf(def.getDeclaringClass(), p.getString(key, def.name()));
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    void set(String key, Enum<?> v) { p.edit().putString(key, v.name()).apply(); }

    Align homeAlign() { return choice("HOME_ALIGNMENT", Align.Left); }
    Align clockAlign() { return choice("TIME_ALIGNMENT", Align.Left); }
    Align drawerAlign() { return choice("DRAWER_ALIGNMENT", Align.Right); }
    Theme theme() { return choice("APP_THEME", Theme.System); }
    Language language() { return choice("app_language", Language.English); }

    /** The action bound to a gesture slot. */
    Action action(String slot) {
        Action def = slot.equals("SWIPE_DOWN") ? Action.ShowNotification
                : slot.equals("SWIPE_UP") ? Action.ShowAppList
                : slot.equals("DOUBLE_TAP") ? Action.LockScreen : Action.OpenApp;
        return choice(slot + "_ACTION", def);
    }

    /** The app in a home position ("0".."14") or gesture slot. */
    String slot(String field, String id) { return p.getString("APP_" + field + "_" + id, ""); }

    void slot(String id, AppInfo app) {
        p.edit().putString("APP_NAME_" + id, app.label)
                .putString("APP_PACKAGE_" + id, app.pkg)
                .putString("APP_ACTIVITY_" + id, app.activity)
                .putString("APP_ALIAS_" + id, app.alias)
                .putString("APP_USER_" + id, String.valueOf(app.user))
                .apply();
    }

    void slotName(String id, String name) { p.edit().putString("APP_NAME_" + id, name).apply(); }

    String alias(String pkg) { return p.getString(pkg, ""); }
    void alias(String pkg, String alias) { p.edit().putString(pkg, alias).apply(); }

    Set<String> hidden() { return new HashSet<>(p.getStringSet("HIDDEN_APPS", new HashSet<String>())); }
    void hidden(Set<String> v) { p.edit().putStringSet("HIDDEN_APPS", v).apply(); }

    String export() throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            Object v = e.getValue();
            o.put(e.getKey(), v instanceof Set ? new JSONArray((Set<?>) v) : v);
        }
        return o.toString();
    }

    /** Checks the whole file before changing anything. */
    @SuppressWarnings("unchecked")
    void restore(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        Map<String, Object> raw = new HashMap<>();
        for (Iterator<String> keys = o.keys(); keys.hasNext(); ) {
            String key = keys.next();
            Object v = o.get(key);
            if (v instanceof JSONArray) {
                Set<Object> items = new HashSet<>();
                for (int i = 0; i < ((JSONArray) v).length(); i++) items.add(((JSONArray) v).get(i));
                v = items;
            }
            raw.put(key, v);
        }
        SharedPreferences.Editor edit = p.edit();
        for (Map.Entry<String, Object> e : Settings.validate(raw).entrySet()) {
            Object v = e.getValue();
            if (v instanceof Boolean) edit.putBoolean(e.getKey(), (Boolean) v);
            else if (v instanceof Integer) edit.putInt(e.getKey(), (Integer) v);
            else if (v instanceof String) edit.putString(e.getKey(), (String) v);
            else edit.putStringSet(e.getKey(), (Set<String>) v);
        }
        edit.apply();
    }
}
