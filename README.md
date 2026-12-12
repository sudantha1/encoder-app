# Encoder Studio

Native Android client for the Hybrid Distributed HEVC Encoder Cluster (Cloudflare R2 + Hugging Face fMP4 + GitHub Actions 40-worker matrix), with the **Next Player** core video engine (`Media3 ExoPlayer` + `nextlib` FFmpeg extensions) built in.

## Features
- **Live Studio Dashboard** — Overall weighted progress ring, real-time FPS / Active Workers / Chunks Done stats, animated Download → Split → Encode → Upload pipeline bars, 40-chunk live matrix, worker account status, queue management, and one-tap Start / Force Stop / Wipe GitHub Traces.
- **Encoded Video Library** — Instant search, compression savings badges, Copy Link, Direct Download, Delete (with confirmation), and one-tap **Play Video**.
- **Built-in Next Player Core Engine** — Tapping **Play Video** launches Next Player's full native player with HW/SW/FFmpeg decoder switching, audio & subtitle track/style controls, gestures, PiP, playback speed, zoom/aspect ratio, equalizer, and full player settings accessible from the Settings tab.
- **Ultra-Smooth Animated UI** — GPU-composited animations, drifting aurora backdrop, spring physics bottom navigation, custom XML vector app logo, and animated launch intro.

## Building via GitHub Actions
Push to `main` or trigger **Build Encoder Studio APK** manually from the **Actions** tab to download the signed Release (`universal`, `arm64-v8a`, `armeabi-v7a`) and Debug APKs.
