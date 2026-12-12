package com.sonivo.mc;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.BitstreamException;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.DecoderException;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Streams an MP3 from Audius, decodes it with JLayer and plays it through Java Sound.
 * One decoder thread per song; a generation counter cancels stale threads.
 */
final class AudioPlayer {
    static final AudioPlayer I = new AudioPlayer();
    static final int BANDS = 32;
    private static final Logger LOG = LoggerFactory.getLogger("sonivo");

    final ExecutorService io = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "sonivo-worker");
        t.setDaemon(true);
        return t;
    });

    private final List<Track> queue = new ArrayList<>();
    private int index = -1;
    private final Random rnd = new Random();

    private volatile Track current;
    private volatile boolean paused;
    private volatile boolean loading;
    private volatile String status = "";
    private volatile long gen;
    private volatile double pos;
    private volatile float volume = 0.7f;
    private volatile float[] bands = new float[BANDS];
    private volatile InputStream activeIn;
    private volatile int errorStreak;

    private AudioPlayer() {}

    // ------------------------------------------------------------------ state for the UI

    Track current() { return current; }
    boolean isPaused() { return paused; }
    boolean isLoading() { return loading; }
    String status() { return status; }
    double pos() { return pos; }
    float volume() { return volume; }
    float[] bands() { return bands; }

    synchronized List<Track> queueSnapshot() { return new ArrayList<>(queue); }
    synchronized int queueIndex() { return index; }

    void setVolume(float v) {
        volume = Math.max(0f, Math.min(1f, v));
        Library.setVolume(volume);
    }

    // ------------------------------------------------------------------ controls

    synchronized void playList(List<Track> list, int i) {
        if (list == null || list.isEmpty()) return;
        queue.clear();
        queue.addAll(list);
        index = Math.max(0, Math.min(i, queue.size() - 1));
        errorStreak = 0;
        startCurrent();
    }

    synchronized void enqueue(Track t) {
        queue.add(t);
        if (current == null) {
            index = queue.size() - 1;
            errorStreak = 0;
            startCurrent();
        }
    }

    synchronized void jumpTo(int i) {
        if (i < 0 || i >= queue.size()) return;
        index = i;
        errorStreak = 0;
        startCurrent();
    }

    synchronized void removeFromQueue(int i) {
        if (i < 0 || i >= queue.size()) return;
        queue.remove(i);
        if (i < index) {
            index--;
        } else if (i == index) {
            if (queue.isEmpty()) {
                index = -1;
                stop();
            } else {
                index = Math.min(index, queue.size() - 1);
                startCurrent();
            }
        }
    }

    synchronized void toggle() {
        if (current == null) {
            if (!queue.isEmpty()) {
                index = Math.max(0, Math.min(index, queue.size() - 1));
                errorStreak = 0;
                startCurrent();
            }
            return;
        }
        paused = !paused;
    }

    synchronized void next() {
        if (queue.isEmpty()) return;
        int n = nextIndex(true);
        if (n < 0) return;
        index = n;
        errorStreak = 0;
        startCurrent();
    }

    synchronized void prev() {
        if (queue.isEmpty()) return;
        if (pos > 3.0 || index <= 0) {
            if (index < 0) index = 0;
        } else {
            index--;
        }
        errorStreak = 0;
        startCurrent();
    }

    synchronized void stop() {
        gen++;
        closeActive();
        current = null;
        paused = false;
        loading = false;
        status = "";
        pos = 0;
        bands = new float[BANDS];
    }

    void shutdown() {
        synchronized (this) {
            stop();
        }
        io.shutdownNow();
    }

    // ------------------------------------------------------------------ internals

    private int nextIndex(boolean manual) {
        int size = queue.size();
        if (size == 0) return -1;
        if (Library.shuffle() && size > 1) {
            int r;
            do { r = rnd.nextInt(size); } while (r == index);
            return r;
        }
        int n = index + 1;
        if (n >= size) return (manual || Library.repeat() == 2) ? 0 : -1;
        return n;
    }

    /** Caller holds the lock. */
    private void startCurrent() {
        if (index < 0 || index >= queue.size()) {
            stop();
            return;
        }
        final Track t = queue.get(index);
        closeActive();
        current = t;
        paused = false;
        loading = true;
        status = "";
        pos = 0;
        bands = new float[BANDS];
        final long g = ++gen;
        Library.addRecent(t);
        io.submit(() -> run(t, g));
    }

    private void closeActive() {
        InputStream in = activeIn;
        activeIn = null;
        if (in != null) {
            try { in.close(); } catch (IOException ignored) {}
        }
    }

    private synchronized void onEnded(long g) {
        if (g != gen) return;
        if (Library.repeat() == 1) {
            startCurrent();
            return;
        }
        int n = nextIndex(false);
        if (n < 0) {
            stop();
        } else {
            index = n;
            startCurrent();
        }
    }

    private void fail(Track t, long g, Throwable e) {
        LOG.warn("Playback failed for '{}': {}", t.title, e.toString());
        String why = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
        if (why.length() > 60) why = why.substring(0, 60);
        status = "Can't play this song (" + why + ")";
        loading = false;
        if (++errorStreak < 3) {
            io.submit(() -> {
                sleep(1600);
                synchronized (AudioPlayer.this) {
                    if (g == gen && queue.size() > 1) {
                        int n = nextIndex(true);
                        if (n >= 0) {
                            index = n;
                            startCurrent();
                        }
                    }
                }
            });
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static SourceDataLine openLine(int sampleRate, int channels) throws LineUnavailableException {
        AudioFormat f = new AudioFormat(sampleRate, 16, channels, true, false);
        SourceDataLine l = AudioSystem.getSourceDataLine(f);
        int frameBytes = channels * 2;
        int bufFrames = Math.max(4096, (int) (sampleRate * 0.2));
        l.open(f, bufFrames * frameBytes);
        return l;
    }

    private void run(Track t, long g) {
        SourceDataLine line = null;
        boolean natural = false;
        try {
            InputStream raw = AudiusApi.openStream(t.id);
            if (g != gen) {
                try { raw.close(); } catch (IOException ignored) {}
                return;
            }
            activeIn = raw;
            try (InputStream in = new BufferedInputStream(raw, 1 << 16)) {
                Bitstream bs = new Bitstream(in);
                Decoder dec = new Decoder();
                byte[] out = new byte[4608];
                int bad = 0;
                while (g == gen) {
                    Header h;
                    try {
                        h = bs.readFrame();
                    } catch (BitstreamException e) {
                        if (++bad > 40) throw e;
                        continue;
                    }
                    if (h == null) {
                        natural = true;
                        break;
                    }
                    SampleBuffer sb;
                    try {
                        sb = (SampleBuffer) dec.decodeFrame(h, bs);
                    } catch (DecoderException e) {
                        bs.closeFrame();
                        if (++bad > 40) throw e;
                        continue;
                    }
                    bs.closeFrame();

                    int ch = dec.getOutputChannels();
                    int sr = dec.getOutputFrequency();
                    short[] s = sb.getBuffer();
                    int n = sb.getBufferLength();
                    if (n <= 0) continue;

                    if (line == null) {
                        line = openLine(sr, ch);
                        loading = false;
                        errorStreak = 0;
                    }
                    analyze(s, n, ch, sr);

                    while (paused && g == gen) {
                        if (line.isRunning()) line.stop();
                        sleep(35);
                    }
                    if (g != gen) break;
                    if (!line.isRunning()) line.start();

                    if (out.length < n * 2) out = new byte[n * 2];
                    float v = volume;
                    float gain = v * v; // squared slider feels more natural than linear
                    for (int i = 0; i < n; i++) {
                        int val = (int) (s[i] * gain);
                        out[i * 2] = (byte) val;
                        out[i * 2 + 1] = (byte) (val >> 8);
                    }
                    line.write(out, 0, n * 2);
                    pos = line.getMicrosecondPosition() / 1_000_000.0;
                }
                if (line == null && natural && g == gen) {
                    throw new IOException("empty audio");
                }
                if (line != null && natural && g == gen) {
                    line.drain();
                }
            }
            if (natural && g == gen) onEnded(g);
        } catch (Throwable e) {
            if (g == gen) fail(t, g, e);
        } finally {
            if (line != null) {
                try { line.stop(); } catch (Throwable ignored) {}
                try { line.close(); } catch (Throwable ignored) {}
            }
        }
    }

    // ------------------------------------------------------------------ spectrum (Goertzel)

    private final float[] mono = new float[1024];

    private void analyze(short[] s, int n, int ch, int sr) {
        int frames = Math.min(n / ch, mono.length);
        if (frames < 256) return;
        for (int i = 0; i < frames; i++) {
            float sum = 0;
            for (int c = 0; c < ch; c++) sum += s[i * ch + c];
            mono[i] = sum / ch / 32768f;
        }
        float[] prev = bands;
        float[] out = new float[BANDS];
        double nyquist = sr / 2.0;
        for (int b = 0; b < BANDS; b++) {
            double f = 50.0 * Math.pow(15000.0 / 50.0, b / (double) (BANDS - 1));
            if (f > nyquist * 0.95) f = nyquist * 0.95;
            double w = 2.0 * Math.PI * (f * frames / sr) / frames;
            double coeff = 2.0 * Math.cos(w);
            double s1 = 0, s2 = 0;
            for (int i = 0; i < frames; i++) {
                double s0 = mono[i] + coeff * s1 - s2;
                s2 = s1;
                s1 = s0;
            }
            double power = s1 * s1 + s2 * s2 - coeff * s1 * s2;
            double mag = Math.sqrt(Math.max(0.0, power)) / frames;
            double level = Math.log10(1.0 + mag * 500.0) / 2.7 * (1.0 + b * 0.04);
            float lv = (float) Math.max(0.0, Math.min(1.0, level));
            out[b] = Math.max(lv, prev[b] * 0.8f);
        }
        bands = out;
    }
}
