package com.uestcit.jimu.dimcast.theme;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import java.util.List;

/**
 * Computes the minimal union bounding box for visible {@code mapOverlayMode} layers
 * so SurfaceFlinger allocates a tight gralloc buffer (~0.5 MB instead of 16.2 MB).
 */
public final class TightBoundsCalculator {
    public static final class Bounds {
        public final int x;
        public final int y;
        public final int w;
        public final int h;

        public Bounds(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        public boolean isEmpty() {
            return w <= 0 || h <= 0;
        }
    }

    public static final Bounds EMPTY = new Bounds(0, 0, 0, 0);

    private TightBoundsCalculator() {}

    public static Bounds compute(
            List<DimThemeModel.LayerSpec> layers,
            DimDataSnapshot snap,
            int canvasW,
            int canvasH,
            int padPx) {
        if (layers == null || layers.isEmpty() || snap == null) {
            return EMPTY;
        }
        int[] acc = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, 0};
        accumulate(layers, snap, 0, 0, padPx, acc);
        if (acc[4] == 0) {
            return EMPTY;
        }
        int clampedL = Math.max(0, Math.min(canvasW, acc[0]));
        int clampedT = Math.max(0, Math.min(canvasH, acc[1]));
        int clampedR = Math.max(0, Math.min(canvasW, acc[2]));
        int clampedB = Math.max(0, Math.min(canvasH, acc[3]));
        int w = clampedR - clampedL;
        int h = clampedB - clampedT;
        if (w <= 0 || h <= 0) {
            return EMPTY;
        }
        return new Bounds(clampedL, clampedT, w, h);
    }

    private static void accumulate(
            List<DimThemeModel.LayerSpec> layers,
            DimDataSnapshot snap,
            int originX,
            int originY,
            int padPx,
            int[] acc) {
        if (layers == null || layers.isEmpty()) return;
        for (DimThemeModel.LayerSpec layer : layers) {
            if (layer == null || layer.hidden) continue;
            if (!DimTemplateBinder.matches(layer.when, snap)) continue;
            if (isLyricEmptyAndSuppressed(layer, snap)) continue;
            int lx = originX + layer.x;
            int ly = originY + layer.y;
            int lw = layer.w;
            int lh = layer.h;
            if (snap.crossViewShowing && layer.crossViewAdjust != null) {
                if (layer.crossViewAdjust.x != null) lx = originX + layer.crossViewAdjust.x;
                if (layer.crossViewAdjust.y != null) ly = originY + layer.crossViewAdjust.y;
                if (layer.crossViewAdjust.w != null) lw = layer.crossViewAdjust.w;
                if (layer.crossViewAdjust.h != null) lh = layer.crossViewAdjust.h;
            }
            if ("group".equals(layer.type)) {
                boolean paintsBox = (!layer.background.isEmpty() || (!layer.borderColor.isEmpty() && layer.borderWidth > 0f))
                        && lw > 0 && lh > 0;
                if (paintsBox) {
                    int pad = Math.max(0, padPx) + (int) Math.ceil(layer.borderWidth);
                    int l = lx + snap.offsetX - pad;
                    int t = ly + snap.offsetY - pad;
                    int r = lx + lw + snap.offsetX + pad;
                    int b = ly + lh + snap.offsetY + pad;
                    if (l < acc[0]) acc[0] = l;
                    if (t < acc[1]) acc[1] = t;
                    if (r > acc[2]) acc[2] = r;
                    if (b > acc[3]) acc[3] = b;
                    acc[4] = 1;
                }
                accumulate(layer.children, snap, lx, ly, padPx, acc);
                continue;
            }
            if (lw <= 0 || lh <= 0) continue;
            int pad = Math.max(0, padPx) + (int) Math.ceil(layer.borderWidth);
            int l = lx + snap.offsetX - pad;
            int t = ly + snap.offsetY - pad;
            int r = lx + lw + snap.offsetX + pad;
            int b = ly + lh + snap.offsetY + pad;
            if (l < acc[0]) acc[0] = l;
            if (t < acc[1]) acc[1] = t;
            if (r > acc[2]) acc[2] = r;
            if (b > acc[3]) acc[3] = b;
            acc[4] = 1;
        }
    }

    private static boolean isLyricEmptyAndSuppressed(DimThemeModel.LayerSpec layer, DimDataSnapshot snap) {
        if (!"lyric".equals(layer.type)) {
            return false;
        }
        boolean hasLyric = !snap.lyricCurr.isEmpty();
        boolean hasFallback = layer.showTitleWhenNoLyric && !snap.title.isEmpty();
        return !hasLyric && !hasFallback;
    }
}
