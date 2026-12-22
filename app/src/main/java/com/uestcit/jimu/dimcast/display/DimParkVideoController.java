package com.uestcit.jimu.dimcast.display;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import com.ecarx.log.LogUtils;
import java.io.File;

/**
 * Muted looping MP4 underlay controller strictly gated by {@link com.uestcit.jimu.dimcast.mode.DimSafetyGate}.
 * Immediately pauses and releases {@link MediaPlayer} whenever parked state is lost.
 */
public final class DimParkVideoController implements TextureView.SurfaceTextureListener {
    private static final String TAG = "DimParkVideo";

    public interface StateListener {
        void onVideoRenderingChanged(boolean rendering);
    }

    private final TextureView textureView;
    private final StateListener listener;

    private File videoFile;
    private boolean allowed;
    private boolean rendering;
    private Surface surface;
    private MediaPlayer player;
    private boolean prepared;
    private int videoW;
    private int videoH;

    public DimParkVideoController(Context context, StateListener listener) {
        this.textureView = new TextureView(context);
        this.textureView.setOpaque(true);
        this.textureView.setVisibility(View.GONE);
        this.textureView.setSurfaceTextureListener(this);
        this.listener = listener;
    }

    public TextureView getView() {
        return textureView;
    }

    public boolean isRendering() {
        return rendering;
    }

    public void setVideoFile(File file) {
        boolean same = (videoFile == null && file == null)
                || (videoFile != null && file != null && videoFile.getAbsolutePath().equals(file.getAbsolutePath()));
        if (same) return;
        releasePlayer();
        this.videoFile = file;
        syncState();
    }

    public void setAllowed(boolean allowed) {
        if (this.allowed == allowed) {
            return;
        }
        this.allowed = allowed;
        syncState();
    }

    public void releaseAll() {
        this.allowed = false;
        releasePlayer();
        textureView.setVisibility(View.GONE);
        setRendering(false);
    }

    private void syncState() {
        if (!allowed || videoFile == null || !videoFile.isFile()) {
            releasePlayer();
            textureView.setVisibility(View.GONE);
            setRendering(false);
            return;
        }
        textureView.setVisibility(View.VISIBLE);
        if (surface != null && player == null) {
            preparePlayer();
        } else if (player != null && prepared) {
            try {
                if (!player.isPlaying()) {
                    player.start();
                    setRendering(true);
                }
            } catch (Throwable t) {
                LogUtils.w(TAG, "resume park video failed: " + t.getMessage());
                releasePlayer();
            }
        }
    }

    private void preparePlayer() {
        if (surface == null || videoFile == null || !videoFile.isFile()) {
            return;
        }
        releasePlayer();
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(videoFile.getAbsolutePath());
            mp.setSurface(surface);
            mp.setVolume(0f, 0f);
            mp.setLooping(true);
            mp.setOnVideoSizeChangedListener((p, w, h) -> {
                videoW = w;
                videoH = h;
                applyCenterCropMatrix();
            });
            mp.setOnPreparedListener(p -> {
                if (p != player || !allowed) {
                    releasePlayer();
                    return;
                }
                prepared = true;
                videoW = p.getVideoWidth();
                videoH = p.getVideoHeight();
                applyCenterCropMatrix();
                try {
                    p.start();
                    setRendering(true);
                    LogUtils.i(TAG, "Park video started: " + videoFile.getName() + " " + videoW + "x" + videoH);
                } catch (Throwable t) {
                    LogUtils.w(TAG, "start park video failed: " + t.getMessage());
                    releasePlayer();
                }
            });
            mp.setOnErrorListener((p, what, extra) -> {
                LogUtils.w(TAG, "MediaPlayer error what=" + what + " extra=" + extra);
                releasePlayer();
                textureView.setVisibility(View.GONE);
                return true;
            });
            this.player = mp;
            mp.prepareAsync();
        } catch (Throwable t) {
            LogUtils.w(TAG, "prepare park video failed: " + t.getMessage());
            releasePlayer();
            textureView.setVisibility(View.GONE);
        }
    }

    private void releasePlayer() {
        prepared = false;
        MediaPlayer mp = this.player;
        this.player = null;
        if (mp != null) {
            try {
                if (mp.isPlaying()) mp.stop();
            } catch (Throwable ignored) {
            }
            try {
                mp.reset();
            } catch (Throwable ignored) {
            }
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
            LogUtils.i(TAG, "Park video released");
        }
        setRendering(false);
    }

    private void applyCenterCropMatrix() {
        int vw = textureView.getWidth();
        int vh = textureView.getHeight();
        if (vw <= 0 || vh <= 0 || videoW <= 0 || videoH <= 0) return;
        float scaleX = (float) vw / videoW;
        float scaleY = (float) vh / videoH;
        float scale = Math.max(scaleX, scaleY);
        float scaledW = videoW * scale;
        float scaledH = videoH * scale;
        float dx = (vw - scaledW) * 0.5f;
        float dy = (vh - scaledH) * 0.5f;
        Matrix m = new Matrix();
        m.setScale(scaledW / vw, scaledH / vh);
        m.postTranslate(dx, dy);
        textureView.setTransform(m);
    }

    private void setRendering(boolean next) {
        if (this.rendering != next) {
            this.rendering = next;
            if (listener != null) {
                listener.onVideoRenderingChanged(next);
            }
        }
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        if (surface != null) {
            surface.release();
        }
        surface = new Surface(st);
        if (allowed && videoFile != null && videoFile.isFile()) {
            preparePlayer();
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
        applyCenterCropMatrix();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        releasePlayer();
        if (surface != null) {
            surface.release();
            surface = null;
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
    }
}
