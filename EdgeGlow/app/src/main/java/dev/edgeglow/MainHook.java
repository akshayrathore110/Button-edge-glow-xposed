package dev.edgeglow;

import android.content.Context;
import android.view.KeyEvent;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * - system_server ("android"): hooks PhoneWindowManager.interceptKeyBeforeQueueing to draw the glow.
 * - com.android.systemui: makes the volume panel grow out of the glow (optional, see PanelHook).
 * The key hook only reads the event and never changes the result, so key handling is untouched.
 */
public class MainHook implements IXposedHookLoadPackage {
    private static Context sCtx;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if ("android".equals(lpparam.packageName)) {
            hookKeys(lpparam);
        } else if ("com.android.systemui".equals(lpparam.packageName)) {
            PanelHook.install();
        }
    }

    private static void hookKeys(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.android.server.policy.PhoneWindowManager", lpparam.classLoader,
                    "interceptKeyBeforeQueueing", KeyEvent.class, int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                KeyEvent e = (KeyEvent) param.args[0];
                                if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() != 0) return;
                                int key;
                                switch (e.getKeyCode()) {
                                    case KeyEvent.KEYCODE_VOLUME_UP:
                                        key = Cfg.UP;
                                        break;
                                    case KeyEvent.KEYCODE_VOLUME_DOWN:
                                        key = Cfg.DOWN;
                                        break;
                                    case KeyEvent.KEYCODE_POWER:
                                        key = Cfg.POWER;
                                        break;
                                    default:
                                        return;
                                }
                                if (sCtx == null) {
                                    sCtx = (Context) XposedHelpers.getObjectField(param.thisObject, "mContext");
                                }
                                GlowController.post(sCtx, key);
                            } catch (Throwable ignored) {
                                // never let a cosmetic feature disturb key dispatch
                            }
                        }
                    });
            XposedBridge.log("EdgeGlow: hooked PhoneWindowManager.interceptKeyBeforeQueueing");
        } catch (Throwable t) {
            XposedBridge.log("EdgeGlow: key hook failed: " + t);
        }
    }
}
