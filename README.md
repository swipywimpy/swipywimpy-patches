# swipywimpy's patches

A Material 3 Expressive redesign for Apple Music on Android, for use with [Morphe](https://morphe.software).

Still in alpha; expect some bugs

It only changes how the app looks and moves. It does not unlock anything: you still need your own Apple Music subscription.

<p align="center">
  <img src=".github/assets/screenshots/home.jpg" alt="Home with the floating mini player and tab bar" width="32%">
  <img src=".github/assets/screenshots/player.jpg" alt="The full screen player" width="32%">
  <img src=".github/assets/screenshots/album.jpg" alt="An album page" width="32%">
</p>

## What it changes

- Floating tab bar and mini player that shrink to a round cover while you scroll
- Player, queue and lyrics buttons in Material 3 Expressive shapes, with spring animations
- Songs, playlists, albums, artists, search, Replay and settings as rounded, grouped cards
- Material colors in light and dark mode
- Google Sans Flex instead of Apple's font
- Blur under the top buttons and the bottom bar

An optional second patch gives the Sing button and settings pages of the [Nich87 patches](https://github.com/Nich87/nich87-patches) the same look. Do not use its Liquid Glass bottom bar, Minimize bottom bar on scroll or Hide bottom bar tabs with this patch. Never tested and will likely cause bugs.

## How to use

You need Apple Music **7.1.0** and Android 12L or newer.

Click the button below on your phone, or add this address as a source in Morphe Manager: https://github.com/swipywimpy/swipywimpy-patches

<a href="https://morphe.software/add-source?github=swipywimpy/swipywimpy-patches">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

Then choose Apple Music and patch it. This repository does not contain or link to the Apple Music app.

Parts of the redesign can be turned off in the options of the patch. Those combinations are not tested and can cause bugs.

Designed and tested only on phone; tablet has many bugs. Coming Soon.

## Found a bug?

Please [report it](https://github.com/swipywimpy/swipywimpy-patches/issues/new/choose). I can only test on a few devices, so every report really helps me make this better.

Tell me the name of your phone (for example Galaxy S25), what happened and how to make it happen again. A screenshot or video helps a lot.

## Patches list

<!-- PATCHES_START -->
> **[v0.6.7](https://github.com/swipywimpy/swipywimpy-patches/releases/tag/v0.6.7)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`main`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**2 patches** across **1 app**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | [**Apple Music**](PATCHES.md#apple-music-comappleandroidmusic) | 2 | `7.1.0` | [`com.apple.android.music`](https://play.google.com/store/apps/details?id=com.apple.android.music) |
<!-- PATCHES_END -->

## Building

- Run `./gradlew buildAndroid`
- The patches file is in `patches/build/libs/patches-*.mpp`

See the [Morphe documentation](https://github.com/MorpheApp/morphe-documentation) for how to set it up. Changes go to the `dev` branch.

## License

[GNU General Public License v3.0](LICENSE), with the additional terms in [NOTICE](NOTICE).

Based on the [Morphe patches template](https://github.com/MorpheApp/morphe-patches-template) (https://morphe.software). The bundled fonts, Google Sans Flex and Roboto Flex, are under the [SIL Open Font License](patches/src/main/resources/m3e/font).

Made with love and Claude. Not affiliated with Apple, Google or the Morphe project. Apple Music is a trademark of Apple Inc.
