# contributing to kittytune (=^･ω･^=)

Thanks for checking out KittyTune! Whether you want to fix a bug, add a feature, tweak audio processing, or translate the app, contributions are always welcome.

---

### > setup

1. Clone the repo:
   ```bash
   git clone https://github.com/alan7383/kittytune.git
   cd kittytune
   ```
2. What you need:
   - JDK 21
   - Android Studio (Ladybug / Meerkat or newer)
   - Android NDK & CMake (via SDK Manager in Android Studio)
3. Build:
   ```bash
   ./gradlew assembleDebug
   ```
   or run it directly from Android Studio.

---

### * project structure

KittyTune is organized into a few modules:

- `:app`: Jetpack Compose UI, ViewModels, Room DB, ExoPlayer / Media3, and C++ audio DSP (`app/src/main/cpp`)
- `:innertube`: YouTube search and stream fallback
- `:shazamkit`: song recognition via Shazam
- `:lrclib` & `:kugou`: synchronized and plain lyrics
- `:kizzy`: Discord Rich Presence

---

### $ code & pull requests

A few simple guidelines:

- Everything in UI is Jetpack Compose + Material 3 (no XML views)
- MVVM pattern: keep logic in ViewModels and UI in composables
- Make sure layouts look good on both phones and tablets with `rememberWindowSizeInfo()`
- Zero telemetry or analytics, keep it private
- Keep each PR focused on one feature, fix, or refactor and the changes it needs to work. Open separate PRs for independent changes and link any PRs that need to land first.
- Use descriptive [Conventional Commit](https://www.conventionalcommits.org/) messages such as `feat(feed): add the Following feed` or `fix(player): pause on audio focus loss`. [git-cliff](cliff.toml) uses these messages to generate the changelog.

When opening a PR, add a short summary of what you did. If you touched the UI, adding a screenshot or recording in the PR description helps a lot!

---

### ♬ translations

Translations live directly in `app/src/main/res/values-<lang>/strings.xml` and can be contributed via pull request:

1. Compare against the English source strings in `app/src/main/res/values/strings.xml`
2. Update or add the corresponding entries in `app/src/main/res/values-<lang>/strings.xml`
3. Validate formatting and check for regressions before opening a PR:
   ```bash
   python scripts/check_translations.py --base origin/main
   ```

---

### ! issues & bugs

If you run into a bug or crash:
- Check if it hasn't been reported already
- Open an issue with your device model, Android version, steps to reproduce, and logcat if possible

---

<p align="center">
  thanks for contributing! (=｀ω´=)
</p>
