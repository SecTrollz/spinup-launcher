package io.spinup.launcher;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

/** Clock, date, shortcuts and gestures. */
final class HomeScreen {
    private final MainActivity main;
    private final Prefs prefs;

    HomeScreen(MainActivity main) {
        this.main = main;
        this.prefs = main.prefs;
    }

    View view() {
        View v = main.getLayoutInflater().inflate(R.layout.fragment_home, null);
        TextClock clock = (TextClock) v.findViewById(R.id.clock), date = (TextClock) v.findViewById(R.id.date);
        clock.setTextSize(prefs.textSize() * 2.5f);
        date.setTextSize(prefs.textSize());
        clock.setVisibility(prefs.is("SHOW_TIME", true) ? View.VISIBLE : View.GONE);
        date.setVisibility(prefs.is("SHOW_DATE", true) ? View.VISIBLE : View.GONE);
        ((LinearLayout) v.findViewById(R.id.dateTimeLayout)).setGravity(MainActivity.gravity(prefs.clockAlign()));
        clock.setOnClickListener(gestureClick("CLICK_CLOCK"));
        date.setOnClickListener(gestureClick("CLICK_DATE"));
        v.findViewById(R.id.spinupButton).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View button) {
                main.startActivity(new Intent(main, io.spinup.RunActivity.class));
            }
        });

        v.findViewById(R.id.touchArea).setOnTouchListener(new Swipes(main, true) {
            @Override void swipe(String slot) { main.gesture(slot); }
            @Override void doubleTap() { main.gesture("DOUBLE_TAP"); }
            @Override void longPress(View area) { main.showSettings(); }
        });

        addShortcuts((LinearLayout) v.findViewById(R.id.homeAppsLayout));

        View tips = v.findViewById(R.id.firstRunTips), setDefault = v.findViewById(R.id.setDefaultLauncher);
        if (prefs.first("FIRST_SETTINGS_OPEN")) tips.setVisibility(View.VISIBLE);
        else setDefault.setVisibility(main.isDefaultHome() ? View.GONE : View.VISIBLE);
        setDefault.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View button) { main.chooseHome(); }
        });
        return v;
    }

    private View.OnClickListener gestureClick(final String slot) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) { main.gesture(slot); }
        };
    }

    private void addShortcuts(LinearLayout list) {
        int align = MainActivity.gravity(prefs.homeAlign());
        list.setGravity(align | (prefs.is("HOME_ALIGNMENT_BOTTOM", false) ? Gravity.BOTTOM : Gravity.CENTER_VERTICAL));
        for (int i = 0; i < prefs.homeAppsNum(); i++) {
            final String id = String.valueOf(i);
            final TextView item = (TextView) main.getLayoutInflater().inflate(R.layout.home_app_button, list, false);
            item.setTextSize(prefs.textSize());
            item.setText(prefs.slot("NAME", id));
            item.setGravity(align);
            if (!prefs.is("HOME_CLICK_AREA", false)) {
                item.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            item.setOnTouchListener(new Swipes(main, false) {
                @Override void tap(View v) {
                    if (prefs.slot("NAME", id).isEmpty()) main.toast("Long press to select app");
                    else main.launchSlot(id);
                }
                @Override void longPress(View v) {
                    if (!prefs.is("HOME_LOCKED", false)) main.showDrawer(id, !prefs.slot("NAME", id).isEmpty());
                }
                @Override void swipe(String slot) { main.gesture(slot); }
            });
            list.addView(item);
        }
    }
}
