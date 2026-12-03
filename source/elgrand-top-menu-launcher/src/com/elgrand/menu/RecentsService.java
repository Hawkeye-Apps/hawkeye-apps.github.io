package com.elgrand.menu;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/** Exists only so the RECENT button can press Android's recents key (no remote key needed). */
public class RecentsService extends AccessibilityService {
    static RecentsService instance;
    @Override protected void onServiceConnected() { instance = this; }
    @Override public boolean onUnbind(android.content.Intent i) { instance = null; return super.onUnbind(i); }
    @Override public void onDestroy() { instance = null; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    /** True if Android's recents view was opened. */
    static boolean showRecents() {
        RecentsService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }
}
