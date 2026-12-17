package dev.aospqs;

import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Rect;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LSPosed entry point for AOSP QS (One UI 9).
 * Guards against Lock Screen / Keyguard / AOD so the panel never overlays the lock screen.
 */
public class Main implements IXposedHookLoadPackage {
    private static final String SYSTEMUI_PKG = "com.android.systemui";
    private static final String QS_TILE_CLASS = "com.android.systemui.qs.tileimpl.QSTileImpl";
    private static final String QS_FACTORY_CLASS = "com.android.systemui.qs.tileimpl.QSFactoryImpl";
    private static final String SEC_QS_ROOT = "com.android.systemui.samsung.quicksetting.view.SecQSPanelComposeRoot";

    private final Map<String, Object> tiles = Collections.synchronizedMap(new LinkedHashMap<String, Object>());
    private final Map<String, String> signatures = new ConcurrentHashMap<String, String>();
    private final Rect tmpRect = new Rect();

    private volatile Object qsFactory;
    private volatile PanelView panel;
    private View notificationStack;
    private KeyguardManager keyguardManager;
    private PowerManager powerManager;
    private float lastRootAlpha = -1f;
    private boolean lastVisible = false;

    private final Runnable syncTiles = new Runnable() {
        @Override
        public void run() {
            PanelView p = panel;
            if (p == null) return;
            try {
                Map<String, Object> copy;
                synchronized (tiles) {
                    copy = new LinkedHashMap<String, Object>(tiles);
                }
                p.setQsFactory(qsFactory);
                p.updateTiles(copy, true);
            } catch (Throwable t) {
                XposedBridge.log("AOSPQS syncTiles error: " + t);
            }
        }
    };

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!SYSTEMUI_PKG.equals(lp.packageName)) return;
        XposedBridge.log("AOSPQS 1.2 loaded");

        XposedBridge.hookAllMethods(
            XposedHelpers.findClass(QS_TILE_CLASS, lp.classLoader),
            "handleRefreshState",
            new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        onTileRefreshed(p.thisObject);
                    } catch (Throwable t) {
                        XposedBridge.log(t);
                    }
                }
            }
        );

        try {
            Class<?> factoryCls = XposedHelpers.findClass(QS_FACTORY_CLASS, lp.classLoader);
            XposedBridge.hookAllMethods(factoryCls, "createTile", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (p.thisObject != null && qsFactory != p.thisObject) {
                        qsFactory = p.thisObject;
                        PanelView pv = panel;
                        if (pv != null) pv.setQsFactory(qsFactory);
                        XposedBridge.log("AOSPQS captured QSFactoryImpl");
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("AOSPQS QSFactoryImpl hook skipped: " + t);
        }

        XposedHelpers.findAndHookMethod(View.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                final View v = (View) p.thisObject;
                if (!SEC_QS_ROOT.equals(v.getClass().getName())) return;
                v.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            attachPanel(v);
                        } catch (Throwable t) {
                            XposedBridge.log(t);
                        }
                    }
                });
            }
        });
    }

    private void onTileRefreshed(Object tile) {
        Object specObj = XposedHelpers.callMethod(tile, "getTileSpec");
        if (specObj == null) return;
        String spec = String.valueOf(specObj);
        tiles.put(spec, tile);

        Object state = XposedHelpers.callMethod(tile, "getState");
        String sig = safeField(state, "state") + "|"
            + safeField(state, "label") + "|"
            + safeField(state, "secondaryLabel");

        String prev = signatures.put(spec, sig);
        PanelView p = panel;
        if (!sig.equals(prev) && p != null) {
            p.removeCallbacks(syncTiles);
            p.postDelayed(syncTiles, 60);
        }
    }

    private void attachPanel(final View root) {
        if (!(root.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) root.getParent();
        if (panel != null && panel.getParent() == parent) return;

        if (panel != null) {
            panel.onPanelDeactivated();
            if (panel.getParent() instanceof ViewGroup) {
                ((ViewGroup) panel.getParent()).removeView(panel);
            }
        }

        Context ctx = root.getContext();
        keyguardManager = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
        powerManager = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);

        lastRootAlpha = -1f;
        lastVisible = false;
        panel = new PanelView(ctx, new PanelView.ModeListener() {
            @Override
            public void onModeChanged(boolean samsungStock) {
                applyRootAlpha(root, samsungStock || tiles.isEmpty() || isLockedOrOff() ? 1f : 0f);
            }
        });
        panel.setQsFactory(qsFactory);

        parent.addView(panel, new ViewGroup.LayoutParams(-1, -1));
        panel.onPanelActivated();
        panel.post(syncTiles);

        panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                if (panel != null) panel.onPanelActivated();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                if (panel != null) panel.onPanelDeactivated();
                applyRootAlpha(root, 1f);
            }
        });

        panel.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                PanelView p = panel;
                if (p == null) return true;
                try {
                    boolean lockedOrOff = isLockedOrOff();
                    boolean wantVisible = !lockedOrOff && isShown(root) && !notificationsShowing(root);

                    float targetAlpha = (p.isSamsungMode() || tiles.isEmpty() || lockedOrOff) ? 1f : 0f;
                    applyRootAlpha(root, targetAlpha);

                    if (wantVisible != lastVisible) {
                        lastVisible = wantVisible;
                        p.onPanelVisibilityChanged(wantVisible);
                        XposedBridge.log("AOSPQS visible=" + wantVisible + " locked=" + lockedOrOff);
                    }
                } catch (Throwable t) {
                    XposedBridge.log(t);
                }
                return true;
            }
        });

        XposedBridge.log("AOSPQS 1.2 panel attached, tiles=" + tiles.size());
    }

    private boolean isLockedOrOff() {
        try {
            if (powerManager != null && !powerManager.isInteractive()) return true;
            if (keyguardManager != null && keyguardManager.isKeyguardLocked()) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    private void applyRootAlpha(View root, float alpha) {
        if (lastRootAlpha == alpha) return;
        try {
            XposedHelpers.callMethod(root, "setTransitionAlpha", alpha);
            lastRootAlpha = alpha;
        } catch (Throwable ignored) {}
    }

    private boolean notificationsShowing(View root) {
        if (notificationStack == null || !notificationStack.isAttachedToWindow()) {
            int id = root.getResources().getIdentifier("notification_stack_scroller", "id", SYSTEMUI_PKG);
            if (id == 0) return false;
            notificationStack = root.getRootView().findViewById(id);
        }
        if (!(notificationStack instanceof ViewGroup) || !isShown(notificationStack)) return false;

        ViewGroup group = (ViewGroup) notificationStack;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!child.getClass().getName().contains("Shelf")
                && isShown(child)
                && child.getHeight() > 0
                && child.getGlobalVisibleRect(tmpRect)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isShown(View v) {
        if (!v.isShown()) return false;
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) {
            if (((View) p).getAlpha() < 0.05f) return false;
        }
        return true;
    }

    private static Object safeField(Object obj, String name) {
        if (obj == null) return null;
        try {
            return XposedHelpers.getObjectField(obj, name);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
