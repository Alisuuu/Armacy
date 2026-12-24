package com.termux.x11;

import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import java.util.HashMap;

public class LoriePreferences {
    public static class Receiver {
        public static final String EXTRA_REQUEST = "request";
        public static Intent createIntent(Binder b) {
            return new Intent();
        }
    }

    public static class PrefsProto {
        public final HashMap<String, Preference> keys = new HashMap<>();

        public static class Preference {
            public ListPreference asList() {
                if (this instanceof ListPreference) return (ListPreference) this;
                return new ListPreference("none", "no action");
            }
        }

        public static class StringPreference extends Preference {
            private String value;
            public StringPreference(String key, String def) { this.value = def; }
            public String get() { return value; }
            public void put(String v) { this.value = v; }
        }

        public static class IntPreference extends Preference {
            private int value;
            public IntPreference(String key, int def) { this.value = def; }
            public int get() { return value; }
            public void put(int v) { this.value = v; }
        }

        public static class BooleanPreference extends Preference {
            private boolean value;
            public BooleanPreference(String key, boolean def) { this.value = def; }
            public boolean get() { return value; }
            public void put(boolean v) { this.value = v; }
        }

        public static class ListPreference extends Preference {
            private String value;
            public ListPreference(String key, String def) { this.value = def; }
            public String get() { return value; }
            public void put(String v) { this.value = v; }
        }

        public void attach(Context ctx, android.content.SharedPreferences prefs) {}
    }
}
