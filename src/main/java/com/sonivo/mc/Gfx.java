package com.sonivo.mc;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** Small drawing helpers: colours, pixel-art icons, text fitting. */
final class Gfx {
    private Gfx() {}

    static final String[] HEART = {
            ".##.##.",
            "#######",
            "#######",
            ".#####.",
            "..###..",
            "...#..."
    };
    static final String[] PLAY = {
            "#.....",
            "##....",
            "###...",
            "####..",
            "#####.",
            "####..",
            "###...",
            "##....",
            "#....."
    };
    static final String[] PAUSE = {
            "###.###", "###.###", "###.###", "###.###", "###.###",
            "###.###", "###.###", "###.###", "###.###"
    };
    static final String[] NEXT = {
            "#.....##",
            "##....##",
            "###...##",
            "####..##",
            "#####.##",
            "####..##",
            "###...##",
            "##....##",
            "#.....##"
    };
    static final String[] PREV = {
            "##.....#",
            "##....##",
            "##...###",
            "##..####",
            "##.#####",
            "##..####",
            "##...###",
            "##....##",
            "##.....#"
    };

    static int alpha(int argb, int a) {
        return (argb & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        int r = (int) (ar + (br - ar) * t), g = (int) (ag + (bg - ag) * t), bl = (int) (ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** h, s, v in 0..1 */
    static int hsv(float h, float s, float v) {
        h = h - (float) Math.floor(h);
        float c = v * s;
        float hp = h * 6f;
        float x = c * (1f - Math.abs(hp % 2f - 1f));
        float m = v - c;
        float r = 0, g = 0, b = 0;
        switch ((int) hp) {
            case 0: r = c; g = x; break;
            case 1: r = x; g = c; break;
            case 2: g = c; b = x; break;
            case 3: g = x; b = c; break;
            case 4: r = x; b = c; break;
            default: r = c; b = x; break;
        }
        int ri = (int) ((r + m) * 255f), gi = (int) ((g + m) * 255f), bi = (int) ((b + m) * 255f);
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }

    /** Every song gets its own colour, like in the web app. */
    static int accent(Track t) {
        int h = Math.floorMod((t.title + "|" + t.artist).hashCode(), 360);
        return hsv(h / 360f, 0.55f, 1f);
    }

    static String time(int sec) {
        if (sec < 0) sec = 0;
        return (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60);
    }

    static String fit(TextRenderer tr, String s, int maxW) {
        if (s == null) return "";
        if (maxW <= 0) return "";
        if (tr.getWidth(s) <= maxW) return s;
        String dots = "...";
        int dw = tr.getWidth(dots);
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (tr.getWidth(s.substring(0, mid)) + dw <= maxW) lo = mid; else hi = mid - 1;
        }
        return lo == 0 ? dots : s.substring(0, lo).stripTrailing() + dots;
    }

    /** Draws '#' cells of a bitmap as 1 GUI-pixel squares, merging horizontal runs. */
    static void bitmap(DrawContext c, String[] rows, int x, int y, int color) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            int start = -1;
            for (int i = 0; i <= row.length(); i++) {
                boolean on = i < row.length() && row.charAt(i) == '#';
                if (on && start < 0) start = i;
                if (!on && start >= 0) {
                    c.fill(x + start, y + r, x + i, y + r + 1, color);
                    start = -1;
                }
            }
        }
    }
}
