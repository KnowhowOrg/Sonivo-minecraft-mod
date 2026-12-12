package com.sonivo.mc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Talks to the free, key-less Audius public API (search, trending, MP3 stream). */
final class AudiusApi {
    private static final String APP = "SonivoMinecraft";
    private static final String UA = "Sonivo-Minecraft/1.0";
    private static final String[] FALLBACK = {
            "https://discoveryprovider.audius.co",
            "https://discoveryprovider2.audius.co",
            "https://discoveryprovider3.audius.co"
    };

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    private static List<String> hosts = new ArrayList<>();
    private static long hostsAt;

    private AudiusApi() {}

    private static synchronized List<String> hosts() {
        long now = System.currentTimeMillis();
        if (hosts.isEmpty() || now - hostsAt > 20 * 60_000L) {
            List<String> fresh = new ArrayList<>();
            try {
                HttpRequest r = HttpRequest.newBuilder(URI.create("https://api.audius.co"))
                        .timeout(Duration.ofSeconds(8)).header("User-Agent", UA).build();
                HttpResponse<String> res = HTTP.send(r, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 200) {
                    JsonArray a = JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("data");
                    for (JsonElement e : a) {
                        String h = e.getAsString();
                        while (h.endsWith("/")) h = h.substring(0, h.length() - 1);
                        if (h.startsWith("https://")) fresh.add(h);
                    }
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (Exception ignored) {
                // fall back to the built-in list
            }
            Collections.shuffle(fresh);
            for (String f : FALLBACK) if (!fresh.contains(f)) fresh.add(f);
            hosts = fresh;
            hostsAt = now;
        }
        return new ArrayList<>(hosts);
    }

    private static synchronized void forgetHosts() {
        hostsAt = 0;
    }

    private static JsonObject getJson(String path) throws IOException {
        IOException last = null;
        int tries = 0;
        for (String h : hosts()) {
            if (tries++ >= 4) break;
            try {
                HttpRequest r = HttpRequest.newBuilder(URI.create(h + path))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", UA).header("Accept", "application/json").build();
                HttpResponse<String> res = HTTP.send(r, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() / 100 != 2) {
                    last = new IOException("server answered " + res.statusCode());
                    continue;
                }
                return JsonParser.parseString(res.body()).getAsJsonObject();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            } catch (IOException e) {
                last = e;
            } catch (RuntimeException e) {
                last = new IOException("bad response");
            }
        }
        forgetHosts();
        throw last != null ? last : new IOException("no servers reachable");
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    static List<Track> search(String query) throws IOException {
        return parse(getJson("/v1/tracks/search?query=" + enc(query) + "&limit=30&app_name=" + APP));
    }

    static List<Track> trending() throws IOException {
        return parse(getJson("/v1/tracks/trending?limit=30&app_name=" + APP));
    }

    /** Opens the MP3 byte stream of a track. Caller must close it. */
    static InputStream openStream(String id) throws IOException {
        IOException last = null;
        int tries = 0;
        for (String h : hosts()) {
            if (tries++ >= 4) break;
            try {
                HttpRequest r = HttpRequest.newBuilder(
                                URI.create(h + "/v1/tracks/" + enc(id) + "/stream?app_name=" + APP))
                        .timeout(Duration.ofSeconds(15)).header("User-Agent", UA).build();
                HttpResponse<InputStream> res = HTTP.send(r, HttpResponse.BodyHandlers.ofInputStream());
                if (res.statusCode() / 100 == 2) return res.body();
                try { res.body().close(); } catch (IOException ignored) {}
                last = new IOException("stream answered " + res.statusCode());
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            } catch (IOException e) {
                last = e;
            }
        }
        forgetHosts();
        throw last != null ? last : new IOException("no servers reachable");
    }

    private static List<Track> parse(JsonObject root) {
        List<Track> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JsonElement data = root.get("data");
        if (data == null || !data.isJsonArray()) return out;
        for (JsonElement el : data.getAsJsonArray()) {
            if (!el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            String id = str(o, "id");
            if (id.isEmpty() || !seen.add(id)) continue;
            JsonElement stream = o.get("is_streamable");
            if (stream != null && stream.isJsonPrimitive() && !stream.getAsBoolean()) continue;
            String title = str(o, "title");
            if (title.isEmpty()) title = "Untitled";
            String artist = "Unknown artist";
            JsonElement u = o.get("user");
            if (u != null && u.isJsonObject()) {
                String n = str(u.getAsJsonObject(), "name");
                if (!n.isEmpty()) artist = n;
            }
            int dur = 0;
            JsonElement d = o.get("duration");
            if (d != null && d.isJsonPrimitive()) {
                try { dur = d.getAsInt(); } catch (RuntimeException ignored) {}
            }
            out.add(new Track(id, title, artist, dur));
        }
        return out;
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull() || !e.isJsonPrimitive()) return "";
        return e.getAsString();
    }
}
