package com.elgrand.menu;

import android.service.dreams.DreamService;

/** Android's own screensaver ("Daydream"): choose "Elgrand Top Menu Launcher" in the box's screensaver setting.
 *  Any button press or touch ends it and returns to whatever app was open. */
public class ScreenSaver extends DreamService {
    private SaverView view;

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);    // any input wakes it
        setFullscreen(true);
        setScreenBright(true);
        view = new SaverView(this);
        setContentView(view);
    }

    @Override public void onDreamingStarted() { super.onDreamingStarted(); if (view != null) view.start(); }
    @Override public void onDreamingStopped() { if (view != null) view.stop(); super.onDreamingStopped(); }
    @Override public void onDetachedFromWindow() { if (view != null) view.stop(); super.onDetachedFromWindow(); }
}
