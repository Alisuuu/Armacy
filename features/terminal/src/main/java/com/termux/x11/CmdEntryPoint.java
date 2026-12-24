package com.termux.x11;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.Surface;
import androidx.annotation.Keep;
import dalvik.annotation.optimization.CriticalNative;

@Keep
@SuppressLint("StaticFieldLeak")
public class CmdEntryPoint {
    public static final String ACTION_START = "com.termux.x11.CmdEntryPoint.ACTION_START";
    public static final String EXTRA_DOCUMENT_TAG = "document_tag";
    static final Handler handler = new Handler(Looper.getMainLooper());
    public static Context ctx;

    public CmdEntryPoint() {}

    void setDocumentTag(String tag) {}

    private void sendBroadcast() {}

    private void sendBroadcastDelayed() {}

    public native boolean start(String[] args);
    public native void windowChanged(Surface surface);
    public native void cursorWindowChanged(Surface surface);
    public native ParcelFileDescriptor getXConnection();
    public native ParcelFileDescriptor getLogcatOutput();
    public native void reportFatalError(String message);
    public boolean isProbing() { return false; }
    public void probeDrawn(int pixel) {}
    @CriticalNative private static native boolean connected();

    static {
        System.loadLibrary("Xlorie");
    }
}
