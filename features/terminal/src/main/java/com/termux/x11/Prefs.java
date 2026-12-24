package com.termux.x11;

public class Prefs extends LoriePreferences.PrefsProto {
    public final ListPreference displayResolutionMode = new ListPreference("displayResolutionMode", "scaled");
    public final IntPreference displayScale = new IntPreference("displayScale", 150);
    public final ListPreference displayResolutionExact = new ListPreference("displayResolutionExact", "1280x720");
    public final StringPreference displayResolutionCustom = new StringPreference("displayResolutionCustom", "1280x720");
    public final BooleanPreference adjustResolution = new BooleanPreference("adjustResolution", true);
    public final BooleanPreference displayStretch = new BooleanPreference("displayStretch", false);
    public final ListPreference displayFilteringMode = new ListPreference("displayFilteringMode", "linear");
    public final BooleanPreference zoomFollowsCursor = new BooleanPreference("zoomFollowsCursor", false);
    public final BooleanPreference hardwareKbdScancodesWorkaround = new BooleanPreference("hardwareKbdScancodesWorkaround", false);
    public final BooleanPreference clipboardEnable = new BooleanPreference("clipboardEnable", true);
    public final BooleanPreference enforceCharBasedInput = new BooleanPreference("enforceCharBasedInput", false);
    public final BooleanPreference fullscreen = new BooleanPreference("fullscreen", false);

    public final ListPreference touchMode = new ListPreference("touchMode", "2"); // 2 = direct touch
    public final BooleanPreference tapToMove = new BooleanPreference("tapToMove", false);
    public final BooleanPreference invertScrolling = new BooleanPreference("invertScrolling", false);
    public final BooleanPreference preferScancodes = new BooleanPreference("preferScancodes", false);
    public final BooleanPreference pointerCapture = new BooleanPreference("pointerCapture", false);
    public final BooleanPreference scaleTouchpad = new BooleanPreference("scaleTouchpad", true);
    public final IntPreference capturedPointerSpeedFactor = new IntPreference("capturedPointerSpeedFactor", 100);
    public final BooleanPreference dexMetaKeyCapture = new BooleanPreference("dexMetaKeyCapture", false);
    public final BooleanPreference stylusIsMouse = new BooleanPreference("stylusIsMouse", false);
    public final BooleanPreference stylusButtonContactModifierMode = new BooleanPreference("stylusButtonContactModifierMode", false);
    public final BooleanPreference pauseKeyInterceptingWithEsc = new BooleanPreference("pauseKeyInterceptingWithEsc", false);
    public final ListPreference transformCapturedPointer = new ListPreference("transformCapturedPointer", "no");
    public final BooleanPreference ignoreGamepadEvents = new BooleanPreference("ignoreGamepadEvents", false);
}
