package io.spinup.launcher;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The saved settings and their limits. An imported backup is untrusted: anything
 * unknown, mistyped or out of range rejects the whole file.
 */
public final class Settings {
    private Settings() {}

    public enum Action { Disabled, OpenApp, ShowAppList }

    /** Actions that needed a permission; older backups load with them turned off. */
    private static final Set<String> RETIRED = set("LockScreen", "OpenQuickSettings", "ShowRecents", "ShowNotification");
    public enum Align { Left, Center, Right }
    public enum Theme { System, Dark, Light }
    public enum Language {
        System(""), Arabic("ar"), Chinese("zh-CN"), Croatian("hr"), Dutch("nl"), English("en"),
        Estonian("et"), French("fr"), German("de"), Greek("el"), Indonesian("id"), Italian("it"),
        Japanese("ja"), Korean("ko"), Lithuanian("lt"), Persian("fa"), Portuguese("pt-PT"),
        Russian("ru"), Spanish("es"), Swedish("sv"), Thai("th"), Turkish("tr"), Vietnamese("vi");

        public final String tag;
        Language(String tag) { this.tag = tag; }
    }

    public static final int MAX_HOME_APPS = 15;
    public static final int TEXT_MIN = 10, TEXT_MAX = 60;
    public static final int MAX_STRING = 256;

    /** Gesture slots that hold an app, besides home positions 0..14. */
    public static final String[] SLOTS = {
        "SWIPE_RIGHT", "SWIPE_LEFT", "SWIPE_DOWN", "SWIPE_UP", "CLICK_CLOCK", "CLICK_DATE", "DOUBLE_TAP"
    };

    private static final Pattern SLOT_KEY = Pattern.compile(
            "APP_(NAME|PACKAGE|ACTIVITY|ALIAS|USER)_([0-9]|1[0-4]|SWIPE_RIGHT|SWIPE_LEFT|SWIPE_DOWN|SWIPE_UP|CLICK_CLOCK|CLICK_DATE|DOUBLE_TAP)");
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");

    private static final Set<String> FLAGS = set("FIRST_OPEN", "FIRST_SETTINGS_OPEN", "AUTO_SHOW_KEYBOARD",
            "AUTO_OPEN_APP", "HOME_ALIGNMENT_BOTTOM", "HOME_CLICK_AREA", "STATUS_BAR", "SHOW_DATE",
            "SHOW_TIME", "HOME_LOCKED", "HIDDEN_APPS_UPDATED", "LOCK_MODE");

    private static final Map<String, Class<? extends Enum<?>>> CHOICES = new HashMap<>();
    static {
        for (String k : new String[] {"SWIPE_LEFT_ACTION", "SWIPE_RIGHT_ACTION", "SWIPE_DOWN_ACTION",
                "SWIPE_UP_ACTION", "CLICK_CLOCK_ACTION", "CLICK_DATE_ACTION", "DOUBLE_TAP_ACTION"}) {
            CHOICES.put(k, Action.class);
        }
        CHOICES.put("HOME_ALIGNMENT", Align.class);
        CHOICES.put("DRAWER_ALIGNMENT", Align.class);
        CHOICES.put("TIME_ALIGNMENT", Align.class);
        CHOICES.put("APP_THEME", Theme.class);
        CHOICES.put("app_language", Language.class);
    }

    private static Set<String> set(String... s) {
        Set<String> out = new HashSet<>();
        for (String v : s) out.add(v);
        return out;
    }

    /** Returns the values to store (Boolean, Integer, String or Set of String). */
    public static Map<String, Object> validate(Map<String, Object> in) {
        if (in.size() > 2000) throw new IllegalArgumentException("too many entries");
        Map<String, Object> out = new HashMap<>();
        for (Map.Entry<String, Object> e : in.entrySet()) {
            String key = e.getKey();
            Object v = e.getValue();
            if (FLAGS.contains(key)) {
                check(v instanceof Boolean, key);
                out.put(key, v);
            } else if (key.equals("HOME_APPS_NUM")) {
                out.put(key, number(key, v, 0, MAX_HOME_APPS));
            } else if (key.equals("text_size")) {
                out.put(key, number(key, v, TEXT_MIN, TEXT_MAX));
            } else if (CHOICES.containsKey(key)) {
                if (CHOICES.get(key) == Action.class && RETIRED.contains(v)) v = Action.Disabled.name();
                boolean known = false;
                for (Enum<?> c : CHOICES.get(key).getEnumConstants()) known |= c.name().equals(v);
                check(known, key);
                out.put(key, v);
            } else if (key.equals("HIDDEN_APPS")) {
                check(v instanceof Collection, key);
                Set<String> apps = new HashSet<>();
                for (Object item : (Collection<?>) v) {
                    check(text(item) && PACKAGE.matcher(((String) item).split("\\|", 2)[0]).matches(), key);
                    apps.add((String) item);
                }
                out.put(key, apps);
            } else if (SLOT_KEY.matcher(key).matches() || PACKAGE.matcher(key).matches()) {
                check(text(v), key); // an app slot, or an app's alias stored under its package name
                out.put(key, v);
            } else {
                throw new IllegalArgumentException("unknown setting: " + key);
            }
        }
        return out;
    }

    private static boolean text(Object v) { return v instanceof String && ((String) v).length() <= MAX_STRING; }

    private static int number(String key, Object v, int min, int max) {
        check(v instanceof Integer || v instanceof Long, key);
        long n = ((Number) v).longValue();
        check(n >= min && n <= max, key);
        return (int) n;
    }

    private static void check(boolean ok, String key) {
        if (!ok) throw new IllegalArgumentException("bad value for " + key);
    }

    static List<String> names(Enum<?>[] values) {
        List<String> out = new ArrayList<>();
        for (Enum<?> v : values) out.add(v.name());
        return out;
    }
}
