# KittyTune

![KittyTune, a SoundCloud player for Android, with the player open on Châtiment / sokuu.](images/banner.webp)

KittyTune is an open-source SoundCloud player for Android. Log in to see your likes, playlists and feed, or just hop in as a guest. It plays local files too. You can search YouTube and use it as a fallback when a SoundCloud track won't play.

## Get KittyTune

[Download KittyTune](https://alan7383.github.io/kittytune-website/download) · [Android APKs on GitHub](https://github.com/alan7383/kittytune/releases/latest) · [Releases and changelog](https://github.com/alan7383/kittytune/releases) · [KittyTune for desktop](https://github.com/alan7383/KittyTuneDesktop)

KittyTune runs on Android 8.0 and up. There’s a Wear OS companion for playback controls and support for Android Auto. The screenshots here are from a development build.

[Say hi on Discord](https://discord.gg/thyHQH9jV9) · [Leave a tip on Ko-fi](https://ko-fi.com/alan7383)

## Find something to play

MyWave is a radio that changes as you listen. Stick to your favorites, try Discover, or leave it on Balanced. You can browse the Discover and Following feeds, find releases and clips on artist pages, or use Shazam to catch whatever's playing across the room.

Download a track or a whole playlist for later, or add a folder of your own music. You can bring playlists into SoundCloud from Spotify, Apple Music, YouTube Music, Deezer, Tidal, Amazon Music or Boomplay.

![MyWave and listening recommendations on the home screen, alongside the playback queue.](images/library.webp)

## Lyrics, mixes and effects

Tap the cover to put the lyrics where the artwork was. They can follow the song line by line or word by word, with translations and separate styling for backing vocals when available. Each lyrics mode can have its own look.

DJ Flow can line up the beats between tracks. Mix Mode lets you plan and preview a playlist's transitions. In Audio FX you can change the speed or pitch, tweak the EQ and save the whole setup as a preset. You can even export a copy with the effects baked in.

![In-player lyrics for Châtiment / sokuu, Audio FX with two effects enabled, and the export sheet.](images/listening.webp)

## Together and Connect

Start a **Together** room, send a link or show a QR code, and your friends can listen in sync on their phone or computer. There are reactions in the room, and you can put the invite in your Discord Rich Presence.

**KittyTune Connect** is for your own devices. Control your computer from your phone or hand playback over and keep listening. Paired devices can share your queue, listening history and favorites. Playback control works on your local network and can work away from home through a [relay you can run yourself](relay/README.md).

![The Listen Together lobby and the Sync Data settings for KittyTune Connect.](images/together.webp)

## An arcade and a cat

Pick a player layout, change the colors and give the app a new icon. There's a pixel cat you can put on your home screen. It dances to the beat, and you can make it your app icon too.

There are six little games in the arcade. In Snake, you eat the covers in your queue to play the songs. Your listening stats and recaps are there when you want to see what you actually had on repeat.

![The pixel cat with its headphones, the Arcade and the Kitty app icons.](images/kitty.webp)

## Our own font

I made KittyTune Flex for KittyTune. It starts with Google Sans Flex and adds an extended Cyrillic set that works across all six variable axes. It's in the Android and Wear OS apps, and you can play with the weight, width and roundness in the settings. [Get KittyTune Flex](https://github.com/alan7383/KittyTuneFlex)

![A KittyTune Flex specimen in Cyrillic, with a sample for each of its six variable axes.](images/flex.webp)

## Build it

Use JDK 21, Android SDK 37.2, NDK `27.1.12297006` and CMake `3.22.1`.

```sh
git clone https://github.com/alan7383/kittytune.git
cd kittytune
./gradlew :app:assembleDebug
```

On Windows, run `.\gradlew.bat :app:assembleDebug`. The APKs land in `app/build/outputs/apk/debug/`.

## Credits

Thanks to everyone who has worked on the app, sent in bugs or helped with translations. [Contributors](https://github.com/alan7383/kittytune/graphs/contributors) · [Contributing guide](CONTRIBUTING.md)

<details>
<summary>Projects KittyTune builds on</summary>

- Playback and YouTube · [Media3](https://github.com/androidx/media), [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor), [InnerTune](https://github.com/z-huang/InnerTune), [ViMusic](https://github.com/vfsfitvnm/ViMusic), [Metrolist](https://github.com/MetrolistGroup/Metrolist), [OuterTune](https://github.com/DD3Boh/OuterTune)
- Metadata and lyrics · [SpotifyScraper](https://github.com/AliAkhtari78/SpotifyScraper), [Spotify Canvas API](https://github.com/Paxsenix0/Spotify-Canvas-API), [LRCLIB](https://lrclib.net/), [Better Lyrics](https://better-lyrics.boidu.dev), [SimpMusic](https://github.com/maxrave-dev/SimpMusic)
- Recognition and loudness · [SongRec](https://github.com/marin-m/SongRec), [MusicRecognizer](https://github.com/aleksey-saenko/MusicRecognizer), [libebur128](https://github.com/jiixyj/libebur128)
- Discord and UI · [smooth-corner-rect](https://github.com/racra/smooth-corner-rect-android-compose), [AboutLibraries](https://github.com/mikepenz/AboutLibraries)

</details>

Found something broken? [Open an issue](https://github.com/alan7383/kittytune/issues).

Reactions use Twemoji artwork by Twitter, Inc. and the Twemoji contributors. [Twemoji](https://github.com/jdecked/twemoji) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)

KittyTune is [GPL-3.0](LICENSE). The font has its own [SIL Open Font License 1.1](wear-common/src/main/assets/OFL-KittyTuneFlex.txt). The pixel theme uses [Pixelify Sans](app/src/main/assets/OFL-PixelifySans.txt) (OFL 1.1) and [pixelarticons](app/src/main/assets/NOTICE-pixelarticons) (MIT).
