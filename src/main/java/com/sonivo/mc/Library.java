package com.sonivo.mc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Saved settings, liked songs and play history (config/sonivo.json). */
final class Library {
    private static final Logger LOG = LoggerFactory.getLogger("sonivo");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Data {
        float volume = 0.7f;
        boolean hud = true;
        boolean shuffle = false;
        int repeat = 0; // 0 off, 1 one, 2 all
        List<Track> likes = new ArrayList<>();
        List<Track> recent = new ArrayList<>();
    }

    private static Data d = new Data();

    private Library() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("sonivo.json");
    }

    static synchronized void load() {
        try {
            Path f = file();
            if (Files.exists(f)) {
                Data x = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Data.class);
                if (x != null) {
                    if (x.likes == null) x.likes = new ArrayList<>();
                    if (x.recent == null) x.recent = new ArrayList<>();
                    x.volume = Math.max(0f, Math.min(1f, x.volume));
                    d = x;
                }
            }
        } catch (Exception e) {
            LOG.warn("Could not read sonivo.json, starting fresh: {}", e.toString());
            d = new Data();
        }
    }

    private static void save() {
        try {
            Files.writeString(file(), GSON.toJson(d), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOG.warn("Could not save sonivo.json: {}", e.toString());
        }
    }

    static synchronized float volume() { return d.volume; }
    static synchronized void setVolume(float v) { d.volume = Math.max(0f, Math.min(1f, v)); }
    static synchronized void commitVolume() { save(); }

    static synchronized boolean hud() { return d.hud; }
    static synchronized void setHud(boolean v) { d.hud = v; save(); }

    static synchronized boolean shuffle() { return d.shuffle; }
    static synchronized void setShuffle(boolean v) { d.shuffle = v; save(); }

    static synchronized int repeat() { return d.repeat; }
    static synchronized void setRepeat(int v) { d.repeat = ((v % 3) + 3) % 3; save(); }

    static synchronized List<Track> likes() { return new ArrayList<>(d.likes); }
    static synchronized List<Track> recent() { return new ArrayList<>(d.recent); }

    static synchronized boolean isLiked(String id) {
        for (Track t : d.likes) if (t.id.equals(id)) return true;
        return false;
    }

    static synchronized void toggleLike(Track t) {
        for (int i = 0; i < d.likes.size(); i++) {
            if (d.likes.get(i).id.equals(t.id)) {
                d.likes.remove(i);
                save();
                return;
            }
        }
        d.likes.add(0, new Track(t.id, t.title, t.artist, t.duration));
        save();
    }

    static synchronized void addRecent(Track t) {
        d.recent.removeIf(x -> x.id.equals(t.id));
        d.recent.add(0, new Track(t.id, t.title, t.artist, t.duration));
        while (d.recent.size() > 40) d.recent.remove(d.recent.size() - 1);
        save();
    }
}
