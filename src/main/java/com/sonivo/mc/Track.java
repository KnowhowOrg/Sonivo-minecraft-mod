package com.sonivo.mc;

/** One song. Plain mutable fields so Gson can save/load it. */
final class Track {
    String id = "";
    String title = "";
    String artist = "";
    int duration; // seconds, 0 if unknown

    Track() {}

    Track(String id, String title, String artist, int duration) {
        this.id = id;
        this.title = title;
        this.artist = artist;
        this.duration = duration;
    }
}
