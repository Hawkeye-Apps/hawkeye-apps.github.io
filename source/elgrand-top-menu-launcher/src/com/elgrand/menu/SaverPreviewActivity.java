package com.elgrand.menu;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;

/** "Test screensaver now": the same picture as the real screensaver; any press closes it. */
public class SaverPreviewActivity extends Activity {
    private SaverView view;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        view = new SaverView(this);
        setContentView(view);
    }
    @Override protected void onResume() { super.onResume(); Style.immersive(this); view.start(); }
    @Override protected void onPause() { view.stop(); super.onPause(); }
    @Override public boolean dispatchKeyEvent(KeyEvent e) { if (e.getAction() == KeyEvent.ACTION_UP) finish(); return true; }
    @Override public boolean dispatchTouchEvent(MotionEvent e) { if (e.getAction() == MotionEvent.ACTION_UP) finish(); return true; }
}
