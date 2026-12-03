package com.rusil.home;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

// Lets Power Off put the TV to sleep (GLOBAL_ACTION_LOCK_SCREEN), since device admin doesn't stick on this box.
public class Power extends AccessibilityService {
    static Power inst;
    @Override protected void onServiceConnected() { inst = this; }
    @Override public boolean onUnbind(android.content.Intent i) { inst = null; return super.onUnbind(i); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}
    static boolean sleep() { return inst != null && inst.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN); }
}
