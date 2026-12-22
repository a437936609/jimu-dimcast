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
        int minL = Integer.MAX_VALUE;
        int minT = Integer.MAX_VALUE;
        int maxR = Integer.MIN_VALUE;
        int maxB = Integer.MIN_VALUE;
        boolean any = false;

        for (DimThemeModel.LayerSpec layer : layers) {
            if (!DimTemplateBinder.matches(layer.when, snap)) {
                continue;
            }
            if (isLyricEmptyAndSuppressed(layer, snap)) {
                continue;
            }
            int lx = layer.x;
            int ly = layer.y;
            int lw = layer.w;
            int lh = layer.h;
            if (snap.crossViewShowing && layer.crossViewAdjust != null) {
                if (layer.crossViewAdjust.x != null) lx = layer.crossViewAdjust.x;
                if (layer.crossViewAdjust.y != null) ly = layer.crossViewAdjust.y;
                if (layer.crossViewAdjust.w != null) lw = layer.crossViewAdjust.w;
                if (layer.crossViewAdjust.h != null) lh = layer.crossViewAdjust.h;
            }
            if (lw <= 0 || lh <= 0) {
                continue;
            }
            int pad = Math.max(0, padPx) + (int) Math.ceil(layer.borderWidth);
            int l = lx + snap.offsetX - pad;
            int t = ly + snap.offsetY - pad;
            int r = lx + lw + snap.offsetX + pad;
            int b = ly + lh + snap.offsetY + pad;
            if (l < minL) minL = l;
            if (t < minT) minT = t;
            if (r > maxR) maxR = r;
            if (b > maxB) maxB = b;
            any = true;
        }

        if (!any) {
            return EMPTY;
        }
        int clampedL = Math.max(0, Math.min(canvasW, minL));
        int clampedT = Math.max(0, Math.min(canvasH, minT));
        int clampedR = Math.max(0, Math.min(canvasW, maxR));
        int clampedB = Math.max(0, Math.min(canvasH, maxB));
        int w = clampedR - clampedL;
        int h = clampedB - clampedT;
        if (w <= 0 || h <= 0) {
            return EMPTY;
        }
        return new Bounds(clampedL, clampedT, w, h);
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
