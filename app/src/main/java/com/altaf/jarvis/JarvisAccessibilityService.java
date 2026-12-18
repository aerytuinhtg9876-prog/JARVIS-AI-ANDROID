package com.altaf.jarvis;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/** User-enabled accessibility helper. Actions run only after the user enables this service. */
public class JarvisAccessibilityService extends AccessibilityService {
    private static volatile JarvisAccessibilityService instance;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override public void onServiceConnected() { super.onServiceConnected(); instance = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() { if (instance == this) instance = null; super.onDestroy(); }

    public static boolean isEnabled() { return instance != null; }
    public static boolean global(int action) {
        JarvisAccessibilityService s = instance;
        return s != null && s.performGlobalAction(action);
    }
    public static boolean clickText(String text) {
        JarvisAccessibilityService s = instance;
        if (s == null || text == null || text.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = s.getRootInActiveWindow();
        if (root == null) return false;
        try {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(text);
            if (nodes == null) return false;
            for (AccessibilityNodeInfo node : nodes) {
                AccessibilityNodeInfo current = node;
                while (current != null) {
                    if (current.isClickable() && current.isEnabled()) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    current = current.getParent();
                }
            }
        } finally { root.recycle(); }
        return false;
    }
    public static boolean clickFirstYouTubeVideo() {
        JarvisAccessibilityService s = instance;
        if (s == null) return false;
        AccessibilityNodeInfo root = s.getRootInActiveWindow();
        if (root == null) return false;
        try { return clickVideoRecursive(root); }
        finally { root.recycle(); }
    }
    private static boolean clickVideoRecursive(AccessibilityNodeInfo node) {
        String id = node.getViewIdResourceName();
        if (id != null && (id.contains("video_title") || id.contains("video_title_container"))) {
            AccessibilityNodeInfo p = node;
            while (p != null) {
                if (p.isClickable() && p.isEnabled()) return p.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                p = p.getParent();
            }
        }
        for (int i=0; i<node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean clicked = clickVideoRecursive(child);
                child.recycle();
                if (clicked) return true;
            }
        }
        return false;
    }
    public static boolean setTextInFocusedField(String text) {
        JarvisAccessibilityService s = instance;
        if (s == null) return false;
        AccessibilityNodeInfo root = s.getRootInActiveWindow();
        if (root == null) return false;
        try {
            return setTextRecursive(root, text == null ? "" : text);
        } finally { root.recycle(); }
    }
    private static boolean setTextRecursive(AccessibilityNodeInfo node, String text) {
        if (node.isEditable() && node.isEnabled()) {
            android.os.Bundle args = new android.os.Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        }
        for (int i=0; i<node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean done = setTextRecursive(child, text);
                child.recycle();
                if (done) return true;
            }
        }
        return false;
    }
    public static boolean scroll(boolean forward) {
        JarvisAccessibilityService s = instance;
        if (s == null) return false;
        AccessibilityNodeInfo root = s.getRootInActiveWindow();
        if (root == null) return false;
        try { return root.performAction(forward ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD); }
        finally { root.recycle(); }
    }
    public static boolean tap(float x, float y) {
        JarvisAccessibilityService s = instance;
        if (s == null || android.os.Build.VERSION.SDK_INT < 24) return false;
        Path path = new Path(); path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 100)).build();
        return s.dispatchGesture(gesture, null, null);
    }
    public static boolean prepareWhatsAppMessage(String contactName, String message) {
        JarvisAccessibilityService s = instance;
        if (s == null) return false;
        s.handler.postDelayed(() -> {
            clickText("Search");
            s.handler.postDelayed(() -> {
                if (!setTextInFocusedField(contactName)) return;
                s.handler.postDelayed(() -> {
                    clickText(contactName);
                    s.handler.postDelayed(() -> setTextInFocusedField(message), 900);
                }, 1000);
            }, 500);
        }, 700);
        return true;
    }
}