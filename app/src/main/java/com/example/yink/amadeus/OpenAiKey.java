package com.example.yink.amadeus;

import android.content.Context;
import android.preference.PreferenceManager;

final class OpenAiKey {

    static final String PREF = "openai_api_key";

    private OpenAiKey() {
    }

    static String get(Context context) {
        String value = PreferenceManager.getDefaultSharedPreferences(context).getString(PREF, "");
        if (value == null) {
            return "";
        }
        return value.trim();
    }
}
