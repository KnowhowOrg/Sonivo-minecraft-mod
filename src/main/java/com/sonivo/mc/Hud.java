package com.sonivo.mc;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

/** Small "now playing" card in the top-left corner while a song plays. */
final class Hud {
    private static final float[] smooth = new float[AudioPlayer.BANDS];

    private Hud() {}

    static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.currentScreen instanceof SonivoScreen) return;
        AudioPlayer pl = AudioPlayer.I;
        Track t = pl.current();
        if (t == null || !Library.hud()) return;

        TextRenderer tr = mc.textRenderer;
        int accent = Gfx.accent(t);
        int x = 6, y = 6, w = 160, h = 30;

        ctx.fill(x, y, x + w, y + h, 0xB00E0E14);
        ctx.fill(x, y, x + 2, y + h, accent);

        // visualizer (12 bars made of band pairs)
        float[] raw = pl.bands();
        boolean live = !pl.isPaused() && !pl.isLoading();
        int bx = x + w - 6 - 12 * 3;
        for (int i = 0; i < 12; i++) {
            float target = live ? (raw[i * 2] + raw[i * 2 + 1]) * 0.5f : 0f;
            float c = smooth[i];
            smooth[i] = target > c ? c + (target - c) * 0.6f : c + (target - c) * 0.15f;
            int bh = 1 + (int) (smooth[i] * 14);
            ctx.fill(bx + i * 3, y + 17 - bh, bx + i * 3 + 2, y + 17, Gfx.mix(accent, 0xFFFFFFFF, smooth[i] * 0.5f));
        }

        int textMax = bx - (x + 8) - 4;
        ctx.drawTextWithShadow(tr, Gfx.fit(tr, t.title, textMax), x + 8, y + 4, 0xFFFFFFFF);
        String sub;
        if (pl.isLoading()) sub = "Buffering...";
        else if (pl.isPaused()) sub = "Paused  -  " + t.artist;
        else sub = t.artist;
        ctx.drawTextWithShadow(tr, Gfx.fit(tr, sub, textMax), x + 8, y + 15, 0xFFA0A0B0);

        ctx.fill(x + 2, y + h - 2, x + w, y + h, 0x40FFFFFF);
        if (t.duration > 0) {
            float f = (float) Math.max(0.0, Math.min(1.0, pl.pos() / t.duration));
            ctx.fill(x + 2, y + h - 2, x + 2 + (int) ((w - 2) * f), y + h, accent);
        }
    }
}
