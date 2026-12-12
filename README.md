# Sonivo Music: Fabric mod for Minecraft 1.21.11

Press **P** in game, search any song, click it, and it plays. Client-side only
(nothing to install on servers).

## Features
- **Search** songs and artists (Enter to search), plus a **Trending** tab on open
- **Click** a song to play, **right-click** to add it to the queue
- **Liked** songs (click the heart), **Recent** history, **Queue** tab
- Play / pause, next / previous, shuffle, loop (off / all / one), volume slider
- **Live spectrum visualizer** driven by the real audio (32 bands)
- Every song gets its own accent colour (like the web app)
- **Now-playing HUD** in the top-left while a song plays (toggle with the HUD button)
- Settings, likes and history are saved in `config/sonivo.json`

Music comes from [Audius](https://audius.co) (free, no API key). It's an
independent-artist catalogue, so mainstream chart hits may not be there.

## Controls
| Key | Action |
|---|---|
| **P** | Open Sonivo (rebindable in Controls > Sonivo Music) |
| **\\** | Play / pause (works in-game) |
| **]** / **[** | Next / previous song (works in-game) |
| Enter | Search what you typed, or play the highlighted row |
| Up / Down | Move the highlight |
| Tab / Shift+Tab | Switch tabs |
| Ctrl+Enter | Play / pause inside the window |
| Ctrl+Left / Right | Previous / next inside the window |
| Ctrl+V | Paste into the search box |
| Backspace / Ctrl+Backspace / Delete | Delete char / clear box / clear box |
| Esc | Close (music keeps playing) |

## Build it
Needs **JDK 21 or newer**.

```
./gradlew build          (Windows: gradlew.bat build)
```

The mod is `build/libs/sonivo-1.0.0.jar` (not the `-sources` jar).
Put it in your `mods` folder together with **Fabric API** (0.141.7+1.21.11 or newer for 1.21.11).

No JDK? Push this folder to a GitHub repo: the included workflow
(`.github/workflows/build.yml`) builds the jar for you under Actions > Artifacts.

To test in a dev client: `./gradlew runClient`.

## Notes
- The MP3 decoder (JLayer) is bundled inside the jar.
- If Gradle can't find `javazoom:jlayer:1.0.1`, change both lines in `build.gradle`
  to `com.googlecode.soundlibs:jlayer:1.0.1.4`.
- Seeking inside a song isn't supported (the bar is display-only).
- Needs internet. If one Audius server is down the mod tries others automatically.
