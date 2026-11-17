package com.example.yink.amadeus;

import android.os.Build;
import android.os.Bundle;
import android.preference.EditTextPreference;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.text.InputType;

import androidx.annotation.RequiresApi;

/**
 * Created by Yink on 05.03.2017.
 */

@RequiresApi(api = Build.VERSION_CODES.HONEYCOMB)
public class SettingsFragment extends PreferenceFragment {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.preferences);

        EditTextPreference key = (EditTextPreference) findPreference(OpenAiKey.PREF);
        if (key == null) {
            return;
        }
        key.getEditText().setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        showKeyState(key, key.getText());
        key.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                showKeyState((EditTextPreference) preference, String.valueOf(newValue));
                return true;
            }
        });
    }

    private void showKeyState(EditTextPreference preference, String value) {
        boolean saved = value != null && value.trim().length() > 0;
        preference.setSummary(saved
                ? getString(R.string.pref_openai_key_set)
                : getString(R.string.pref_openai_key_desc));
    }
}
