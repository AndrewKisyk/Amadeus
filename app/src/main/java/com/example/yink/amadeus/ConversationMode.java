package com.example.yink.amadeus;

import android.content.Context;
import android.preference.PreferenceManager;

final class ConversationMode {

    static final String KEY = "conversation_mode";
    static final String STANDARD = "standard";
    static final String GPT_LIVE = "gpt_live";

    private ConversationMode() {
    }

    static boolean isGptLive(Context context) {
        String mode = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(KEY, STANDARD);
        return GPT_LIVE.equals(mode);
    }
}
