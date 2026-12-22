package com.uestcit.jimu.dimcast.display;

import android.graphics.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight zero-dependency SVG path parser supporting M/m, L/l, H/h, V/v, C/c, Q/q, Z/z.
 * Used for both theme {@code svg_path} layers and {@code dim-geometry.json} curved DIM outlines.
 */
public final class SvgPathParser {
    private SvgPathParser() {}

    public static Path parse(String pathData) {
        Path path = new Path();
        if (pathData == null || pathData.isEmpty()) {
            return path;
        }
        List<String> tokens = tokenize(pathData);
        int idx = 0;
        char cmd = 0;
        float cx = 0f, cy = 0f, sx = 0f, sy = 0f;

        while (idx < tokens.size()) {
            String tok = tokens.get(idx);
            if (isCommand(tok)) {
                cmd = tok.charAt(0);
                idx++;
                if (cmd == 'Z' || cmd == 'z') {
                    path.close();
                    cx = sx;
                    cy = sy;
                }
                continue;
            }
            try {
                switch (cmd) {
                    case 'M':
                        cx = nextFloat(tokens, idx++);
                        cy = nextFloat(tokens, idx++);
                        path.moveTo(cx, cy);
                        sx = cx;
                        sy = cy;
                        cmd = 'L';
                        break;
                    case 'm':
                        cx += nextFloat(tokens, idx++);
                        cy += nextFloat(tokens, idx++);
                        path.moveTo(cx, cy);
                        sx = cx;
                        sy = cy;
                        cmd = 'l';
                        break;
                    case 'L':
                        cx = nextFloat(tokens, idx++);
                        cy = nextFloat(tokens, idx++);
                        path.lineTo(cx, cy);
                        break;
                    case 'l':
                        cx += nextFloat(tokens, idx++);
                        cy += nextFloat(tokens, idx++);
                        path.lineTo(cx, cy);
                        break;
                    case 'H':
                        cx = nextFloat(tokens, idx++);
                        path.lineTo(cx, cy);
                        break;
                    case 'h':
                        cx += nextFloat(tokens, idx++);
                        path.lineTo(cx, cy);
                        break;
                    case 'V':
                        cy = nextFloat(tokens, idx++);
                        path.lineTo(cx, cy);
                        break;
                    case 'v':
                        cy += nextFloat(tokens, idx++);
                        path.lineTo(cx, cy);
                        break;
                    case 'C': {
                        float x1 = nextFloat(tokens, idx++);
                        float y1 = nextFloat(tokens, idx++);
                        float x2 = nextFloat(tokens, idx++);
                        float y2 = nextFloat(tokens, idx++);
                        cx = nextFloat(tokens, idx++);
                        cy = nextFloat(tokens, idx++);
                        path.cubicTo(x1, y1, x2, y2, cx, cy);
                        break;
                    }
                    case 'c': {
                        float x1 = cx + nextFloat(tokens, idx++);
                        float y1 = cy + nextFloat(tokens, idx++);
                        float x2 = cx + nextFloat(tokens, idx++);
                        float y2 = cy + nextFloat(tokens, idx++);
                        cx += nextFloat(tokens, idx++);
                        cy += nextFloat(tokens, idx++);
                        path.cubicTo(x1, y1, x2, y2, cx, cy);
                        break;
                    }
                    case 'Q': {
                        float x1 = nextFloat(tokens, idx++);
                        float y1 = nextFloat(tokens, idx++);
                        cx = nextFloat(tokens, idx++);
                        cy = nextFloat(tokens, idx++);
                        path.quadTo(x1, y1, cx, cy);
                        break;
                    }
                    case 'q': {
                        float x1 = cx + nextFloat(tokens, idx++);
                        float y1 = cy + nextFloat(tokens, idx++);
                        cx += nextFloat(tokens, idx++);
                        cy += nextFloat(tokens, idx++);
                        path.quadTo(x1, y1, cx, cy);
                        break;
                    }
                    default:
                        idx++;
                        break;
                }
            } catch (Exception ignored) {
                break;
            }
        }
        return path;
    }

    private static List<String> tokenize(String s) {
        List<String> out = new ArrayList<>();
        int n = s.length();
        int i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (c == ' ' || c == ',' || c == '\t' || c == '\n' || c == '\r') {
                i++;
                continue;
            }
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                out.add(String.valueOf(c));
                i++;
                continue;
            }
            int start = i;
            if (c == '-' || c == '+') i++;
            boolean hasDot = false;
            while (i < n) {
                char d = s.charAt(i);
                if (d >= '0' && d <= '9') {
                    i++;
                } else if (d == '.' && !hasDot) {
                    hasDot = true;
                    i++;
                } else {
                    break;
                }
            }
            if (i > start) {
                out.add(s.substring(start, i));
            } else {
                i++;
            }
        }
        return out;
    }

    private static boolean isCommand(String tok) {
        if (tok.length() != 1) return false;
        char c = tok.charAt(0);
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }

    private static float nextFloat(List<String> tokens, int idx) {
        return Float.parseFloat(tokens.get(idx));
    }
}
