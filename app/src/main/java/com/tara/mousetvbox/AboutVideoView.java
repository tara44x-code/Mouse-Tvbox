package com.tara.mousetvbox;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.net.Uri;
import android.util.AttributeSet;
import android.view.Surface;
import android.view.TextureView;

/**
 * The developer's video in "About": plays on a loop, muted; tap to turn the sound on/off.
 * Uses a TextureView so it scrolls smoothly inside the settings page.
 */
public class AboutVideoView extends TextureView implements TextureView.SurfaceTextureListener {

    private MediaPlayer player;
    private Surface surface;
    private boolean muted = true;
    private boolean wantPlaying = true;
    private float aspect = 9f / 16f;     // width / height, updated from the video

    public AboutVideoView(Context c) { this(c, null); }

    public AboutVideoView(Context c, AttributeSet a) {
        super(c, a);
        setSurfaceTextureListener(this);
        setFocusable(true);
        setClickable(true);
        setOnClickListener(v -> toggleSound());
    }

    public boolean isMuted() { return muted; }

    public void toggleSound() {
        muted = !muted;
        if (player != null) {
            float v = muted ? 0f : 1f;
            try { player.setVolume(v, v); } catch (RuntimeException ignored) { }
        }
    }

    public void pause() {
        wantPlaying = false;
        if (player != null) try { player.pause(); } catch (RuntimeException ignored) { }
    }

    public void resume() {
        wantPlaying = true;
        if (player != null) try { player.start(); } catch (RuntimeException ignored) { }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        if (MeasureSpec.getMode(hSpec) == MeasureSpec.UNSPECIFIED || h == 0) h = Math.round(w / aspect);
        // fit inside w x h keeping the video's shape
        if (w / (float) h > aspect) w = Math.round(h * aspect);
        else h = Math.round(w / aspect);
        setMeasuredDimension(w, h);
    }

    private void start(SurfaceTexture st) {
        release();
        surface = new Surface(st);
        MediaPlayer mp = new MediaPlayer();
        player = mp;
        try {
            mp.setDataSource(getContext(), Uri.parse("android.resource://" + getContext().getPackageName() + "/" + R.raw.about_video));
            mp.setSurface(surface);
            mp.setLooping(true);
            float v = muted ? 0f : 1f;
            mp.setVolume(v, v);
            mp.setOnVideoSizeChangedListener((p, vw, vh) -> {
                if (vw > 0 && vh > 0) {
                    float a = vw / (float) vh;
                    if (Math.abs(a - aspect) > 0.01f) {
                        aspect = a;
                        requestLayout();
                    }
                }
            });
            mp.setOnPreparedListener(p -> {
                if (wantPlaying) p.start();
            });
            mp.setOnErrorListener((p, what, extra) -> true);
            mp.prepareAsync();
        } catch (Exception e) {
            release();
        }
    }

    private void release() {
        if (player != null) {
            try { player.release(); } catch (RuntimeException ignored) { }
            player = null;
        }
        if (surface != null) {
            surface.release();
            surface = null;
        }
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) { start(st); }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        release();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) { }
}
