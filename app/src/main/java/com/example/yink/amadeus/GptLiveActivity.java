package com.example.yink.amadeus;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.live2d.demo.minimum.GLRendererMinimum;
import com.live2d.demo.minimum.LAppMinimumDelegate;

/**
 * The GPT Live call. The classic canned replies stay in {@link MainActivity}.
 */
public class GptLiveActivity extends AppCompatActivity {

    private static final int REQUEST_PERMISSION_RECORD_AUDIO = 11303;

    private GLSurfaceView glSurfaceView;
    private final KurisuParallax parallax = new KurisuParallax();
    private boolean leaving;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        glSurfaceView = new GLSurfaceView(this);
        glSurfaceView.setEGLContextClientVersion(2);
        glSurfaceView.setRenderer(new GLRendererMinimum());
        glSurfaceView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        glSurfaceView.setPreserveEGLContextOnPause(true);

        FrameLayout stage = (FrameLayout) findViewById(R.id.kurisu_stage);
        stage.addView(glSurfaceView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        View kurisu = new View(this);
        stage.addView(kurisu, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        if (!settings.getBoolean("show_subtitles", false)) {
            ImageView subtitlesBackground = (ImageView) findViewById(R.id.imageView_subtitles);
            subtitlesBackground.setVisibility(View.INVISIBLE);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    REQUEST_PERMISSION_RECORD_AUDIO);
        }

        kurisu.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                final float pointX = event.getX();
                final float pointY = event.getY();
                final int action = event.getActionMasked();
                glSurfaceView.queueEvent(new Runnable() {
                    @Override
                    public void run() {
                        switch (action) {
                            case MotionEvent.ACTION_DOWN:
                                LAppMinimumDelegate.getInstance().onTouchBegan(pointX, pointY);
                                break;
                            case MotionEvent.ACTION_MOVE:
                                LAppMinimumDelegate.getInstance().onTouchMoved(pointX, pointY);
                                break;
                            case MotionEvent.ACTION_UP:
                            case MotionEvent.ACTION_CANCEL:
                                LAppMinimumDelegate.getInstance().onTouchEnd(pointX, pointY);
                                break;
                        }
                    }
                });
                return false;
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                leaveToHome();
            }
        });

        kurisu.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (!micAllowed()) {
                    return;
                }
                if (GptLive.isOpen()) {
                    GptLive.stop();
                } else {
                    GptLive.start(GptLiveActivity.this);
                }
            }
        });
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LangContext.wrap(newBase));
    }

    @Override
    protected void onStart() {
        super.onStart();
        LAppMinimumDelegate.getInstance().onStart(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (glSurfaceView != null) {
            glSurfaceView.onResume();
        }
        parallax.start(this);
        if (!leaving && !isFinishing() && micAllowed() && !GptLive.isOpen()) {
            GptLive.start(this);
        }
    }

    @Override
    protected void onPause() {
        if (glSurfaceView != null) {
            glSurfaceView.onPause();
        }
        parallax.stop();
        GptLive.stop();
        super.onPause();
    }

    private void leaveToHome() {
        if (leaving) {
            return;
        }
        leaving = true;
        GptLive.stop();
        Intent home = new Intent(this, LaunchActivity.class);
        home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(home);
        finish();
    }

    @Override
    protected void onStop() {
        LAppMinimumDelegate.getInstance().onStop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        LAppMinimumDelegate.getInstance().onDestroy();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMISSION_RECORD_AUDIO
                && !leaving
                && !isFinishing()
                && micAllowed()
                && !GptLive.isOpen()) {
            GptLive.start(this);
        }
    }

    private boolean micAllowed() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }
}
