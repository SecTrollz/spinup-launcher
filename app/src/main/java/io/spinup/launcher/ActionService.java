package io.spinup.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

/** Performs the two actions Android offers no other way to do. Reads nothing. */
public final class ActionService extends AccessibilityService {
    static final int LOCK_SCREEN = 8; // GLOBAL_ACTION_LOCK_SCREEN, API 28
    static final int RECENTS = AccessibilityService.GLOBAL_ACTION_RECENTS;

    private static ActionService instance;

    static ActionService instance() { return instance; }

    @Override protected void onServiceConnected() { instance = this; }

    @Override public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
}
