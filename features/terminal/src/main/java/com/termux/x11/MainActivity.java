package com.termux.x11;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import androidx.annotation.Keep;
import com.termux.x11.input.InputEventSender;
import com.termux.x11.input.TouchInputHandler;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Keep
public class MainActivity extends ContextWrapper {
    public static final String ACTION_CUSTOM = "com.termux.x11.ACTION_CUSTOM";
    public static final Handler handler = new Handler(Looper.getMainLooper());
    public static volatile CmdEntryPoint activeEntryPoint;
    private static final WeakHashMap<Context, MainActivity> instances = new WeakHashMap<>();

    public long lastServerHeartbeat = 0L;
    public final Prefs prefs = new Prefs();
    public LorieView lorieView;
    public TouchInputHandler mInputHandler;
    public ExtraKeysStub mExtraKeys = null;
    public boolean useTermuxEKBarBehaviour = false;

    public static class ExtraKeysStub {
        public void withoutCtrlAlt(Runnable r) { r.run(); }
        public void unsetSpecialKeys() {}
    }

    public void setCapturingEnabled(boolean enabled) {}

    public void clientConnectedStateChanged() {}

    public MainActivity(Context base) {
        super(base);
    }

    public static synchronized MainActivity findActivity(Context context) {
        if (context instanceof MainActivity) return (MainActivity) context;
        MainActivity existing = instances.get(context);
        if (existing == null) {
            existing = new MainActivity(context);
            instances.put(context, existing);
        }
        return existing;
    }

    public LorieView getLorieView() {
        return lorieView;
    }

    public interface X11WindowBridge {
        void windowChanged(Surface surface);
        void cursorWindowChanged(Surface surface);
    }

    private Surface lastSurface;
    private Surface lastCursorSurface;
    private final ExecutorService surfaceExecutor = Executors.newSingleThreadExecutor();
    public X11WindowBridge windowBridge;

    public void attachLorieView(LorieView view) {
        this.lorieView = view;
        this.mInputHandler = new TouchInputHandler(this, new InputEventSender(this, view));
        view.setCallback((screenWidth, screenHeight, inputTransform) -> {
            if (this.mInputHandler != null) {
                this.mInputHandler.handleInputTransformChanged(screenWidth, screenHeight, inputTransform);
            }
        });
        this.mInputHandler.reloadPreferences(prefs);
        view.reloadPreferences(prefs);
    }

    public void windowChanged(Surface surface) {
        lastSurface = surface;
        X11WindowBridge wb = windowBridge;
        if (wb != null) {
            surfaceExecutor.execute(() -> {
                wb.windowChanged(surface);
                if (surface != null) {
                    handler.post(() -> {
                        if (lorieView != null) lorieView.updateViewport();
                    });
                }
            });
            return;
        }
        CmdEntryPoint ep = activeEntryPoint;
        if (ep != null) {
            surfaceExecutor.execute(() -> {
                ep.windowChanged(surface);
                if (surface != null) {
                    handler.post(() -> {
                        if (lorieView != null) lorieView.updateViewport();
                    });
                }
            });
        }
    }

    public void cursorWindowChanged(Surface surface) {
        lastCursorSurface = surface;
        X11WindowBridge wb = windowBridge;
        if (wb != null) {
            surfaceExecutor.execute(() -> wb.cursorWindowChanged(surface));
            return;
        }
        CmdEntryPoint ep = activeEntryPoint;
        if (ep != null) {
            surfaceExecutor.execute(() -> ep.cursorWindowChanged(surface));
        }
    }

    public void resendSurface() {
        CmdEntryPoint ep = activeEntryPoint;
        if (ep == null) return;
        if (lorieView != null) {
            lorieView.sendSurface();
        } else {
            if (lastSurface != null && lastSurface.isValid()) ep.windowChanged(lastSurface);
            if (lastCursorSurface != null && lastCursorSurface.isValid()) ep.cursorWindowChanged(lastCursorSurface);
        }
    }

    public void setExternalKeyboardConnected(boolean connected) {}

    @SuppressWarnings("deprecation")
    public void getRealMetrics(DisplayMetrics metrics) {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm != null && wm.getDefaultDisplay() != null) {
            wm.getDefaultDisplay().getRealMetrics(metrics);
        } else {
            metrics.setTo(getResources().getDisplayMetrics());
        }
    }

    public void toggleKeyboardVisibility() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && lorieView != null) {
            imm.toggleSoftInput(0, 0);
        }
    }

    public void finish() {}

    public ComponentName getComponentName() {
        return new ComponentName(this, MainActivity.class);
    }

    public Rect getContentInsets() {
        return new Rect();
    }

    public String getTag() {
        return null;
    }

    public Window getWindow() {
        Context c = getBaseContext();
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return ((Activity) c).getWindow();
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    public boolean isInputDeviceConnected(int sources) {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice dev = InputDevice.getDevice(id);
            if (dev != null && (dev.getSources() & sources) == sources) return true;
        }
        return false;
    }

    public void toggleExtraKeys() {}

    public void showPreferences() {}

    public boolean handleKey(android.view.KeyEvent e) {
        return mInputHandler != null && mInputHandler.sendKeyEvent(e);
    }

    public boolean handleTouch(MotionEvent e) {
        return mInputHandler != null && mInputHandler.handleTouchEvent(lorieView, lorieView, e);
    }

    @SuppressWarnings("unused")
    private static native void nativeSetLaunchWindowingModeFreeform(Object options);
}
