package com.elgrand.menu;

import android.os.Bundle;

/** Opened by the box's screensaver setting (the cog next to our screensaver): our SCREENSAVER page. */
public class SaverSettingsActivity extends SettingsActivity {
    @Override protected void onCreate(Bundle b) {
        getIntent().putExtra(EXTRA_PAGE, P_SAVER);
        super.onCreate(b);
    }
}
