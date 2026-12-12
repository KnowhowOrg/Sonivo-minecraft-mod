package com.sonivo.mc;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** The Sonivo window: search box, song lists, and the player with a live visualizer. */
final class SonivoScreen extends Screen {
    private enum Tab {
        HOME("Trending"), SEARCH("Search"), LIKED("Liked"), QUEUE("Queue"), RECENT("Recent");
        final String label;
        Tab(String label) { this.label = label; }
    }

    private record Btn(String id, int x1, int y1, int x2, int y2) {
        boolean in(double x, double y) { return x >= x1 && x < x2 && y >= y1 && y < y2; }
    }

    // state that survives closing and re-opening the window
    private static volatile List<Track> homeCache;
    private static volatile long homeAt;
    private static volatile boolean loadingHome;
    private static volatile String errHome;
    private static volatile List<Track> results = List.of();
    private static volatile String lastQueryRun = "";
    private static volatile boolean loadingSearch;
    private static volatile String errSearch;
    private static Tab lastTab = Tab.HOME;

    private static final int ROW = 22;
    private static final int MUTED = 0xFF8A8A99;
    private static final int TEXT = 0xFFEDEDF2;

    private Tab tab = lastTab;
    private String query = "";
    private int selected = 0;
    private double scroll = 0;
    private boolean dragVol = false;
    private final long openedAt = System.currentTimeMillis();
    private final float[] shown = new float[AudioPlayer.BANDS];
    private final List<Btn> btns = new ArrayList<>();

    // layout (recomputed every frame)
    private int px, py, pw, ph, listX1, listY1, listX2, listY2, fy, volX1, volX2;

    SonivoScreen() {
        super(Text.literal("Sonivo"));
    }

    @Override
    protected void init() {
        loadHome(false);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    // ================================================================= data loading

    private static void loadHome(boolean force) {
        if (loadingHome) return;
        if (!force && homeCache != null && System.currentTimeMillis() - homeAt < 10 * 60_000L) return;
        loadingHome = true;
        errHome = null;
        AudioPlayer.I.io.submit(() -> {
            try {
                homeCache = AudiusApi.trending();
                homeAt = System.currentTimeMillis();
            } catch (Exception e) {
                errHome = e.getMessage() == null ? "network error" : e.getMessage();
            } finally {
                loadingHome = false;
            }
        });
    }

    private void doSearch(String s) {
        tab = Tab.SEARCH;
        lastTab = tab;
        selected = 0;
        scroll = 0;
        lastQueryRun = s;
        loadingSearch = true;
        errSearch = null;
        results = List.of();
        final String qq = s;
        AudioPlayer.I.io.submit(() -> {
            try {
                List<Track> r = AudiusApi.search(qq);
                if (qq.equals(lastQueryRun)) results = r;
            } catch (Exception e) {
                if (qq.equals(lastQueryRun)) errSearch = e.getMessage() == null ? "network error" : e.getMessage();
            } finally {
                if (qq.equals(lastQueryRun)) loadingSearch = false;
            }
        });
    }

    private List<Track> currentList() {
        switch (tab) {
            case HOME: {
                List<Track> h = homeCache;
                return h == null ? List.of() : h;
            }
            case SEARCH: return results;
            case LIKED: return Library.likes();
            case QUEUE: return AudioPlayer.I.queueSnapshot();
            default: return Library.recent();
        }
    }

    // ================================================================= layout helpers

    private void layout() {
        float t = Math.min(1f, (System.currentTimeMillis() - openedAt) / 240f);
        float e = 1f - (float) Math.pow(1f - t, 3);
        pw = Math.min(width - 12, 440);
        ph = Math.min(height - 12, 320);
        px = (width - pw) / 2;
        py = (height - ph) / 2 + (int) ((1f - e) * 16f);
        fy = py + ph - 74;
        listX1 = px + 8;
        listX2 = px + pw - 8;
        listY1 = py + 58;
        listY2 = fy - 4;
    }

    private static boolean over(int mx, int my, int x1, int y1, int x2, int y2) {
        return mx >= x1 && mx < x2 && my >= y1 && my < y2;
    }

    private void txt(DrawContext ctx, String s, int x, int y, int color) {
        ctx.drawTextWithShadow(textRenderer, s, x, y, color);
    }

    private int maxScroll(int n) {
        return Math.max(0, n * ROW - (listY2 - listY1));
    }

    private void ensureVisible() {
        int top = selected * ROW;
        int h = listY2 - listY1;
        if (top < scroll) scroll = top;
        else if (top + ROW > scroll + h) scroll = top + ROW - h;
    }

    // ================================================================= rendering

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        btns.clear();
        layout();

        AudioPlayer pl = AudioPlayer.I;
        Track cur = pl.current();
        int accent = cur != null ? Gfx.accent(cur) : 0xFF8B5CF6;

        // smooth the visualizer on the render side
        float[] raw = pl.bands();
        boolean live = cur != null && !pl.isPaused() && !pl.isLoading();
        for (int i = 0; i < shown.length; i++) {
            float target = live ? raw[i] : 0f;
            float c = shown[i];
            shown[i] = target > c ? c + (target - c) * 0.6f : c + (target - c) * 0.12f;
        }

        // panel
        ctx.fill(px, py, px + pw, py + ph, 0xF2101016);
        ctx.fillGradient(px + 1, py + 2, px + pw - 1, py + 50, Gfx.alpha(accent, 0x34), 0x00000000);
        ctx.drawStrokedRectangle(px, py, pw, ph, 0x40FFFFFF);
        ctx.fill(px, py, px + pw, py + 2, accent);

        // header
        ctx.drawText(textRenderer, Text.literal("SONIVO").formatted(Formatting.BOLD), px + 8, py + 6, accent, true);
        String hint = "Click: play   Right-click: queue   Esc: close";
        txt(ctx, hint, px + pw - 8 - textRenderer.getWidth(hint), py + 6, 0xFF6C6C7A);

        drawTabs(ctx, mx, my, accent);
        drawSearchBox(ctx, accent);
        drawList(ctx, mx, my, accent, cur);
        drawFooter(ctx, mx, my, accent, cur, pl);
    }

    private void drawTabs(DrawContext ctx, int mx, int my, int accent) {
        int x = px + 8, y = py + 18;
        for (Tab t : Tab.values()) {
            String label = t.label;
            if (t == Tab.LIKED) label += " (" + Library.likes().size() + ")";
            if (t == Tab.QUEUE) label += " (" + AudioPlayer.I.queueSnapshot().size() + ")";
            int w = textRenderer.getWidth(label) + 14;
            boolean active = t == tab;
            boolean hov = over(mx, my, x, y, x + w, y + 14);
            if (active) {
                ctx.fill(x, y, x + w, y + 14, Gfx.alpha(accent, 0x30));
                ctx.fill(x, y + 13, x + w, y + 14, accent);
            } else if (hov) {
                ctx.fill(x, y, x + w, y + 14, 0x18FFFFFF);
            }
            txt(ctx, label, x + 7, y + 3, active ? accent : (hov ? 0xFFFFFFFF : 0xFFB0B0BC));
            btns.add(new Btn("tab:" + t.name(), x, y, x + w, y + 14));
            x += w + 3;
        }
    }

    private void drawSearchBox(DrawContext ctx, int accent) {
        int x1 = px + 8, y1 = py + 36, x2 = px + pw - 8, y2 = y1 + 17;
        ctx.fill(x1, y1, x2, y2, 0xFF1A1A22);
        ctx.drawStrokedRectangle(x1, y1, x2 - x1, y2 - y1, Gfx.alpha(accent, 0xA0));
        int maxW = x2 - x1 - 14;
        if (query.isEmpty()) {
            txt(ctx, "Search songs or artists, then press Enter...", x1 + 6, y1 + 4, 0xFF6C6C7A);
        } else {
            String shownText = query;
            while (shownText.length() > 1 && textRenderer.getWidth(shownText) > maxW) {
                shownText = shownText.substring(1);
            }
            txt(ctx, shownText, x1 + 6, y1 + 4, 0xFFFFFFFF);
            if ((System.currentTimeMillis() / 500) % 2 == 0) {
                int cx = x1 + 6 + textRenderer.getWidth(shownText) + 1;
                ctx.fill(cx, y1 + 3, cx + 1, y1 + 13, accent);
            }
            return;
        }
        if ((System.currentTimeMillis() / 500) % 2 == 0) {
            ctx.fill(x1 + 5, y1 + 3, x1 + 6, y1 + 13, accent);
        }
    }

    private String emptyMessage() {
        String dots = ".".repeat((int) ((System.currentTimeMillis() / 350) % 4));
        switch (tab) {
            case HOME:
                if (loadingHome) return "Loading trending" + dots;
                if (errHome != null) return "Couldn't load: " + errHome + "  (click Trending to retry)";
                return "Nothing here yet";
            case SEARCH:
                if (lastQueryRun.isEmpty()) return "Type a song or artist and press Enter";
                if (loadingSearch) return "Searching for \"" + lastQueryRun + "\"" + dots;
                if (errSearch != null) return "Search failed: " + errSearch;
                return "No results for \"" + lastQueryRun + "\"";
            case LIKED: return "Click the heart on any song to save it here";
            case QUEUE: return "Queue is empty - right-click a song to add it";
            default: return "Nothing played yet";
        }
    }

    private void drawList(DrawContext ctx, int mx, int my, int accent, Track playing) {
        List<Track> list = currentList();
        int n = list.size();
        scroll = Math.max(0, Math.min(scroll, maxScroll(n)));
        if (selected >= n) selected = Math.max(0, n - 1);

        if (n == 0) {
            String m = emptyMessage();
            int w = textRenderer.getWidth(m);
            int maxW = listX2 - listX1;
            String fitted = Gfx.fit(textRenderer, m, maxW);
            w = textRenderer.getWidth(fitted);
            txt(ctx, fitted, (px + pw / 2) - w / 2, listY1 + (listY2 - listY1) / 2 - 4, MUTED);
            return;
        }

        int queueIdx = tab == Tab.QUEUE ? AudioPlayer.I.queueIndex() : -1;
        ctx.enableScissor(listX1, listY1, listX2, listY2);
        for (int i = 0; i < n; i++) {
            int ry = listY1 + i * ROW - (int) scroll;
            if (ry + ROW < listY1 || ry > listY2) continue;
            Track t = list.get(i);
            int right = listX2 - 6;
            boolean isCur = tab == Tab.QUEUE ? i == queueIdx && playing != null
                    : playing != null && playing.id.equals(t.id);
            boolean hov = over(mx, my, listX1, Math.max(ry, listY1), right, Math.min(ry + ROW, listY2));

            if (isCur) ctx.fill(listX1, ry, right, ry + ROW - 1, Gfx.alpha(accent, 0x2A));
            else if (hov) ctx.fill(listX1, ry, right, ry + ROW - 1, 0x22FFFFFF);
            else if (i == selected) ctx.fill(listX1, ry, right, ry + ROW - 1, 0x12FFFFFF);
            if (isCur) ctx.fill(listX1, ry, listX1 + 2, ry + ROW - 1, accent);

            // left slot: animated bars for the playing song, number otherwise
            if (isCur) {
                for (int b = 0; b < 3; b++) {
                    int bh = 2 + (int) (shown[2 + b * 5] * 9f);
                    ctx.fill(listX1 + 6 + b * 3, ry + 16 - bh, listX1 + 8 + b * 3, ry + 16, accent);
                }
            } else {
                txt(ctx, String.valueOf(i + 1), listX1 + 6, ry + 7, 0xFF5E5E6E);
            }

            // heart
            boolean liked = Library.isLiked(t.id);
            boolean heartHov = hov && mx >= right - 22;
            int heartColor = liked ? 0xFFFF4D6D : (heartHov ? 0xFFB0B0BC : 0xFF4A4A58);
            Gfx.bitmap(ctx, Gfx.HEART, right - 16, ry + 8, heartColor);

            // duration
            String ds = t.duration > 0 ? Gfx.time(t.duration) : "";
            int dw = textRenderer.getWidth(ds);
            if (!ds.isEmpty()) txt(ctx, ds, right - 24 - dw, ry + 7, MUTED);

            int tx = listX1 + 24;
            int maxW = right - 28 - dw - tx;
            txt(ctx, Gfx.fit(textRenderer, t.title, maxW), tx, ry + 3, isCur ? accent : TEXT);
            txt(ctx, Gfx.fit(textRenderer, t.artist, maxW), tx, ry + 12, MUTED);
        }
        ctx.disableScissor();

        // scrollbar
        int ms = maxScroll(n);
        if (ms > 0) {
            int trackH = listY2 - listY1;
            int thumbH = Math.max(12, (int) ((double) trackH * trackH / (n * ROW)));
            int thumbY = listY1 + (int) ((trackH - thumbH) * (scroll / ms));
            ctx.fill(listX2 - 3, listY1, listX2 - 1, listY2, 0x18FFFFFF);
            ctx.fill(listX2 - 3, thumbY, listX2 - 1, thumbY + thumbH, Gfx.alpha(accent, 0xC0));
        }
    }

    private void drawFooter(DrawContext ctx, int mx, int my, int accent, Track cur, AudioPlayer pl) {
        int x1 = px + 8, x2 = px + pw - 8;
        ctx.fill(px + 6, fy, px + pw - 6, fy + 1, 0x30FFFFFF);

        // ---- row A: title / artist / time
        int ay = fy + 6;
        if (cur == null) {
            txt(ctx, "Nothing playing", x1, ay, MUTED);
        } else {
            String time = pl.isLoading() ? "Buffering" + ".".repeat((int) ((System.currentTimeMillis() / 350) % 4))
                    : Gfx.time((int) pl.pos()) + " / " + (cur.duration > 0 ? Gfx.time(cur.duration) : "--:--");
            int tw = textRenderer.getWidth("Buffering...");
            tw = Math.max(tw, textRenderer.getWidth(time));
            txt(ctx, time, x2 - textRenderer.getWidth(time), ay, MUTED);
            int avail = (x2 - x1) - tw - 10;
            String title = Gfx.fit(textRenderer, cur.title, (int) (avail * 0.65));
            txt(ctx, title, x1, ay, accent);
            int ax = x1 + textRenderer.getWidth(title) + 8;
            txt(ctx, Gfx.fit(textRenderer, cur.artist, x1 + avail - ax), ax, ay, MUTED);
        }
        if (!pl.status().isEmpty()) {
            String s = Gfx.fit(textRenderer, pl.status(), x2 - x1);
            ctx.fill(x1, ay - 2, x2, ay + 10, 0xFF101016);
            txt(ctx, s, x1, ay, 0xFFFF6B6B);
        }

        // ---- row B: progress bar (display only)
        int by = fy + 20;
        ctx.fill(x1, by, x2, by + 4, 0x30FFFFFF);
        if (cur != null && cur.duration > 0) {
            float f = (float) Math.max(0.0, Math.min(1.0, pl.pos() / cur.duration));
            int fx = x1 + (int) ((x2 - x1) * f);
            ctx.fill(x1, by, fx, by + 4, accent);
            ctx.fill(fx - 1, by - 1, fx + 1, by + 5, 0xFFFFFFFF);
        }

        // ---- row C: controls
        int cy = fy + 28;
        int cx = px + pw / 2;

        // shuffle / loop pills
        boolean shuf = Library.shuffle();
        pill(ctx, mx, my, "shuf", "Shuffle", cx - 106, cy + 1, 46, shuf, accent);
        int rep = Library.repeat();
        String repLabel = rep == 0 ? "Loop: off" : rep == 1 ? "Loop: one" : "Loop: all";
        pill(ctx, mx, my, "rep", repLabel, cx + 58, cy + 1, 54, rep != 0, accent);

        // prev / play / next
        icon(ctx, mx, my, "prev", Gfx.PREV, cx - 40, cy + 2, 14, 12);
        boolean playing = cur != null && !pl.isPaused();
        int bx1 = cx - 11, by1 = cy - 1, bx2 = cx + 11, by2 = cy + 17;
        boolean playHov = over(mx, my, bx1, by1, bx2, by2);
        ctx.fill(bx1, by1, bx2, by2, playHov ? Gfx.mix(accent, 0xFFFFFFFF, 0.25f) : accent);
        if (playing) Gfx.bitmap(ctx, Gfx.PAUSE, cx - 3, cy + 3, 0xFF101016);
        else Gfx.bitmap(ctx, Gfx.PLAY, cx - 3, cy + 3, 0xFF101016);
        btns.add(new Btn("play", bx1, by1, bx2, by2));
        icon(ctx, mx, my, "next", Gfx.NEXT, cx + 26, cy + 2, 14, 12);

        // HUD toggle (left)
        pill(ctx, mx, my, "hud", Library.hud() ? "HUD: on" : "HUD: off", x1, cy + 1, 48, Library.hud(), accent);

        // volume (right)
        volX2 = x2;
        volX1 = x2 - 60;
        txt(ctx, "Vol", volX1 - 20, cy + 4, MUTED);
        int vy = cy + 7;
        ctx.fill(volX1, vy, volX2, vy + 4, 0x30FFFFFF);
        int vx = volX1 + (int) ((volX2 - volX1) * pl.volume());
        ctx.fill(volX1, vy, vx, vy + 4, accent);
        ctx.fill(vx - 1, vy - 2, vx + 2, vy + 6, 0xFFFFFFFF);
        btns.add(new Btn("vol", volX1 - 2, cy, volX2 + 3, cy + 16));

        // ---- visualizer strip
        int baseY = py + ph - 6;
        int maxH = 22;
        int n = AudioPlayer.BANDS;
        int total = x2 - x1;
        int gap = 1;
        int bw = Math.max(2, (total - (n - 1) * gap) / n);
        int used = n * bw + (n - 1) * gap;
        int startX = x1 + (total - used) / 2;
        for (int i = 0; i < n; i++) {
            int h = 1 + (int) (shown[i] * maxH);
            int col = Gfx.mix(accent, 0xFFFFFFFF, shown[i] * 0.55f);
            int bx = startX + i * (bw + gap);
            ctx.fill(bx, baseY - h, bx + bw, baseY, Gfx.alpha(col, cur == null ? 0x40 : 0xE0));
        }
    }

    private void pill(DrawContext ctx, int mx, int my, String id, String label, int x, int y, int w, boolean on, int accent) {
        boolean hov = over(mx, my, x, y, x + w, y + 14);
        ctx.fill(x, y, x + w, y + 14, on ? Gfx.alpha(accent, 0x40) : (hov ? 0x28FFFFFF : 0x16FFFFFF));
        if (on) ctx.drawStrokedRectangle(x, y, w, 14, Gfx.alpha(accent, 0xA0));
        String f = Gfx.fit(textRenderer, label, w - 4);
        txt(ctx, f, x + (w - textRenderer.getWidth(f)) / 2, y + 3, on ? accent : (hov ? 0xFFFFFFFF : 0xFFB0B0BC));
        btns.add(new Btn(id, x, y, x + w, y + 14));
    }

    private void icon(DrawContext ctx, int mx, int my, String id, String[] bmp, int x, int y, int w, int h) {
        boolean hov = over(mx, my, x, y, x + w, y + h);
        if (hov) ctx.fill(x - 1, y - 2, x + w + 1, y + h + 2, 0x20FFFFFF);
        Gfx.bitmap(ctx, bmp, x + (w - bmp[0].length()) / 2, y + (h - bmp.length) / 2 + 1, hov ? 0xFFFFFFFF : 0xFFC8C8D2);
        btns.add(new Btn(id, x, y, x + w, y + h));
    }

    // ================================================================= input

    private void handleBtn(Btn b, double mx) {
        String id = b.id();
        if (id.startsWith("tab:")) {
            Tab t = Tab.valueOf(id.substring(4));
            if (t == tab && t == Tab.HOME) loadHome(true);
            tab = t;
            lastTab = t;
            selected = 0;
            scroll = 0;
            return;
        }
        AudioPlayer pl = AudioPlayer.I;
        switch (id) {
            case "prev": pl.prev(); break;
            case "next": pl.next(); break;
            case "play": pl.toggle(); break;
            case "shuf": Library.setShuffle(!Library.shuffle()); break;
            case "rep": Library.setRepeat(Library.repeat() + 1); break;
            case "hud": Library.setHud(!Library.hud()); break;
            case "vol": dragVol = true; setVolFromX(mx); break;
            default: break;
        }
    }

    private void setVolFromX(double mx) {
        if (volX2 <= volX1) return;
        float v = (float) ((mx - volX1) / (volX2 - volX1));
        AudioPlayer.I.setVolume(v);
    }

    private void activate(int i, int button) {
        List<Track> list = currentList();
        if (i < 0 || i >= list.size()) return;
        selected = i;
        if (tab == Tab.QUEUE) {
            if (button == 1) AudioPlayer.I.removeFromQueue(i);
            else AudioPlayer.I.jumpTo(i);
        } else if (button == 1) {
            AudioPlayer.I.enqueue(list.get(i));
        } else {
            AudioPlayer.I.playList(list, i);
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x(), my = click.y();
        int button = click.button();
        for (Btn b : btns) {
            if (b.in(mx, my)) {
                if (button == 0) handleBtn(b, mx);
                return true;
            }
        }
        if (mx >= listX1 && mx < listX2 && my >= listY1 && my < listY2) {
            int i = (int) ((my - listY1 + scroll) / ROW);
            List<Track> list = currentList();
            if (i >= 0 && i < list.size()) {
                if (mx >= listX2 - 6 - 22 && mx < listX2 - 6 && button == 0) {
                    Library.toggleLike(list.get(i));
                    selected = i;
                } else {
                    activate(i, button);
                }
            }
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (dragVol) {
            setVolFromX(click.x());
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (dragVol) {
            dragVol = false;
            Library.commitVolume();
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        int n = currentList().size();
        scroll = Math.max(0, Math.min(scroll - vertical * ROW, maxScroll(n)));
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (input.isEscape()) {
            close();
            return true;
        }
        if (input.isEnter()) {
            if (input.hasCtrl()) {
                AudioPlayer.I.toggle();
                return true;
            }
            String q = query.trim();
            if (!q.isEmpty() && !(tab == Tab.SEARCH && q.equals(lastQueryRun))) {
                doSearch(q);
            } else {
                activate(selected, 0);
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            if (input.hasCtrl()) query = "";
            else if (!query.isEmpty()) query = query.substring(0, query.length() - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_DELETE) {
            query = "";
            return true;
        }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            int n = currentList().size();
            if (n > 0) {
                selected = Math.max(0, Math.min(n - 1, selected + (key == GLFW.GLFW_KEY_UP ? -1 : 1)));
                ensureVisible();
            }
            return true;
        }
        if (input.hasCtrl() && key == GLFW.GLFW_KEY_RIGHT) {
            AudioPlayer.I.next();
            return true;
        }
        if (input.hasCtrl() && key == GLFW.GLFW_KEY_LEFT) {
            AudioPlayer.I.prev();
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            Tab[] all = Tab.values();
            int dir = input.hasShift() ? -1 : 1;
            tab = all[Math.floorMod(tab.ordinal() + dir, all.length)];
            lastTab = tab;
            selected = 0;
            scroll = 0;
            return true;
        }
        if (input.hasCtrl() && key == GLFW.GLFW_KEY_V && client != null) {
            String clip = client.keyboard.getClipboard();
            if (clip != null) appendText(clip);
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (!input.isValidChar()) return false;
        // swallow the character that belongs to the key press that opened this screen
        if (System.currentTimeMillis() - openedAt < 150) {
            int cp = input.codepoint();
            if (cp == 'p' || cp == 'P') return true;
        }
        appendText(input.asString());
        return true;
    }

    private void appendText(String s) {
        StringBuilder sb = new StringBuilder(query);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t') c = ' ';
            if (Character.isISOControl(c)) continue;
            if (sb.length() >= 80) break;
            sb.append(c);
        }
        query = sb.toString();
    }
}
