# MPlayer iOS spike

Smallest thing that answers the two open questions of an iOS port:

1. Do Miuix (theme, backdrop, glass navigation bar / glass surfaces, slider) render on iOS?
2. Does the system **AVPlayer** (no other engine) play HTTP / HLS media behind that UI?

Everything is Kotlin Multiplatform + Compose Multiplatform in `shared/` (`commonMain` UI, `iosMain` AVPlayer wrapper);
`iosApp/` is a thin SwiftUI host described by XcodeGen (`project.yml`).

## Build an IPA (no Mac needed)

GitHub → Actions → **iOS spike** → *Run workflow*. The job builds Miuix main for iOS, builds the app unsigned and uploads
`MPlayerSpike-unsigned.ipa`. Sign and install it with Sideloadly / AltStore / TrollStore (a free Apple ID works, the
profile lasts 7 days).

## Build locally (Mac)

```sh
scripts/publish-miuix-main.sh            # from the repo root, once: puts Miuix (incl. iOS klibs) into ~/.m2
brew install xcodegen
cd ios-spike/iosApp && xcodegen generate && open MPlayerSpike.xcodeproj
```

## What to look at on the device

- Gradient background with a glass panel and a glass bottom bar: is the blur / refraction there, and is it smooth?
- Play the HLS and MP4 samples, drag the slider, lock the screen with music playing.
- Type a plain-http URL of a file on your NAS: ATS is disabled in this test build.
- Known limit to confirm: the video itself is a UIKit view, so glass panels over it do not blur the video picture.

Not in scope here: lock-screen controls, MKV / DTS (AVPlayer cannot play them), SMB / FTP, subtitles, library.
