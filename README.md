# GridVideo ▦ (Android)

Native Android app: koi bhi video → dot-grid / LED reel, bilkul phone par, offline.
Phone version of [grid-video](https://github.com/Khelendrameena/grid-video).

## Features
- Gallery se video chuno (koi permission nahi chahiye)
- 🎬 Reel mode: dot grid upar 70%, neeche scrolling code panel (`gridvideo.py ● running`), timer, apna handle + frame/dots HUD
- ▦ Full grid mode
- Dots 80–220 (default 160), square/circle, Vivid/Original/Retro/Mono
- 720×1280 (fast) ya 1080×1920, 24/30 fps, trim start/end sliders
- Convert se pehle ek frame ka asli preview
- Live progress: %, frame count, elapsed, ETA + cancel
- Original audio wapas jodta hai (AAC type tracks; na jude to app saaf bata deta hai)
- Save: Gallery → Movies/GridVideo, play + share buttons

## How it works
MediaCodec hardware decode (YUV frames seedha grid cells me sample hote hain,
rotation handle hoti hai) → dots ek precomputed overlay se → MediaCodec H.264
encode → MediaMuxer se audio passthrough. Koi external library nahi, ek Java file.

## Honest notes
- Video centre-crop hoti hai; landscape clip ke side katenge.
- Convert CPU kaam hai. 720p + 24 fps + 60s se chhoti clip best. 1080p slow hoga.
- 150–190 dots Instagram/WhatsApp compression ke baad sabse sahi rehta hai.
- Kuch exotic codecs (AV1/HEVC 10-bit) phone ke decoder par depend karte hain.

## Build
Manual pipeline (aapt2 → javac → d8 → zipalign → apksigner), `./build.sh`.
Android 10+ (minSdk 29).
