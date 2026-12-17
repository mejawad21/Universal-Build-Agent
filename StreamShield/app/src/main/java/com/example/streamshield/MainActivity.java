package com.example.streamshield;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Rational;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final String HOME = "https://m.youtube.com/";
    private FrameLayout root;
    private WebView web;
    private LinearLayout toolbar;
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    private boolean wasPlaying;
    private boolean pipActive;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable playbackCheck = new Runnable() {
        @Override public void run() {
            if (web == null || isFinishing()) return;
            web.evaluateJavascript("(function(){var v=document.querySelector('video');return !!(v&&!v.paused&&!v.ended);})()", result -> {
                wasPlaying = "true".equals(result);
                updatePipParams(wasPlaying);
                if (pipActive && wasPlaying && web != null) {
                    web.evaluateJavascript("(function(){var v=document.querySelector('video');if(v&&v.paused&&!v.ended){v.play().catch(function(){});}})()", null);
                }
            });
            handler.postDelayed(this, 1200);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.BLACK);

        toolbar = new LinearLayout(this);
        toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        toolbar.setBackgroundColor(Color.DKGRAY);

        Button back = new Button(this);
        back.setText("‹");
        toolbar.addView(back, new LinearLayout.LayoutParams(0, dp(48), 1));

        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(Color.LTGRAY);
        search.setHint("Search YouTube");
        toolbar.addView(search, new LinearLayout.LayoutParams(0, dp(48), 5));

        Button go = new Button(this);
        go.setText("Go");
        toolbar.addView(go, new LinearLayout.LayoutParams(0, dp(48), 1));

        Button pip = new Button(this);
        pip.setText("PiP");
        pip.setContentDescription("Enter picture in picture");
        toolbar.addView(pip, new LinearLayout.LayoutParams(0, dp(48), 1));

        page.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(48)));

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                applyPlayerLayout();
                handler.removeCallbacks(playbackCheck);
                handler.post(playbackCheck);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (fullscreenView != null) { cb.onCustomViewHidden(); return; }
                fullscreenView = view;
                fullscreenCallback = cb;
                toolbar.setVisibility(View.GONE);
                web.setVisibility(View.GONE);
                root.addView(view, new FrameLayout.LayoutParams(-1, -1));
            }

            @Override public void onHideCustomView() {
                if (fullscreenView == null) return;
                root.removeView(fullscreenView);
                fullscreenView = null;
                toolbar.setVisibility(pipActive ? View.GONE : View.VISIBLE);
                web.setVisibility(View.VISIBLE);
                if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
                fullscreenCallback = null;
            }
        });

        page.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        back.setOnClickListener(v -> { if (web.canGoBack()) web.goBack(); });
        go.setOnClickListener(v -> {
            String q = search.getText().toString().trim();
            if (q.isEmpty()) return;
            if (q.startsWith("https://") || q.startsWith("http://")) web.loadUrl(q);
            else web.loadUrl("https://m.youtube.com/results?search_query=" + android.net.Uri.encode(q));
        });
        pip.setOnClickListener(v -> requestPip());

        if (state == null) web.loadUrl(HOME);
        else web.restoreState(state);
    }

    private int dp(int size) {
        return (int)(size * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void applyPlayerLayout() {
        // Keep YouTube in its native WebView layout. Forcing the player container
        // over the full page can cover the interface with a black layer.
    }

    private void updatePipParams(boolean playing) {
        if (Build.VERSION.SDK_INT < 26 || isFinishing()) return;
        try {
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(16, 9));
            if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(playing);
            setPictureInPictureParams(builder.build());
        } catch (Exception ignored) { }
    }

    private void requestPip() {
        if (Build.VERSION.SDK_INT < 26 ||
            !getPackageManager().hasSystemFeature("android.software.picture_in_picture")) {
            Toast.makeText(this, "Picture-in-Picture is not supported on this device", Toast.LENGTH_LONG).show();
            return;
        }
        if (web == null) return;
        web.evaluateJavascript("(function(){var v=document.querySelector('video');return v?(v.paused?'paused':'playing'):'none';})()", result -> {
            if ("\"none\"".equals(result) || "null".equals(result)) {
                Toast.makeText(this, "Start a video before using PiP", Toast.LENGTH_SHORT).show();
                return;
            }
            wasPlaying = "\"playing\"".equals(result);
            updatePipParams(wasPlaying);
            try {
                PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(16, 9));
                if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(wasPlaying);
                if (!enterPictureInPictureMode(builder.build())) {
                    Toast.makeText(this, "Android could not open Picture-in-Picture", Toast.LENGTH_LONG).show();
                }
            } catch (Exception ex) {
                Toast.makeText(this, "Please enable Picture-in-Picture for StreamShield in Android settings", Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= 26 && Build.VERSION.SDK_INT < 31 && wasPlaying && !pipActive) {
            try {
                enterPictureInPictureMode(new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(16, 9)).build());
            } catch (Exception ignored) { }
        }
    }

    @Override public void onPictureInPictureModeChanged(boolean enabled, Configuration config) {
        super.onPictureInPictureModeChanged(enabled, config);
        pipActive = enabled;
        if (toolbar != null) toolbar.setVisibility(enabled ? View.GONE : View.VISIBLE);
        if (!enabled) applyPlayerLayout();
    }

    @Override protected void onPause() {
        super.onPause();
        // Do not pause or destroy the WebView when Android moves the activity into PiP.
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
        handler.removeCallbacks(playbackCheck);
        handler.post(playbackCheck);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if (web != null) web.saveState(out);
        super.onSaveInstanceState(out);
    }

    @Override public void onBackPressed() {
        if (fullscreenView != null) {
            root.removeView(fullscreenView);
            fullscreenView = null;
            toolbar.setVisibility(View.VISIBLE);
            web.setVisibility(View.VISIBLE);
            if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
            fullscreenCallback = null;
        } else if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(playbackCheck);
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
