package io.spinup.launcher;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Process;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The searchable app list, also used to pick an app for a shortcut or gesture. */
final class DrawerScreen {
    static final String LAUNCH = "LAUNCH", HIDDEN = "HIDDEN", BLOCKED = "BLOCKED";

    private static final class Row {
        AppInfo app;
        View view;
    }

    private final MainActivity main;
    private final Prefs prefs;
    private final String mode;
    private final View root;
    private final EditText search;
    private final LinearLayout list;
    private final List<Row> rows = new ArrayList<>();

    DrawerScreen(MainActivity main, final String mode, boolean includeHidden) {
        this.main = main;
        this.prefs = main.prefs;
        this.mode = mode;
        root = main.getLayoutInflater().inflate(R.layout.fragment_app_drawer, null);
        search = (EditText) root.findViewById(R.id.search);
        list = (LinearLayout) root.findViewById(R.id.list);
        search.setGravity(MainActivity.gravity(prefs.drawerAlign()));
        if (mode.equals(HIDDEN)) search.setHint(R.string.hidden_apps);
        if (mode.equals(BLOCKED)) search.setHint(R.string.blocked_apps);
        if (prefs.first("FIRST_OPEN")) root.findViewById(R.id.appDrawerTip).setVisibility(View.VISIBLE);

        if (mode.matches("[0-9]+")) {
            TextView rename = (TextView) root.findViewById(R.id.drawerButton);
            rename.setText(R.string.rename);
            rename.setVisibility(View.VISIBLE);
            rename.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String name = search.getText().toString().trim();
                    if (name.isEmpty()) return;
                    prefs.slotName(mode, name);
                    main.onBackPressed();
                }
            });
        }

        for (AppInfo app : AppInfo.list(main, prefs, mode.equals(HIDDEN), includeHidden, mode.equals(BLOCKED))) add(app);
        list.setLayoutAnimation(AnimationUtils.loadLayoutAnimation(main, R.anim.layout_anim_from_bottom));
        emptyHint();
        watchSearch();
        watchScroll((ScrollView) root.findViewById(R.id.scroll));
    }

    View view() { return root; }

    void focusSearch() {
        if (!prefs.is("AUTO_SHOW_KEYBOARD", true)) return;
        search.postDelayed(new Runnable() {
            @Override public void run() {
                if (search.isAttachedToWindow()) {
                    search.requestFocus();
                    keyboard(search, true);
                }
            }
        }, 100);
    }

    static void keyboard(View v, boolean show) {
        InputMethodManager imm = (InputMethodManager) v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (show) imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
        else imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private void emptyHint() {
        root.findViewById(R.id.listEmptyHint).setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void choose(AppInfo app) {
        if (mode.equals(BLOCKED)) { // its settings page: restrict battery, force stop, disable
            main.openAppInfo(app.pkg, app.user);
            return;
        }
        if (mode.equals(LAUNCH) || mode.equals(HIDDEN)) {
            main.showHome();
            main.launch(app);
        } else {
            prefs.slot(mode, app);
            main.onBackPressed();
        }
    }

    private void add(final AppInfo app) {
        final Row row = new Row();
        row.app = app;
        row.view = main.getLayoutInflater().inflate(R.layout.adapter_app_drawer, list, false);
        final TextView title = (TextView) row.view.findViewById(R.id.appTitle);
        final View actions = row.view.findViewById(R.id.appHideLayout);
        final EditText renameEdit = (EditText) row.view.findViewById(R.id.appRenameEdit);
        final TextView renameButton = (TextView) row.view.findViewById(R.id.appRename);

        title.setTextSize(prefs.textSize());
        title.setText(mode.equals(BLOCKED) ? app.name() + "\n" + app.pkg : app.name());
        if (mode.equals(BLOCKED)) title.setMaxLines(2);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) title.getLayoutParams();
        params.gravity = MainActivity.gravity(prefs.drawerAlign());
        title.setLayoutParams(params);
        if (!app.user.equals(Process.myUserHandle())) { // mark apps from another profile
            Drawable icon = main.getDrawable(R.drawable.work_profile);
            int size = main.dp(prefs.textSize());
            icon.setBounds(0, 0, size, size);
            boolean left = prefs.drawerAlign() == Settings.Align.Left;
            title.setCompoundDrawables(left ? null : icon, null, left ? icon : null, null);
            title.setCompoundDrawablePadding(20);
        }

        View frame = row.view.findViewById(R.id.appTitleFrame);
        frame.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { choose(app); }
        });
        frame.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (mode.equals(BLOCKED)) return false;
                renameEdit.setText(app.name());
                actions.setVisibility(View.VISIBLE);
                return true;
            }
        });
        actions.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { actions.setVisibility(View.GONE); }
        });

        renameEdit.addTextChangedListener(new SimpleWatcher() {
            @Override public void afterTextChanged(Editable s) {
                String text = s.toString();
                renameButton.setText(text.isEmpty() ? R.string.reset
                        : text.equals(app.alias) || text.equals(app.label) ? R.string.cancel : R.string.rename);
            }
        });
        final Runnable commit = new Runnable() {
            @Override public void run() {
                String name = renameEdit.getText().toString().trim();
                if (name.length() > Settings.MAX_STRING) return;
                app.alias = name.equals(app.label) ? "" : name;
                prefs.alias(app.pkg, app.alias);
                title.setText(app.name());
                actions.setVisibility(View.GONE);
                keyboard(renameEdit, false);
            }
        };
        renameButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { commit.run(); }
        });
        renameEdit.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (id != EditorInfo.IME_ACTION_DONE && (e == null || e.getAction() != KeyEvent.ACTION_DOWN)) {
                    return false;
                }
                commit.run();
                return true;
            }
        });

        android.widget.ImageView hide = (android.widget.ImageView) row.view.findViewById(R.id.appHide);
        hide.setImageResource(mode.equals(HIDDEN) ? R.drawable.visibility : R.drawable.visibility_off);
        hide.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Set<String> hidden = prefs.hidden();
                if (mode.equals(HIDDEN)) hidden.remove(app.hiddenKey());
                else hidden.add(app.hiddenKey());
                prefs.hidden(hidden);
                list.removeView(row.view);
                rows.remove(row);
                emptyHint();
                if (mode.equals(HIDDEN) && rows.isEmpty()) main.onBackPressed();
            }
        });

        View info = row.view.findViewById(R.id.appInfo);
        info.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.showHome();
                main.openAppInfo(app.pkg, app.user);
            }
        });
        info.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { // Android asks the user to confirm
                main.open(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg))
                        .putExtra(Intent.EXTRA_USER, app.user));
                return true;
            }
        });

        rows.add(row);
        list.addView(row.view);
    }

    private void watchSearch() {
        search.addTextChangedListener(new SimpleWatcher() {
            @Override public void afterTextChanged(Editable s) {
                String typed = s.toString().trim();
                Row only = null;
                int matches = 0;
                for (Row row : rows) {
                    boolean match = typed.isEmpty() || matches(row.app.name(), typed);
                    row.view.setVisibility(match ? View.VISIBLE : View.GONE);
                    if (match) {
                        matches++;
                        only = row;
                    }
                }
                if (matches == 1 && !typed.isEmpty() && mode.equals(LAUNCH) && prefs.is("AUTO_OPEN_APP", true)) {
                    choose(only.app);
                }
            }
        });
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                for (Row row : rows) {
                    if (row.view.getVisibility() == View.VISIBLE) {
                        choose(row.app);
                        break;
                    }
                }
                return true;
            }
        });
    }

    private static boolean matches(String name, String typed) {
        String needle = typed.toLowerCase();
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "").replaceAll("[-_+,. ]", "");
        return name.toLowerCase().contains(needle) || plain.toLowerCase().contains(needle);
    }

    /** Pull down at the top closes the list; scrolling hides the keyboard. */
    private void watchScroll(final ScrollView scroll) {
        scroll.setOnTouchListener(new View.OnTouchListener() {
            private float startY = -1;
            private boolean fromTop;

            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    if (startY < 0) {
                        startY = e.getRawY();
                        fromTop = !scroll.canScrollVertically(-1);
                        keyboard(search, false);
                    }
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    float moved = startY < 0 ? 0 : e.getRawY() - startY;
                    startY = -1;
                    if (fromTop && moved > main.dp(64)) main.onBackPressed();
                }
                return false;
            }
        });
    }

    private abstract static class SimpleWatcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
    }
}
