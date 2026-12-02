package dev.bilal.headunit;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.Toast;

/** Full-screen surface the unit's own service draws the phone's picture into; touches go back the same way. */
public class ScreenActivity extends Activity implements SurfaceHolder.Callback, View.OnTouchListener {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Prefs.enabled(this)) try { startForegroundService(new Intent(this, CoreService.class)); } catch (Exception e) { }
        SurfaceView v = new SurfaceView(this);
        v.getHolder().addCallback(this);
        v.setOnTouchListener(this);
        setContentView(v);
    }

    @Override protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        if (!Link.available()) { Toast.makeText(this, "This unit does not support it", Toast.LENGTH_LONG).show(); finish(); return; }
        if (!Link.phoneConnected()) { Toast.makeText(this, "Plug in your iPhone", Toast.LENGTH_LONG).show(); return; }
        Link.requestPhoneScreen();
    }

    @Override public void surfaceCreated(SurfaceHolder h) { Link.startVideo(h.getSurface()); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int ht) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { Link.stopVideo(); }

    @Override public boolean onTouch(View v, MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_POINTER_DOWN || a == MotionEvent.ACTION_POINTER_UP) return true;   // one finger only
        Link.touch(a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL, (int) e.getX(), (int) e.getY());
        return true;
    }
}
