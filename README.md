<img src="assets/icon.svg" width="64" height="64" alt="">

# GoDeck

A controller-first Android home screen for handhelds such as the AYN Odin 3, styled after a
handheld "big picture" gamepad UI, with cover art from [SteamGridDB](https://www.steamgriddb.com).

## Screenshots

![Home](assets/screenshots/home.jpg)

| Library | Game page |
| --- | --- |
| ![Library](assets/screenshots/library.jpg) | ![Game page](assets/screenshots/game-page.jpg) |
| **Change artwork** (SteamGridDB or the Steam Store) | **Quick access › Customisation** |
| ![Change artwork](assets/screenshots/artwork.jpg) | ![Customisation](assets/screenshots/customisation.jpg) |
| **Home style: PS5** | **Home style: Switch** |
| ![PS5 home style](assets/screenshots/style-ps5.jpg) | ![Switch home style](assets/screenshots/style-switch.jpg) |
| **Main menu** | **Phone style, upright** |
| ![Main menu](assets/screenshots/main-menu.jpg) | <img src="assets/screenshots/phone.jpg" width="240" alt="Phone style"> |

<sub>Games shown are free, open-source titles from F-Droid (Mindustry, Shattered Pixel Dungeon, Unciv,
SuperTuxKart, Pixel Wheels). Games without official artwork show their icon over a colour taken from it.</sub>

## Features

- **Home**: full-screen hero art for the focused game, a *Recent Games* row whose focused tile
  expands to a wide capsule, and Favorites / Recently Added / Most Played shelves.
- **Library**: *All Games* (6-wide grid of cover art), *Favorites*, *Recently Played*, and
  *All Apps* (a plain icon grid). L1/R1 switch tabs, X searches, Y sorts.
- **Game page**: hero + logo, Play, size on disk, last played, play time, activity, artwork
  slots and app info.
- **SteamGridDB artwork**: capsule (600×900), wide capsule (920×430), hero and logo. Games are
  matched and downloaded automatically, or you can pick artwork by hand with *Change Artwork…*.
- **Overlays**: the main menu, the quick access panel (status, quick settings, performance,
  controls) and the per-game Options menu.
- **Media**: your screenshots and screen recordings.
- Play-time tracking, with Android usage stats when you grant usage access.

## Controls

| Button | Action |
| --- | --- |
| A | Select / launch |
| B | Back |
| X / Y | Search / sort (Library), Reset / Apply all (Artwork) |
| Start | Options for the focused game |
| Select | Quick access panel |
| Home / Guide | Main menu (when GoDeck is your home app) |
| Back button (device) | Quick access menu (Settings › General to turn off) |
| L1 / R1 | Switch tabs |

## Collections

Make your own Library tabs, like Steam collections: press **Start** on any game ›
**Add to Collection** › **New Collection…**, or pick **+ New Collection** in the Library tab bar.
On a collection's tab, **Y** renames, deletes or sorts it.

## Game pages

- **Game Info** shows the store description, developer, dates, genre, rating, downloads and
  age rating from the game's Google Play page, the installed version (with an update check), and
  links to the store page, subreddit, Steam community, website and support.
- **Activity** shows the Play Store "What's new" notes. GoDeck keeps every version's notes it sees,
  so the history grows as the game updates, plus your play sessions.
- **Artwork** (games only) shows community art from the game's subreddit (posts flaired as art: "OC", "Fan Art",
  "Official Media"…) and its Steam community (top rated). Subreddit posts come through the
  [Arctic Shift](https://arctic-shift.photon-reddit.com) Reddit archive, so no Reddit account or app
  ID is needed. Adding a Steam or subreddit source searches by name and lists matches to pick from. The
  **Sources** page and **Y** on a source chip edit, turn off or remove sources; chips filter the
  grid by source. Press A on a piece to view it full screen (D-pad to page, A to hide the UI, Start
  for Save to gallery / Use as background / Share / Open original post). GIFs animate and videos
  play in the viewer.

## Artwork placement

On a game's **Change Artwork › Logo** tab, **Adjust logo position** opens a live preview of the
game page: the D-pad moves the logo, L1/R1 resize it, Y cycles Steam-style pinned positions.

## Google sync

**Settings › Account & Sync** signs in with Google and keeps your settings (including the
SteamGridDB key), artwork choices, favourites, collections, play time and profile picture in a
private GoDeck folder in your Google Drive (the app-data folder, which only GoDeck can read).
Changes upload a few seconds after you make them; other devices pick them up when GoDeck opens.

The Google Cloud project behind this (OAuth client for `com.godeck.launcher` + this build's
signing key) is published, with only the non-sensitive `drive.appdata` scope. A build signed with
a different key needs its SHA-1 added to the OAuth client. Home page and privacy policy:
<https://deli5150.github.io/godeck/>.

## Updates

GoDeck checks this repo's GitHub releases (betas included by default) and can download and
install new versions itself: **Settings › Updates**. The first time, Android asks you to allow
GoDeck to install apps. Releases must be signed with the same key as the installed copy.

## Build

Requires JDK 17 and the Android SDK (compileSdk 36).

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open **Settings › Permissions** in GoDeck to make it your default home app, and
**Settings › Artwork** to paste your SteamGridDB API key (free at
steamgriddb.com › Preferences › API).

### Marking games

Android only tags some apps as games. To fix one, focus it, press **Start**, then choose
**Manage › Mark as game**, or toggle it in **Properties…**. Emulators and anything else can be
shown with full artwork this way.

## Layout note

Every size in the UI is half its pixel size on a 1920×1080 reference. The app pins its
density so the window is always 960dp wide, so it lays out the same on any 16:9 handheld.

GoDeck isn't affiliated with Valve or SteamGridDB.
