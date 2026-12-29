package com.uestcit.jimu.dimcast.display;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.mode.DimMode;
import com.uestcit.jimu.dimcast.mode.DimSafetyGate;
import com.uestcit.jimu.dimcast.theme.DimGeometryModel;
import com.uestcit.jimu.dimcast.theme.DimTemplateBinder;
import com.uestcit.jimu.dimcast.theme.DimThemeModel;
import com.uestcit.jimu.dimcast.theme.DimThemePackageReader;
import com.uestcit.jimu.dimcast.theme.DimThemeParser;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import com.uestcit.jimu.dimcast.bridge.DimVehicleObserver;

/**
 * Native Canvas renderer for declarative {@code dim-theme/v1} scenes.
 * Reused across {@code THEME} (full 1920x720 OPAQUE) and {@code MAP_OVERLAY} (tight TRANSLUCENT window).
 */
public final class DimSceneView extends View {
    private static final class CachedZonePath {
        final String id;
        final String name;
        final RectF bbox;
        final Path path;

        CachedZonePath(String id, String name, RectF bbox, Path path) {
            this.id = id;
            this.name = name;
            this.bbox = bbox;
            this.path = path;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tempRect = new RectF();
    private final Rect tempSrcRect = new Rect();
    private final Path clipPath = new Path();

    private DimMode effectiveMode = DimMode.OFF;
    private int windowOffsetX;
    private int windowOffsetY;
    private DimThemePackageReader.LoadedPackage themePkg;
    private DimDataSnapshot snapshot;
    private Bitmap coverArt;

    private final Map<String, Bitmap> bitmapCache = new HashMap<>();
    private final Map<String, Path> pathCache = new HashMap<>();
    private final Map<String, Typeface> typefaceCache = new HashMap<>();
    private Path outlinePath;
    private final List<CachedZonePath> zonePaths = new ArrayList<>();
    private Bitmap lastBlurSource;
    private Bitmap cachedBlurBitmap;
    private String lastArrowSvgRaw = "";
    private List<Path> cachedArrowPaths = new ArrayList<>();
    private static final Pattern SVG_PATH_D_PATTERN = Pattern.compile("\\bd\\s*=\\s*\"([^\"]+)\"|\\bd\\s*=\\s*'([^']+)'");

    private final List<ResolvedMapHole> mapHolesReusable = new ArrayList<>();
    private LinearGradient cachedBgGradient;
    private int cachedGradW = -1, cachedGradH = -1, cachedGradTop, cachedGradBot;
    private float coverAngleDeg;
    private long lastDrawMs;
    private boolean videoUnderlayActive;

    // Overspeed curved edge red-glow renderer state (cached offscreen Gaussian halo, zero per-frame allocations)
    private static final long OVERSPEED_ENTER_MS = 250L;
    private static final long OVERSPEED_EXIT_MS = 300L;
    private static final int OVERSPEED_HALO_SCALE = 4; // 480x180 ARGB_8888 (~345 KB) upscaled with bilinear filtering
    private final Paint overspeedFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap osHaloMildBitmap;
    private Bitmap osHaloSevereBitmap;
    private int osHaloW = -1, osHaloH = -1, osHaloWidthPct = -1;
    private String osHaloColorStyle = "";
    private String osHaloEdgeScope = "";
    private int osLastLevel;
    private boolean osLastNightSim;
    private long osEnterElapsedMs;
    private long osExitElapsedMs;

    public DimSceneView(Context context) {
        super(context);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        overspeedFillPaint.setStyle(Paint.Style.FILL);
        loadGeometry(context);
    }

    private void loadGeometry(Context context) {
        try (InputStream is = context.getAssets().open("dim-geometry.json");
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int r;
            while ((r = is.read(buf)) != -1) {
                baos.write(buf, 0, r);
            }
            if (baos.size() <= 0) return;
            String json = new String(baos.toByteArray(), StandardCharsets.UTF_8);
            DimGeometryModel model = DimGeometryModel.parse(json);
            if (!model.visibleOutlinePath.isEmpty()) {
                outlinePath = SvgPathParser.parse(model.visibleOutlinePath);
            }
            for (DimGeometryModel.Zone z : model.zones) {
                Path p = !z.svgPath.isEmpty() ? SvgPathParser.parse(z.svgPath) : null;
                zonePaths.add(new CachedZonePath(
                        z.id, z.name, new RectF(z.x, z.y, z.x + z.w, z.y + z.h), p));
            }
        } catch (Throwable ignored) {
        }
    }

    public void setThemePackage(DimThemePackageReader.LoadedPackage pkg) {
        recycleBitmaps();
        pathCache.clear();
        typefaceCache.clear();
        this.themePkg = pkg;
        invalidate();
    }

    public void setRenderState(DimMode mode, int winX, int winY, DimDataSnapshot snap, Bitmap cover) {
        boolean overspeedAnimating = (snap != null && snap.overspeedAlertLevel > 0)
                || osExitElapsedMs > 0L
                || osLastLevel > 0;
        if (!overspeedAnimating
                && this.effectiveMode == mode
                && this.windowOffsetX == winX
                && this.windowOffsetY == winY
                && this.snapshot == snap
                && this.coverArt == cover) {
            return;
        }
        this.effectiveMode = mode;
        this.windowOffsetX = winX;
        this.windowOffsetY = winY;
        this.snapshot = snap;
        this.coverArt = cover;
        invalidate();
    }

    public void releaseBitmaps() {
        recycleBitmaps();
    }

    public void resetOverspeedAnimation() {
        osLastLevel = 0;
        osLastNightSim = false;
        osEnterElapsedMs = 0L;
        osExitElapsedMs = 0L;
    }

    public void setVideoUnderlayActive(boolean active) {
        if (this.videoUnderlayActive != active) {
            this.videoUnderlayActive = active;
            invalidate();
        }
    }

    private void recycleBitmaps() {
        for (Bitmap b : bitmapCache.values()) {
            if (b != null && !b.isRecycled()) {
                b.recycle();
            }
        }
        bitmapCache.clear();
        if (cachedBlurBitmap != null && !cachedBlurBitmap.isRecycled()) {
            cachedBlurBitmap.recycle();
        }
        cachedBlurBitmap = null;
        lastBlurSource = null;
        recycleOverspeedHalos();
    }

    private void recycleOverspeedHalos() {
        if (osHaloMildBitmap != null && !osHaloMildBitmap.isRecycled()) {
            osHaloMildBitmap.recycle();
        }
        if (osHaloSevereBitmap != null && !osHaloSevereBitmap.isRecycled()) {
            osHaloSevereBitmap.recycle();
        }
        osHaloMildBitmap = null;
        osHaloSevereBitmap = null;
        osHaloW = -1;
        osHaloH = -1;
        osHaloWidthPct = -1;
        osHaloColorStyle = "";
        osHaloEdgeScope = "";
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (snapshot == null || effectiveMode == DimMode.OFF) {
            return;
        }
        if (effectiveMode == DimMode.MAP_ONLY) {
            int cw = (themePkg != null && themePkg.model != null && themePkg.model.width > 0)
                    ? themePkg.model.width : (getWidth() > 0 ? getWidth() : 1920);
            int ch = (themePkg != null && themePkg.model != null && themePkg.model.height > 0)
                    ? themePkg.model.height : (getHeight() > 0 ? getHeight() : 720);
            canvas.save();
            canvas.translate(-windowOffsetX, -windowOffsetY);
            drawOverspeedAlertOverlay(canvas, cw, ch);
            canvas.restore();
            return;
        }
        if (themePkg == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (lastDrawMs > 0L && snapshot.playing && DimSafetyGate.isAmbientAnimationAllowed(snapshot)) {
            long dt = Math.min(200L, Math.max(0L, now - lastDrawMs));
            coverAngleDeg = (coverAngleDeg + dt * 0.036f) % 360f;
        }
        lastDrawMs = now;

        DimThemeModel model = themePkg.model;
        canvas.save();
        if (effectiveMode == DimMode.MAP_OVERLAY) {
            canvas.translate(-windowOffsetX, -windowOffsetY);
            if (model.hasActiveOverlayViewport()) {
                if (snapshot.amapPresenting) {
                    DimThemeModel.ViewportSpec vp = model.mapOverlayViewport;
                    canvas.save();
                    tempRect.set(vp.x, vp.y, vp.x + vp.w, vp.y + vp.h);
                    if (vp.borderRadius > 0f) {
                        clipPath.reset();
                        clipPath.addRoundRect(tempRect, vp.borderRadius, vp.borderRadius, Path.Direction.CW);
                        canvas.clipOutPath(clipPath);
                    } else {
                        canvas.clipOutRect(tempRect);
                    }
                    canvas.drawColor(Color.BLACK);
                    canvas.restore();
                    if (vp.dimScrim > 0.005f) {
                        paint.setShader(null);
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(Color.argb(Math.round(vp.dimScrim * 255f), 0, 0, 0));
                        if (vp.borderRadius > 0f) {
                            canvas.drawRoundRect(tempRect, vp.borderRadius, vp.borderRadius, paint);
                        } else {
                            canvas.drawRect(tempRect, paint);
                        }
                        paint.setAlpha(255);
                    }
                } else {
                    drawThemeBackground(canvas, model);
                    if (snapshot.nightMode && snapshot.nightDimFactor < 0.99f) {
                        int dimAlpha = Math.round((1f - snapshot.nightDimFactor) * 190f);
                        paint.setShader(null);
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(Color.argb(dimAlpha, 0, 0, 0));
                        canvas.drawRect(0, 0, model.width, model.height, paint);
                        paint.setAlpha(255);
                    }
                }
            }
            drawLayers(canvas, model, model.mapOverlayLayers, 0, 0, true, true, 1f);
            drawOverspeedAlertOverlay(canvas, model.width, model.height);
            if (snapshot.showDebugHud) {
                canvas.save();
                canvas.translate(windowOffsetX, windowOffsetY);
                drawDebugHudOverlay(canvas, model);
                canvas.restore();
            }
        } else if (effectiveMode == DimMode.THEME) {
            if (videoUnderlayActive) {
                // Leave FrameLayout's TextureView underlay visible underneath without punching a hole
                drawVideoScrim(canvas, model);
            } else {
                mapHolesReusable.clear();
                collectActiveMapHoles(model.themeLayers, 0, 0, true, mapHolesReusable);
                boolean clipMapHoles = snapshot.amapPresenting && !mapHolesReusable.isEmpty();
                if (clipMapHoles) {
                    canvas.save();
                    for (ResolvedMapHole hole : mapHolesReusable) {
                        if (hole.radius > 0f) {
                            tempRect.set(hole.x, hole.y, hole.x + hole.w, hole.y + hole.h);
                            clipPath.reset();
                            clipPath.addRoundRect(tempRect, hole.radius, hole.radius, Path.Direction.CW);
                            canvas.clipOutPath(clipPath);
                        } else {
                            canvas.clipOutRect(hole.x, hole.y, hole.x + hole.w, hole.y + hole.h);
                        }
                    }
                    canvas.drawColor(Color.BLACK);
                    drawThemeBackground(canvas, model);
                    canvas.restore();
                } else {
                    canvas.drawColor(Color.BLACK);
                    drawThemeBackground(canvas, model);
                }
            }
            drawLayers(canvas, model, model.themeLayers, 0, 0, false, true, 1f);
            if (snapshot.nightMode && snapshot.nightDimFactor < 0.99f) {
                int dimAlpha = Math.round((1f - snapshot.nightDimFactor) * 190f);
                paint.setShader(null);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(dimAlpha, 0, 0, 0));
                canvas.drawRect(0, 0, model.width, model.height, paint);
                paint.setAlpha(255);
            }
            drawOverspeedAlertOverlay(canvas, model.width, model.height);
            if (snapshot.showCalibrator) {
                drawCalibratorOverlay(canvas);
            }
            if (snapshot.showDebugHud) {
                drawDebugHudOverlay(canvas, model);
            }
        }
        canvas.restore();
    }

    /**
     * Pure-Java pulse factor helper (unit-tested):
     * {@code pulseSpeedPct == 0} yields steady non-flashing intensity ({@code 0.85f});
     * otherwise modulates a smooth cosine breathing wave scaled by {@code pulseSpeedPct}.
     */
    public static float computeOverspeedPulse(boolean severe, int pulseSpeedPct, long elapsedPhaseMs) {
        if (pulseSpeedPct <= 0) {
            return 0.85f;
        }
        int clampedSpeed = Math.max(50, Math.min(180, pulseSpeedPct));
        long basePeriod = severe ? 1150L : 2000L;
        long periodMs = Math.max(400L, Math.round(basePeriod * (100.0 / clampedSpeed)));
        long phase = Math.max(0L, elapsedPhaseMs) % periodMs;
        double rad = (2.0 * Math.PI * phase) / (double) periodMs;
        float wave = (float) (0.5 - 0.5 * Math.cos(rad));
        return severe ? (0.45f + 0.55f * wave) : (0.36f + 0.64f * wave);
    }

    /**
     * Renders pure curved-edge breathing red glow aligned to the physical 12.3" Lynk & Co cluster
     * visible outline ({@code dim-geometry.json}), keeping the center navigation area 100% unobstructed.
     * Supports tunable width, intensity, breathing speed (including 0% steady), night intensity,
     * color style (classic crimson vs. amber/red tiered), and edge scope (full curve vs. side wings).
     */
    private void drawOverspeedAlertOverlay(Canvas canvas, int w, int h) {
        if (snapshot == null || w <= 0 || h <= 0) {
            return;
        }
        if (effectiveMode == DimMode.THEME && !snapshot.overspeedAllowInTheme) {
            resetOverspeedAnimation();
            return;
        }
        long now = snapshot.nowElapsedMs > 0L
                ? snapshot.nowElapsedMs
                : android.os.SystemClock.elapsedRealtime();
        int curLevel = snapshot.overspeedAlertLevel;
        if (curLevel > 0) {
            if (osEnterElapsedMs == 0L || osExitElapsedMs > 0L) {
                osEnterElapsedMs = now;
            }
            osExitElapsedMs = 0L;
            osLastLevel = curLevel;
            osLastNightSim = snapshot.overspeedPreviewActive && snapshot.overspeedPreviewNightSim;
        } else {
            if (osLastLevel <= 0) {
                osEnterElapsedMs = 0L;
                osExitElapsedMs = 0L;
                osLastNightSim = false;
                return;
            }
            if (osExitElapsedMs == 0L) {
                osExitElapsedMs = now;
            }
            if (now - osExitElapsedMs >= OVERSPEED_EXIT_MS) {
                osLastLevel = 0;
                osLastNightSim = false;
                osEnterElapsedMs = 0L;
                osExitElapsedMs = 0L;
                return;
            }
        }

        int drawLevel = curLevel > 0 ? curLevel : osLastLevel;
        boolean severe = drawLevel >= 2;
        float enterEnv = osEnterElapsedMs > 0L
                ? Math.max(0f, Math.min(1f, (now - osEnterElapsedMs) / (float) OVERSPEED_ENTER_MS))
                : 1f;
        float exitEnv = osExitElapsedMs > 0L
                ? Math.max(0f, Math.min(1f, 1f - ((now - osExitElapsedMs) / (float) OVERSPEED_EXIT_MS)))
                : 1f;
        long elapsedPhase = osEnterElapsedMs > 0L ? Math.max(0L, now - osEnterElapsedMs) : now;
        float pulse = computeOverspeedPulse(severe, snapshot.overspeedPulseSpeedPct, elapsedPhase);
        float basePeak = severe ? 0.90f : 0.68f;
        float userIntensityScale = snapshot.overspeedIntensityPct / 100f;
        boolean effectiveNight = snapshot.nightMode || osLastNightSim;
        float nightScale = effectiveNight ? (snapshot.overspeedNightIntensityPct / 100f) : 1.0f;
        float rawIntensity = Math.max(0f, enterEnv * exitEnv * pulse * basePeak * userIntensityScale * nightScale);
        if (rawIntensity <= 0.01f) {
            return;
        }

        ensureOverspeedHaloBitmaps(
                w, h,
                snapshot.overspeedWidthPct,
                snapshot.overspeedColorStyle,
                snapshot.overspeedEdgeScope);
        Bitmap halo = severe ? osHaloSevereBitmap : osHaloMildBitmap;
        if (halo == null || halo.isRecycled()) {
            return;
        }

        canvas.save();
        if (outlinePath != null) {
            canvas.clipPath(outlinePath);
        }
        overspeedFillPaint.setShader(null);
        tempSrcRect.set(0, 0, halo.getWidth(), halo.getHeight());
        tempRect.set(0f, 0f, w, h);

        int primaryAlpha = Math.max(0, Math.min(255, Math.round(255f * Math.min(1f, rawIntensity))));
        overspeedFillPaint.setAlpha(primaryAlpha);
        canvas.drawBitmap(halo, tempSrcRect, tempRect, overspeedFillPaint);

        // When user dials intensity above 100% (up to 150%), add a lightweight boost pass for daylight visibility
        if (rawIntensity > 1.02f) {
            float boost = Math.min(0.55f, rawIntensity - 1.0f);
            overspeedFillPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * boost))));
            canvas.drawBitmap(halo, tempSrcRect, tempRect, overspeedFillPaint);
        }
        overspeedFillPaint.setAlpha(255);
        canvas.restore();
    }

    private void ensureOverspeedHaloBitmaps(int w, int h, int widthPct, String colorStyle, String edgeScope) {
        String safeColor = colorStyle == null ? "CRIMSON" : colorStyle;
        String safeScope = edgeScope == null ? "FULL_CURVE" : edgeScope;
        if (osHaloMildBitmap != null && !osHaloMildBitmap.isRecycled()
                && osHaloSevereBitmap != null && !osHaloSevereBitmap.isRecycled()
                && osHaloW == w && osHaloH == h
                && osHaloWidthPct == widthPct
                && safeColor.equals(osHaloColorStyle)
                && safeScope.equals(osHaloEdgeScope)) {
            return;
        }
        recycleOverspeedHalos();
        osHaloW = w;
        osHaloH = h;
        osHaloWidthPct = widthPct;
        osHaloColorStyle = safeColor;
        osHaloEdgeScope = safeScope;
        int bw = Math.max(64, Math.round(w / (float) OVERSPEED_HALO_SCALE));
        int bh = Math.max(32, Math.round(h / (float) OVERSPEED_HALO_SCALE));
        osHaloMildBitmap = renderOverspeedHaloBitmap(bw, bh, w, h, false, widthPct, safeColor, safeScope);
        osHaloSevereBitmap = renderOverspeedHaloBitmap(bw, bh, w, h, true, widthPct, safeColor, safeScope);
    }

    /**
     * Bakes a smooth Gaussian-feathered inward halo hugging {@link #outlinePath}
     * once on a software Canvas (1/4 resolution, ~345 KB). Scales width cleanly by {@code widthPct},
     * supports tiered amber/crimson palette, and optionally feathers out top/bottom for side-wings-only mode.
     */
    private Bitmap renderOverspeedHaloBitmap(
            int bw, int bh, int fullW, int fullH, boolean severe,
            int widthPct, String colorStyle, String edgeScope) {
        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float sx = bw / (float) fullW;
        float sy = bh / (float) fullH;
        Path scaledPath = new Path();
        if (outlinePath != null) {
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(sx, sy);
            outlinePath.transform(m, scaledPath);
        } else {
            scaledPath.addRect(0f, 0f, bw, bh, Path.Direction.CW);
        }

        c.save();
        c.clipPath(scaledPath);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        boolean amberMild = !severe && "AMBER_RED".equalsIgnoreCase(colorStyle);
        int deepCol = amberMild ? 0x00E67E00 : (severe ? 0x00E50914 : 0x00EF232A);
        int vividCol = amberMild ? 0x00FF9F1C : (severe ? 0x00FF1E26 : 0x00FF3636);
        int rimCol = amberMild ? 0x00FFD166 : (severe ? 0x00FF4A4A : 0x00FF5252);

        float ws = Math.max(0.50f, Math.min(1.60f, widthPct / 100f));

        // Layer 1: Wide atmospheric veil (~80px..245px inward at 1920x720)
        p.setColor(((severe ? 0xD8 : 0xB8) << 24) | deepCol);
        p.setStrokeWidth((severe ? 40f : 34f) * ws);
        p.setMaskFilter(new android.graphics.BlurMaskFilter(
                Math.max(4f, (severe ? 24f : 22f) * ws),
                android.graphics.BlurMaskFilter.Blur.NORMAL));
        c.drawPath(scaledPath, p);

        // Layer 2: Mid-depth saturated glow
        p.setColor(((severe ? 0xE8 : 0xC8) << 24) | vividCol);
        p.setStrokeWidth((severe ? 18f : 14f) * ws);
        p.setMaskFilter(new android.graphics.BlurMaskFilter(
                Math.max(2.5f, (severe ? 11f : 10f) * ws),
                android.graphics.BlurMaskFilter.Blur.NORMAL));
        c.drawPath(scaledPath, p);

        // Layer 3: Soft luminous bezel rim (zero hard step)
        p.setColor(((severe ? 0xF2 : 0xCC) << 24) | rimCol);
        p.setStrokeWidth((severe ? 5.5f : 4.2f) * Math.max(0.75f, Math.min(1.30f, ws)));
        p.setMaskFilter(new android.graphics.BlurMaskFilter(
                Math.max(1.5f, (severe ? 3.2f : 2.8f) * Math.max(0.75f, Math.min(1.30f, ws))),
                android.graphics.BlurMaskFilter.Blur.NORMAL));
        c.drawPath(scaledPath, p);

        c.restore();

        // Optional side-wings-only mode: softly feather out center top Zone A & bottom Zone H
        if ("SIDES_ONLY".equalsIgnoreCase(edgeScope)) {
            Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            maskPaint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
            int[] maskColors = new int[]{
                    0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0xFFFFFFFF, 0xFFFFFFFF
            };
            float[] maskStops = new float[]{0f, 0.19f, 0.33f, 0.67f, 0.81f, 1f};
            maskPaint.setShader(new LinearGradient(0f, 0f, bw, 0f, maskColors, maskStops, Shader.TileMode.CLAMP));
            c.drawRect(0f, 0f, bw, bh, maskPaint);
        }
        return bmp;
    }

    private void drawVideoScrim(Canvas canvas, DimThemeModel model) {
        DimThemeModel.BackgroundSpec bg = model.background;
        if (bg == null || bg.scrimColor.isEmpty()) return;
        int scrim = resolveColor(model, bg.scrimColor, Color.TRANSPARENT);
        if (scrim != 0) {
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(scrim);
            canvas.drawRect(0, 0, model.width, model.height, paint);
            paint.setAlpha(255);
        }
    }

    private void drawThemeBackground(Canvas canvas, DimThemeModel model) {
        DimThemeModel.BackgroundSpec bg = model.background;
        int w = model.width;
        int h = model.height;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);

        if ("image".equals(bg.type)) {
            String src = snapshot.nightMode && !bg.nightSrc.isEmpty() ? bg.nightSrc : bg.daySrc;
            if (src.isEmpty()) src = bg.nightSrc;
            Bitmap bm = getThemeBitmap(src, true);
            boolean blurredFallbackUsed = false;
            if (bm != null && !bm.isRecycled()) {
                tempSrcRect.set(0, 0, bm.getWidth(), bm.getHeight());
                tempRect.set(0, 0, w, h);
                canvas.drawBitmap(bm, tempSrcRect, tempRect, paint);
            } else if (bg.blurAlbumArtFallback && snapshot.musicActive
                    && drawBlurredCoverBackdrop(canvas, model, w, h)) {
                blurredFallbackUsed = true;
            } else {
                paint.setColor(0xFF0B1220);
                canvas.drawRect(0, 0, w, h, paint);
            }
            if (!blurredFallbackUsed && !bg.scrimColor.isEmpty()) {
                int scrim = resolveColor(model, bg.scrimColor, Color.TRANSPARENT);
                if (scrim != 0) {
                    paint.setColor(scrim);
                    canvas.drawRect(0, 0, w, h, paint);
                }
            }
        } else if ("color".equals(bg.type)) {
            if (bg.blurAlbumArtFallback && snapshot.musicActive && drawBlurredCoverBackdrop(canvas, model, w, h)) {
                // Rendered blurred album cover backdrop
            } else {
                paint.setColor(resolveColor(model, bg.color, 0xFF0B1220));
                canvas.drawRect(0, 0, w, h, paint);
            }
        } else {
            if (bg.blurAlbumArtFallback && snapshot.musicActive && drawBlurredCoverBackdrop(canvas, model, w, h)) {
                // Rendered blurred album cover backdrop
            } else {
                int top = resolveColor(model, bg.topColor, 0xFF0B1220);
                int bot = resolveColor(model, bg.bottomColor, 0xFF111D33);
                if (cachedBgGradient == null || cachedGradW != w || cachedGradH != h
                        || cachedGradTop != top || cachedGradBot != bot) {
                    cachedBgGradient = new LinearGradient(0, 0, 0, h, top, bot, Shader.TileMode.CLAMP);
                    cachedGradW = w;
                    cachedGradH = h;
                    cachedGradTop = top;
                    cachedGradBot = bot;
                }
                paint.setShader(cachedBgGradient);
                canvas.drawRect(0, 0, w, h, paint);
                paint.setShader(null);
                if (!bg.accentGlow.isEmpty()) {
                    int glow = resolveColor(model, bg.accentGlow, 0xFF38BDF8);
                    paint.setColor(Color.argb(26, Color.red(glow), Color.green(glow), Color.blue(glow)));
                    canvas.drawCircle(w * 0.5f, h * 0.55f, 420f, paint);
                }
            }
        }
    }

    private boolean drawBlurredCoverBackdrop(Canvas canvas, DimThemeModel model, int w, int h) {
        if (coverArt == null || coverArt.isRecycled()) return false;
        if (lastBlurSource != coverArt || cachedBlurBitmap == null || cachedBlurBitmap.isRecycled()) {
            if (cachedBlurBitmap != null && !cachedBlurBitmap.isRecycled()) {
                cachedBlurBitmap.recycle();
            }
            cachedBlurBitmap = makeTinyBlurredBitmap(coverArt);
            lastBlurSource = coverArt;
        }
        if (cachedBlurBitmap == null) return false;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        tempSrcRect.set(0, 0, cachedBlurBitmap.getWidth(), cachedBlurBitmap.getHeight());
        tempRect.set(0, 0, w, h);
        canvas.drawBitmap(cachedBlurBitmap, tempSrcRect, tempRect, paint);
        int scrim = !model.background.scrimColor.isEmpty()
                ? resolveColor(model, model.background.scrimColor, 0x9906090F)
                : 0x9906090F;
        paint.setColor(scrim);
        canvas.drawRect(0, 0, w, h, paint);
        return true;
    }

    private static Bitmap makeTinyBlurredBitmap(Bitmap src) {
        try {
            int bw = 24;
            int bh = 9;
            Bitmap small = Bitmap.createScaledBitmap(src, bw, bh, true);
            int[] px = new int[bw * bh];
            small.getPixels(px, 0, bw, 0, 0, bw, bh);
            int[] tmp = new int[bw * bh];
            for (int pass = 0; pass < 2; pass++) {
                for (int y = 0; y < bh; y++) {
                    for (int x = 0; x < bw; x++) {
                        int r = 0, g = 0, b = 0, cnt = 0;
                        for (int dy = -1; dy <= 1; dy++) {
                            int ny = y + dy;
                            if (ny < 0 || ny >= bh) continue;
                            for (int dx = -1; dx <= 1; dx++) {
                                int nx = x + dx;
                                if (nx < 0 || nx >= bw) continue;
                                int c = px[ny * bw + nx];
                                r += Color.red(c);
                                g += Color.green(c);
                                b += Color.blue(c);
                                cnt++;
                            }
                        }
                        tmp[y * bw + x] = Color.rgb(r / cnt, g / cnt, b / cnt);
                    }
                }
                System.arraycopy(tmp, 0, px, 0, px.length);
            }
            Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, bw, 0, 0, bw, bh);
            if (small != src) small.recycle();
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void drawLayers(
            Canvas canvas,
            DimThemeModel model,
            List<DimThemeModel.LayerSpec> layers,
            int parentX,
            int parentY,
            boolean isOverlayMode,
            boolean isRoot,
            float parentAlpha) {
        if (layers == null || layers.isEmpty()) return;
        for (DimThemeModel.LayerSpec layer : layers) {
            if (layer == null || layer.hidden) {
                continue;
            }
            if (!DimTemplateBinder.matches(layer.when, snapshot)) {
                continue;
            }
            int lx = layer.x + parentX;
            int ly = layer.y + parentY;
            int lw = layer.w;
            int lh = layer.h;
            float lAlpha = Float.isFinite(layer.alpha) ? Math.max(0f, Math.min(1f, layer.alpha)) : 1f;
            if (snapshot.crossViewShowing && layer.crossViewAdjust != null) {
                if (layer.crossViewAdjust.x != null) lx = layer.crossViewAdjust.x + parentX;
                if (layer.crossViewAdjust.y != null) ly = layer.crossViewAdjust.y + parentY;
                if (layer.crossViewAdjust.w != null) lw = layer.crossViewAdjust.w;
                if (layer.crossViewAdjust.h != null) lh = layer.crossViewAdjust.h;
                if (layer.crossViewAdjust.alpha != null && Float.isFinite(layer.crossViewAdjust.alpha)) {
                    lAlpha = Math.max(0f, Math.min(1f, layer.crossViewAdjust.alpha));
                }
            }
            lAlpha *= parentAlpha;
            if (isRoot) {
                lx += snapshot.offsetX;
                ly += snapshot.offsetY;
            }

            if (isOverlayMode && "lyric".equals(layer.type)) {
                boolean hasLyric = !snapshot.lyricCurr.isEmpty();
                boolean hasFallback = layer.showTitleWhenNoLyric && !snapshot.title.isEmpty();
                if (!hasLyric && !hasFallback) continue;
            }

            canvas.save();
            drawBackgroundBox(canvas, model, layer, lx, ly, lw, lh, isOverlayMode, lAlpha);

            switch (layer.type) {
                case "group":
                    drawLayers(canvas, model, layer.children, lx, ly, isOverlayMode, false, lAlpha);
                    break;
                case "svg_path":
                    drawSvgPath(canvas, model, layer, lx, ly, lAlpha);
                    break;
                case "image":
                    drawImage(canvas, layer, lx, ly, lw, lh, lAlpha);
                    break;
                case "cover_art":
                    drawCoverArt(canvas, layer, lx, ly, lw, lh, lAlpha);
                    break;
                case "clock":
                    drawTextContent(canvas, model, layer, lx, ly, lw, lh,
                            DimTemplateBinder.formatTime(layer.format, snapshot.nowWallMs), lAlpha);
                    break;
                case "text":
                    drawTextContent(canvas, model, layer, lx, ly, lw, lh,
                            DimTemplateBinder.bind(layer.bind, snapshot), lAlpha);
                    break;
                case "lyric":
                    drawLyric(canvas, model, layer, lx, ly, lw, lh, lAlpha);
                    break;
                case "progress":
                    drawProgress(canvas, model, layer, lx, ly, lw, lh, lAlpha);
                    break;
                case "vehicle_gauge":
                    drawVehicleGauge(canvas, model, layer, lx, ly, lw, lh, lAlpha);
                    break;
                case "spectrum":
                    drawSpectrum(canvas, model, layer, lx, ly, lw, lh, lAlpha);
                    break;
                case "navi_arrow":
                    drawNaviArrow(canvas, model, layer, lx, ly, lw, lh, lAlpha);
                    break;
                case "map":
                    drawMap(canvas, model, layer, lx, ly, lw, lh, lAlpha);
                    break;
                case "shape":
                default:
                    break;
            }
            canvas.restore();
        }
    }

    private void drawBackgroundBox(
            Canvas canvas,
            DimThemeModel model,
            DimThemeModel.LayerSpec layer,
            int x, int y, int w, int h,
            boolean isOverlayMode,
            float lAlpha) {
        if (w <= 0 || h <= 0) return;
        tempRect.set(x, y, x + w, y + h);
        boolean isPresentingMap = "map".equals(layer.type) && snapshot != null && snapshot.amapPresenting;
        if (!layer.background.isEmpty() && !isPresentingMap) {
            int bg = resolveColor(model, layer.background, Color.TRANSPARENT);
            float factor = isOverlayMode ? snapshot.pillAlpha * lAlpha : lAlpha;
            bg = applyAlpha(bg, factor);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(bg);
            canvas.drawRoundRect(tempRect, layer.radius, layer.radius, paint);
        }
        if (!layer.borderColor.isEmpty() && layer.borderWidth > 0f) {
            float boundNum = layer.valueBind.isEmpty() ? Float.NaN
                    : DimTemplateBinder.bindFloat(layer.valueBind, snapshot, Float.NaN);
            String rawBc = isWarnActive(layer, boundNum) ? layer.warnColor : layer.borderColor;
            int bc = applyAlpha(resolveColor(model, rawBc, Color.TRANSPARENT), lAlpha);
            strokePaint.setStrokeWidth(layer.borderWidth);
            strokePaint.setColor(bc);
            canvas.drawRoundRect(tempRect, layer.radius, layer.radius, strokePaint);
        }
    }

    private void drawSvgPath(
            Canvas canvas, DimThemeModel model, DimThemeModel.LayerSpec layer, int offsetX, int offsetY, float lAlpha) {
        if (layer.pathData.isEmpty()) return;
        String cacheKey = layer.id + "\0" + layer.pathData;
        Path p = pathCache.get(cacheKey);
        if (p == null) {
            p = SvgPathParser.parse(layer.pathData);
            pathCache.put(cacheKey, p);
        }
        canvas.save();
        if (offsetX != 0 || offsetY != 0) {
            canvas.translate(offsetX, offsetY);
        }
        if (!layer.strokeColor.isEmpty() && layer.strokeWidth > 0f) {
            int sc = applyAlpha(resolveColor(model, layer.strokeColor, Color.WHITE), lAlpha);
            strokePaint.setColor(sc);
            strokePaint.setStrokeWidth(layer.strokeWidth);
            canvas.drawPath(p, strokePaint);
        } else if (!layer.color.isEmpty()) {
            int fc = applyAlpha(resolveColor(model, layer.color, Color.WHITE), lAlpha);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fc);
            canvas.drawPath(p, paint);
        }
        canvas.restore();
    }

    private void drawImage(
            Canvas canvas, DimThemeModel.LayerSpec layer, int x, int y, int w, int h, float lAlpha) {
        if (layer.src.isEmpty() || w <= 0 || h <= 0) return;
        Bitmap bm = getThemeBitmap(layer.src, false);
        if (bm == null || bm.isRecycled()) return;
        paint.setShader(null);
        paint.setAlpha(Math.round(255 * lAlpha));
        tempSrcRect.set(0, 0, bm.getWidth(), bm.getHeight());
        tempRect.set(x, y, x + w, y + h);
        canvas.drawBitmap(bm, tempSrcRect, tempRect, paint);
        paint.setAlpha(255);
    }

    private void drawCoverArt(Canvas canvas, DimThemeModel.LayerSpec layer, int x, int y, int w, int h, float lAlpha) {
        if (w <= 0 || h <= 0) return;
        tempRect.set(x, y, x + w, y + h);
        canvas.save();
        clipPath.reset();
        clipPath.addRoundRect(tempRect, layer.radius, layer.radius, Path.Direction.CW);
        canvas.clipPath(clipPath);

        if (coverArt != null && !coverArt.isRecycled()) {
            if (layer.spinWhenPlaying && snapshot.playing && !snapshot.isMovingOrNotParked()) {
                canvas.rotate(coverAngleDeg, x + w * 0.5f, y + h * 0.5f);
            }
            tempSrcRect.set(0, 0, coverArt.getWidth(), coverArt.getHeight());
            paint.setShader(null);
            paint.setAlpha(Math.max(0, Math.min(255, Math.round(255 * lAlpha))));
            canvas.drawBitmap(coverArt, tempSrcRect, tempRect, paint);
            paint.setAlpha(255);
        } else {
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(applyAlpha(0xFF1E293B, lAlpha));
            canvas.drawRect(tempRect, paint);
            textPaint.setColor(applyAlpha(0xFF64748B, lAlpha));
            textPaint.setTextSize(Math.min(w, h) * 0.42f);
            textPaint.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseY = tempRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText("♪", tempRect.centerX(), baseY, textPaint);
        }
        canvas.restore();
    }

    private void drawLyric(
            Canvas canvas,
            DimThemeModel model,
            DimThemeModel.LayerSpec layer,
            int x, int y, int w, int h,
            float lAlpha) {
        String text = snapshot.lyricCurr;
        boolean usingFallback = false;
        if (text.isEmpty() && layer.showTitleWhenNoLyric) {
            text = snapshot.artist.isEmpty() ? snapshot.title : (snapshot.title + " - " + snapshot.artist);
            usingFallback = true;
        }
        if (text.isEmpty() || w <= 0 || h <= 0) return;

        float fontSize = layer.size * snapshot.fontScale;
        textPaint.setTypeface(resolveTypeface(model, layer.font));
        textPaint.setTextSize(fontSize);
        textPaint.setFakeBoldText(true);
        textPaint.setTextAlign(Paint.Align.LEFT);

        float padH = layer.background.isEmpty() ? 0f : 24f;
        float availW = Math.max(40f, w - padH * 2f);
        int baseColor = applyAlpha(resolveColor(model, layer.color, Color.WHITE), lAlpha);
        int hiColor = applyAlpha(resolveColor(model, layer.highlightColor, 0xFF38BDF8), lAlpha);
        int dimColor = applyAlpha(resolveColor(model,
                layer.dimColor.isEmpty() ? layer.color : layer.dimColor, 0x99CBD5E1),
                layer.dimColor.isEmpty() ? lAlpha * 0.55f : lAlpha);

        if (layer.lines >= 2 && !usingFallback) {
            String topLine = layer.lines >= 3 ? snapshot.lyricPrev : "";
            String subLine = (layer.showTranslation && !snapshot.lyricTrans.isEmpty())
                    ? snapshot.lyricTrans : snapshot.lyricNext;
            float activeSize = Math.min(fontSize, h * (layer.lines >= 3 ? 0.36f : 0.48f));
            float sideSize = Math.max(12f, activeSize * 0.72f);
            float activeCenterY = layer.lines >= 3 ? (y + h * 0.5f) : (y + h * 0.34f);

            if (layer.lines >= 3 && !topLine.isEmpty()) {
                drawSingleAlignedLine(canvas, topLine, x, padH, w, availW, activeCenterY - activeSize * 1.1f,
                        sideSize, layer.align, dimColor, false);
            }
            drawKaraokeLine(canvas, text, x, padH, w, availW, activeCenterY, activeSize,
                    layer.align, baseColor, hiColor, snapshot.lyricLineProgress);
            if (!subLine.isEmpty()) {
                float subY = layer.lines >= 3 ? (activeCenterY + activeSize * 1.05f) : (y + h * 0.74f);
                drawSingleAlignedLine(canvas, subLine, x, padH, w, availW, subY,
                        sideSize, layer.align, dimColor, false);
            }
            textPaint.setFakeBoldText(false);
            textPaint.setTypeface(Typeface.DEFAULT);
            return;
        }

        drawKaraokeLine(canvas, text, x, padH, w, availW, y + h * 0.5f, fontSize,
                layer.align, baseColor, hiColor, usingFallback ? 0f : snapshot.lyricLineProgress);
        textPaint.setFakeBoldText(false);
        textPaint.setTypeface(Typeface.DEFAULT);
    }

    private void drawSingleAlignedLine(
            Canvas canvas, String raw, int x, float padH, int w, float availW,
            float centerY, float textSize, String align, int color, boolean bold) {
        textPaint.setTextSize(textSize);
        textPaint.setFakeBoldText(bold);
        String ell = TextUtils.ellipsize(raw, textPaint, availW, TextUtils.TruncateAt.END).toString();
        float tw = textPaint.measureText(ell);
        float drawX = x + padH;
        if ("center".equals(align)) drawX = x + (w - tw) * 0.5f;
        else if ("right".equals(align)) drawX = x + w - padH - tw;
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseY = centerY - (fm.ascent + fm.descent) * 0.5f;
        textPaint.setColor(color);
        canvas.drawText(ell, drawX, baseY, textPaint);
    }

    private void drawKaraokeLine(
            Canvas canvas, String raw, int x, float padH, int w, float availW,
            float centerY, float textSize, String align, int baseColor, int hiColor, float progress) {
        textPaint.setTextSize(textSize);
        textPaint.setFakeBoldText(true);
        String ell = TextUtils.ellipsize(raw, textPaint, availW, TextUtils.TruncateAt.END).toString();
        float tw = textPaint.measureText(ell);
        float drawX = x + padH;
        if ("center".equals(align)) drawX = x + (w - tw) * 0.5f;
        else if ("right".equals(align)) drawX = x + w - padH - tw;
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseY = centerY - (fm.ascent + fm.descent) * 0.5f;
        textPaint.setColor(baseColor);
        canvas.drawText(ell, drawX, baseY, textPaint);
        if (progress > 0.01f) {
            canvas.save();
            canvas.clipRect(drawX, centerY - textSize, drawX + tw * Math.min(1f, progress), centerY + textSize);
            textPaint.setColor(hiColor);
            canvas.drawText(ell, drawX, baseY, textPaint);
            canvas.restore();
        }
    }

    private void drawTextContent(
            Canvas canvas,
            DimThemeModel model,
            DimThemeModel.LayerSpec layer,
            int x, int y, int w, int h,
            String text,
            float lAlpha) {
        if (text == null || text.isEmpty() || w <= 0 || h <= 0) return;
        float fontSize = layer.size * snapshot.fontScale;
        textPaint.setTypeface(resolveTypeface(model, layer.font));
        textPaint.setTextSize(fontSize);
        textPaint.setFakeBoldText("clock".equals(layer.type));
        float boundNum = layer.valueBind.isEmpty() ? Float.NaN
                : DimTemplateBinder.bindFloat(layer.valueBind, snapshot, Float.NaN);
        String rawCol = isWarnActive(layer, boundNum) ? layer.warnColor : layer.color;
        textPaint.setColor(applyAlpha(resolveColor(model, rawCol, Color.WHITE), lAlpha));
        textPaint.setTextAlign(Paint.Align.LEFT);
        String ellipsized = TextUtils.ellipsize(text, textPaint, Math.max(20f, w), TextUtils.TruncateAt.END).toString();
        float tw = textPaint.measureText(ellipsized);
        float drawX = x;
        if ("center".equals(layer.align)) {
            drawX = x + (w - tw) * 0.5f;
        } else if ("right".equals(layer.align)) {
            drawX = x + w - tw;
        }
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseY = y + h * 0.5f - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(ellipsized, drawX, baseY, textPaint);
        textPaint.setFakeBoldText(false);
        textPaint.setTypeface(Typeface.DEFAULT);
    }

    private void drawProgress(
            Canvas canvas,
            DimThemeModel model,
            DimThemeModel.LayerSpec layer,
            int x, int y, int w, int h,
            float lAlpha) {
        if (w <= 0 || h <= 0) return;
        float rawVal = DimTemplateBinder.bindFloat(layer.valueBind, snapshot, Float.NaN);
        float numForRatio = Float.isFinite(rawVal) ? rawVal : 0f;
        float ratio = Math.max(0f, Math.min(1f, (numForRatio - layer.min) / (layer.max - layer.min)));
        tempRect.set(x, y, x + w, y + h);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setColor(applyAlpha(resolveColor(model, layer.color, 0x33FFFFFF), lAlpha));
        canvas.drawRoundRect(tempRect, layer.radius, layer.radius, paint);
        tempRect.set(x, y, x + w * ratio, y + h);
        String fillRaw = isWarnActive(layer, rawVal) ? layer.warnColor : layer.highlightColor;
        paint.setColor(applyAlpha(resolveColor(model, fillRaw, 0xFF38BDF8), lAlpha));
        canvas.drawRoundRect(tempRect, layer.radius, layer.radius, paint);
    }

    private void drawVehicleGauge(
            Canvas canvas,
            DimThemeModel model,
            DimThemeModel.LayerSpec layer,
            int x, int y, int w, int h,
            float lAlpha) {
        if (w <= 0 || h <= 0) return;
        float val = DimTemplateBinder.bindFloat(layer.valueBind, snapshot, Float.NaN);
        boolean hasVal = Float.isFinite(val);
        float clamped = hasVal ? Math.max(layer.min, Math.min(layer.max, val)) : layer.min;
        float ratio = Math.max(0f, Math.min(1f, (clamped - layer.min) / (layer.max - layer.min)));

        float dia = Math.min(w, h);
        float sw = layer.strokeWidth > 0f ? layer.strokeWidth : Math.max(6f, dia * 0.08f);
        float half = sw * 0.5f + 2f;
        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;
        tempRect.set(cx - dia * 0.5f + half, cy - dia * 0.5f + half,
                cx + dia * 0.5f - half, cy + dia * 0.5f - half);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeWidth(sw);
        strokePaint.setColor(applyAlpha(resolveColor(model, layer.color, 0x33FFFFFF), lAlpha));
        canvas.drawArc(tempRect, 135f, 270f, false, strokePaint);

        String activeRaw = isWarnActive(layer, val) ? layer.warnColor : layer.highlightColor;
        int activeColor = applyAlpha(resolveColor(model, activeRaw, 0xFF38BDF8), lAlpha);

        if (hasVal && ratio > 0.005f) {
            strokePaint.setColor(activeColor);
            canvas.drawArc(tempRect, 135f, 270f * ratio, false, strokePaint);
        }

        String displayVal = hasVal ? String.valueOf(Math.round(val)) : "--";
        float valSize = (layer.size > 0f ? layer.size : dia * 0.28f) * snapshot.fontScale;
        textPaint.setTypeface(resolveTypeface(model, layer.font));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        textPaint.setTextSize(valSize);
        textPaint.setColor(activeColor);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseY = cy - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(displayVal, cx, baseY, textPaint);
        textPaint.setFakeBoldText(false);

        if (!layer.format.isEmpty()) {
            textPaint.setTextSize(Math.max(12f, valSize * 0.36f));
            textPaint.setColor(applyAlpha(resolveColor(model, layer.color, 0xFF94A3B8), lAlpha));
            canvas.drawText(layer.format, cx, cy + dia * 0.34f, textPaint);
        }
        textPaint.setTypeface(Typeface.DEFAULT);
    }

    private void drawSpectrum(
            Canvas canvas,
            DimThemeModel model,
            DimThemeModel.LayerSpec layer,
            int x, int y, int w, int h,
            float lAlpha) {
        if (w <= 0 || h <= 0) return;
        int bars = Math.max(5, Math.min(24, w / 14));
        float gap = Math.max(3f, (w * 0.30f) / Math.max(1, bars - 1));
        float bw = (w - gap * (bars - 1)) / bars;
        if (bw <= 1f) return;

        boolean animate = snapshot.playing && DimSafetyGate.isAmbientAnimationAllowed(snapshot);
        float t = (System.currentTimeMillis() % 100_000L) * 0.006f;
        int barColor = applyAlpha(resolveColor(model, layer.highlightColor, 0xFF38BDF8), lAlpha);
        int idleColor = applyAlpha(resolveColor(model, layer.color, 0x44FFFFFF), lAlpha);

        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        for (int i = 0; i < bars; i++) {
            float level;
            if (animate) {
                double w1 = Math.sin(t + i * 0.65);
                double w2 = Math.cos(t * 1.43 + i * 1.17);
                level = (float) (0.25 + 0.72 * Math.abs(w1 * 0.6 + w2 * 0.4));
            } else if (snapshot.playing) {
                // Moving/non-P safety gate: freeze at a calm static wave
                level = (float) (0.22 + 0.25 * Math.abs(Math.sin(i * 0.8)));
            } else {
                level = 0.14f;
            }
            float bh = Math.max(4f, h * level);
            float bx = x + i * (bw + gap);
            float by = y + h - bh;
            tempRect.set(bx, by, bx + bw, y + h);
            paint.setColor(snapshot.playing ? barColor : idleColor);
            canvas.drawRoundRect(tempRect, bw * 0.45f, bw * 0.45f, paint);
        }
    }

    private void drawCalibratorOverlay(Canvas canvas) {
        if (outlinePath != null) {
            strokePaint.setColor(0xAA00FF88);
            strokePaint.setStrokeWidth(3f);
            canvas.drawPath(outlinePath, strokePaint);
        }
        textPaint.setTextSize(20f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        for (CachedZonePath z : zonePaths) {
            strokePaint.setColor(0xAAFF4455);
            strokePaint.setStrokeWidth(2f);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x26FF4455);
            if (z.path != null) {
                canvas.drawPath(z.path, paint);
                canvas.drawPath(z.path, strokePaint);
            } else {
                canvas.drawRect(z.bbox, paint);
                canvas.drawRect(z.bbox, strokePaint);
            }
            textPaint.setColor(0xFFFFD166);
            canvas.drawText(z.id + " " + z.name, z.bbox.centerX(), z.bbox.centerY() + 7f, textPaint);
        }
    }

    private void drawDebugHudOverlay(Canvas canvas, DimThemeModel model) {
        if (snapshot == null || model == null) return;
        int availW = getWidth() > 0 ? Math.min(model.width > 0 ? model.width : getWidth(), getWidth()) : model.width;
        int availH = getHeight() > 0 ? Math.min(model.height > 0 ? model.height : getHeight(), getHeight()) : model.height;
        if (availW <= 40 || availH <= 24) return;
        int panelW = Math.min(1840, availW - Math.min(40, availW / 5));
        int panelH = Math.min(92, availH - 8);
        int left = Math.max(0, Math.min(20, (availW - panelW) / 2));
        int top = Math.max(0, Math.min(16, (availH - panelH) / 2));
        tempRect.set(left, top, left + panelW, top + panelH);

        canvas.save();
        canvas.clipRect(tempRect);

        // Background glass
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xE6080E18);
        canvas.drawRoundRect(tempRect, 10f, 10f, paint);

        // Border cyan
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(2f);
        strokePaint.setColor(0x8800E5FF);
        canvas.drawRoundRect(tempRect, 10f, 10f, strokePaint);

        // Text setup
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTypeface(Typeface.MONOSPACE);

        // Line 1: Powertrain, Lights, Chassis
        float textY1 = top + 26f;
        textPaint.setTextSize(17f);
        textPaint.setColor(0xFF00E5FF);
        canvas.drawText("[HUD-DIAG]", left + 14f, textY1, textPaint);

        String spdStr = Float.isFinite(snapshot.speedKmh)
                ? String.format(Locale.US, "SPD:%.1f km/h", snapshot.speedKmh)
                : "SPD:--";
        String gearStr = "GEAR:" + (snapshot.gear.isEmpty() ? "--" : snapshot.gear);
        String rpmStr = "RPM:" + (Float.isNaN(snapshot.rpm) ? "--" : Math.round(snapshot.rpm));
        String pwrStr = "IGN:" + (snapshot.ignitionState.isEmpty() ? "--" : snapshot.ignitionState);

        StringBuilder lights = new StringBuilder("LIGHTS:[");
        if (snapshot.lightLeftTurn) lights.append("L ");
        if (snapshot.lightRightTurn) lights.append("R ");
        if (snapshot.hazard) lights.append("HAZ ");
        if (snapshot.lightHighBeam) lights.append("HI ");
        if (snapshot.lightLowBeam) lights.append("LO ");
        if (snapshot.lightPosition) lights.append("POS ");
        if (snapshot.lightFogFront) lights.append("FOG-F ");
        if (snapshot.lightFogRear) lights.append("FOG-R ");
        if (lights.charAt(lights.length() - 1) == ' ') lights.setLength(lights.length() - 1);
        lights.append("]");

        String chassis = String.format(Locale.US, "CHAS:[HOLD:%s ESC:%s HDC:%s]",
                snapshot.autoHold == 2 ? "HOLD" : (snapshot.autoHold == 1 ? "STBY" : "OFF"),
                snapshot.escMode.isEmpty() ? "--" : snapshot.escMode,
                snapshot.hdc ? "ON" : "OFF");

        String line1 = spdStr + " | " + gearStr + " | " + rpmStr + " | " + pwrStr + " | " + lights + " | " + chassis;
        textPaint.setColor(0xFFE2E8F0);
        canvas.drawText(line1, left + 130f, textY1, textPaint);

        // Line 2: Tires, Doors, Locks, Comfort, TSR, Network
        float textY2 = top + 52f;
        String tires = "TPMS:[FL:" + (Float.isFinite(snapshot.tireFLKpa) ? String.format(Locale.US, "%.1f", snapshot.tireFLKpa) : "--")
                + " FR:" + (Float.isFinite(snapshot.tireFRKpa) ? String.format(Locale.US, "%.1f", snapshot.tireFRKpa) : "--")
                + " RL:" + (Float.isFinite(snapshot.tireRLKpa) ? String.format(Locale.US, "%.1f", snapshot.tireRLKpa) : "--")
                + " RR:" + (Float.isFinite(snapshot.tireRRKpa) ? String.format(Locale.US, "%.1f", snapshot.tireRRKpa) : "--")
                + " kPa]";

        String doorLock = "DOOR:" + (snapshot.doorOpen ? ("OPEN(" + snapshot.doorLabel + ")") : "CLOSED")
                + " | LOCK:" + (snapshot.allLocked ? "LOCKED" : (snapshot.lockLabel.isEmpty() ? "UNLOCKED" : snapshot.lockLabel));

        String comfort = String.format(Locale.US, "SEAT:[H:%d/%d V:%d/%d ST:%s SUN:%s WPC:%d]",
                snapshot.seatHeatDriver, snapshot.seatHeatPass,
                snapshot.seatVentDriver, snapshot.seatVentPass,
                snapshot.steeringHeat ? "ON" : "OFF",
                snapshot.sunroofOpen ? "OPEN" : "CLOSED",
                snapshot.wpcState);

        String tsr = snapshot.speedLimit > 0 ? ("TSR:" + snapshot.speedLimit + (snapshot.speeding ? "!WARN" : "")) : "TSR:--";
        String conn = String.format(Locale.US, "NET:[CELL:%d BT:%s BAT:%d%%]",
                snapshot.cellularSignal, snapshot.phoneConnected ? "ON" : "OFF", snapshot.phoneBatteryPct);

        String line2 = tires + " | " + doorLock + " | " + comfort + " | " + tsr + " | " + conn;
        textPaint.setTextSize(15f);
        textPaint.setColor(0xFF94A3B8);
        canvas.drawText(line2, left + 14f, textY2, textPaint);

        // Line 3: Diagnostic digest / timestamps
        float textY3 = top + 76f;
        String line3 = String.format(Locale.US, "VHAL:%s ADAPT:%s DIGEST: %s",
                DimVehicleObserver.isVhalConnected() ? "CONNECTED" : "OFFLINE",
                DimVehicleObserver.isAdaptApiConnected() ? "CONNECTED" : "OFFLINE",
                DimVehicleObserver.getLastLoggedDigest());
        textPaint.setTextSize(13f);
        textPaint.setColor(0xFF38BDF8);
        canvas.drawText(line3, left + 14f, textY3, textPaint);
        textPaint.setTypeface(Typeface.DEFAULT);
        canvas.restore();
    }

    private Bitmap getThemeBitmap(String relPath, boolean rgb565) {
        if (themePkg == null || relPath == null || relPath.isEmpty()) return null;
        if (bitmapCache.containsKey(relPath)) {
            return bitmapCache.get(relPath);
        }
        byte[] bytes = themePkg.assets.get(relPath);
        if (bytes == null || bytes.length == 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = rgb565 ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888;
        Bitmap bm = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        if (bm != null) {
            bitmapCache.put(relPath, bm);
        }
        return bm;
    }

    private void drawNaviArrow(
            Canvas canvas,
            DimThemeModel model,
            DimThemeModel.LayerSpec layer,
            int x, int y, int w, int h,
            float lAlpha) {
        if (w <= 0 || h <= 0) return;
        int col = applyAlpha(resolveColor(model, layer.highlightColor, 0xFF38BDF8), lAlpha);
        String svg = snapshot.naviArrowSvg;
        if (svg != null && !svg.isEmpty()) {
            if (!svg.equals(lastArrowSvgRaw)) {
                lastArrowSvgRaw = svg;
                cachedArrowPaths = extractSvgPaths(svg);
            }
            if (!cachedArrowPaths.isEmpty()) {
                RectF union = new RectF();
                RectF tmp = new RectF();
                boolean first = true;
                for (Path p : cachedArrowPaths) {
                    p.computeBounds(tmp, true);
                    if (tmp.isEmpty()) continue;
                    if (first) {
                        union.set(tmp);
                        first = false;
                    } else {
                        union.union(tmp);
                    }
                }
                if (!first && union.width() > 0f && union.height() > 0f) {
                    float pad = Math.min(w, h) * 0.12f;
                    float scale = Math.min((w - pad * 2f) / union.width(), (h - pad * 2f) / union.height());
                    canvas.save();
                    canvas.translate(x + w * 0.5f, y + h * 0.5f);
                    canvas.scale(scale, scale);
                    canvas.translate(-union.centerX(), -union.centerY());
                    paint.setShader(null);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(col);
                    for (Path p : cachedArrowPaths) {
                        canvas.drawPath(p, paint);
                    }
                    canvas.restore();
                    return;
                }
            }
        }
        // Fallback crisp directional chevron arrow
        float cx = x + w * 0.5f;
        float topY = y + h * 0.16f;
        float midY = y + h * 0.44f;
        float botY = y + h * 0.84f;
        float halfW = Math.min(w, h) * 0.28f;
        strokePaint.setColor(col);
        strokePaint.setStrokeWidth(Math.max(4f, Math.min(w, h) * 0.11f));
        canvas.drawLine(cx, botY, cx, topY, strokePaint);
        canvas.drawLine(cx - halfW, midY, cx, topY, strokePaint);
        canvas.drawLine(cx + halfW, midY, cx, topY, strokePaint);
    }

    private void drawMap(
            Canvas canvas,
            DimThemeModel model,
            DimThemeModel.LayerSpec layer,
            int x, int y, int w, int h,
            float lAlpha) {
        if (w <= 0 || h <= 0) return;
        if (snapshot != null && snapshot.amapPresenting) {
            // Map region is cut out in onDraw and exposed from Amap Presentation underneath.
            // Border outline is already drawn by drawBackgroundBox.
            return;
        }
        if (!layer.src.isEmpty()) {
            drawImage(canvas, layer, x, y, w, h, lAlpha);
        } else if (layer.background.isEmpty()) {
            tempRect.set(x, y, x + w, y + h);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(applyAlpha(0x331E293B, lAlpha));
            canvas.drawRoundRect(tempRect, layer.radius, layer.radius, paint);

            textPaint.setColor(applyAlpha(0xFF64748B, lAlpha));
            textPaint.setTextSize(Math.max(14f, Math.min(w, h) * 0.12f));
            textPaint.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseY = tempRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText("未开启导航投屏", tempRect.centerX(), baseY, textPaint);
        }
    }

    private static final class ResolvedMapHole {
        final int x;
        final int y;
        final int w;
        final int h;
        final float radius;

        ResolvedMapHole(int x, int y, int w, int h, float radius) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.radius = radius;
        }
    }

    private void collectActiveMapHoles(
            List<DimThemeModel.LayerSpec> layers,
            int parentX,
            int parentY,
            boolean isRoot,
            List<ResolvedMapHole> out) {
        if (layers == null || layers.isEmpty()) return;
        for (DimThemeModel.LayerSpec layer : layers) {
            if (layer == null || layer.hidden) {
                continue;
            }
            if (!DimTemplateBinder.matches(layer.when, snapshot)) {
                continue;
            }
            int lx = layer.x + parentX;
            int ly = layer.y + parentY;
            int lw = layer.w;
            int lh = layer.h;
            if (snapshot.crossViewShowing && layer.crossViewAdjust != null) {
                if (layer.crossViewAdjust.x != null) lx = layer.crossViewAdjust.x + parentX;
                if (layer.crossViewAdjust.y != null) ly = layer.crossViewAdjust.y + parentY;
                if (layer.crossViewAdjust.w != null) lw = layer.crossViewAdjust.w;
                if (layer.crossViewAdjust.h != null) lh = layer.crossViewAdjust.h;
            }
            if (isRoot) {
                lx += snapshot.offsetX;
                ly += snapshot.offsetY;
            }
            if ("map".equals(layer.type) && lw > 0 && lh > 0) {
                out.add(new ResolvedMapHole(lx, ly, lw, lh, layer.radius));
            }
            if (layer.children != null && !layer.children.isEmpty()) {
                collectActiveMapHoles(layer.children, lx, ly, false, out);
            }
        }
    }

    private static List<Path> extractSvgPaths(String svg) {
        List<Path> out = new ArrayList<>();
        if (svg.indexOf('<') < 0) {
            Path p = SvgPathParser.parse(svg);
            if (!p.isEmpty()) out.add(p);
            return out;
        }
        Matcher m = SVG_PATH_D_PATTERN.matcher(svg);
        while (m.find() && out.size() < 16) {
            String d = m.group(1) != null ? m.group(1) : m.group(2);
            if (d != null && !d.isEmpty()) {
                Path p = SvgPathParser.parse(d);
                if (!p.isEmpty()) out.add(p);
            }
        }
        return out;
    }

    private Typeface resolveTypeface(DimThemeModel model, String fontKey) {
        if (fontKey == null || fontKey.isEmpty() || themePkg == null) return Typeface.DEFAULT;
        if (typefaceCache.containsKey(fontKey)) {
            Typeface cached = typefaceCache.get(fontKey);
            return cached != null ? cached : Typeface.DEFAULT;
        }
        String rel = model.fonts.get(fontKey);
        if (rel == null || rel.isEmpty()) {
            typefaceCache.put(fontKey, Typeface.DEFAULT);
            return Typeface.DEFAULT;
        }
        byte[] bytes = themePkg.assets.get(rel);
        if (bytes == null || bytes.length == 0) {
            typefaceCache.put(fontKey, Typeface.DEFAULT);
            return Typeface.DEFAULT;
        }
        try {
            File dir = new File(getContext().getCacheDir(), "dim_fonts");
            if (!dir.exists()) dir.mkdirs();
            String ext = rel.toLowerCase().endsWith(".otf") ? ".otf" : ".ttf";
            CRC32 crc = new CRC32();
            crc.update(bytes);
            String hash = Long.toHexString(crc.getValue());
            String safeName = (model.id + "_" + fontKey).replaceAll("[^A-Za-z0-9_-]", "_") + "_" + hash + "_" + bytes.length + ext;
            File out = new File(dir, safeName);
            if (!out.isFile() || out.length() != bytes.length) {
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(bytes);
                }
            }
            Typeface tf = Typeface.createFromFile(out);
            typefaceCache.put(fontKey, tf != null ? tf : Typeface.DEFAULT);
            return tf != null ? tf : Typeface.DEFAULT;
        } catch (Throwable ignored) {
            typefaceCache.put(fontKey, Typeface.DEFAULT);
            return Typeface.DEFAULT;
        }
    }

    private boolean isWarnActive(DimThemeModel.LayerSpec layer, float numericVal) {
        if (layer == null || layer.warnColor.isEmpty()) return false;
        if (layer.warnWhen != null && !layer.warnWhen.isEmpty()
                && DimTemplateBinder.matches(layer.warnWhen, snapshot)) {
            return true;
        }
        if (layer.hasWarnThreshold && Float.isFinite(numericVal)) {
            return "below".equals(layer.warnDirection)
                    ? numericVal <= layer.warnThreshold
                    : numericVal >= layer.warnThreshold;
        }
        return false;
    }

    private int resolveColor(DimThemeModel model, String raw, int fallback) {
        if (raw == null || raw.isEmpty()) return fallback;
        boolean night = snapshot != null && snapshot.nightMode;
        String dm = snapshot != null ? snapshot.driveModeLabel : "";
        return DimThemeParser.parseColorHex(model.resolveToken(raw, night, dm), fallback);
    }

    private static int applyAlpha(int color, float factor) {
        int a = Math.round(Color.alpha(color) * factor);
        return Color.argb(Math.max(0, Math.min(255, a)), Color.red(color), Color.green(color), Color.blue(color));
    }
}
