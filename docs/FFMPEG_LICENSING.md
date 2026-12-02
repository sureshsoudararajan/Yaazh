# FFmpeg Licensing & Codec Configuration

## License Overview
Yaazh is licensed under **GNU GPL-3.0-or-later**.

The native FFmpeg libraries bundled in `:core:audio` (`libavformat`, `libavcodec`, `libswresample`, `libavutil`) are configured strictly under **LGPL-2.1-or-later** without `--enable-gpl` and without `--enable-nonfree`. LGPL-2.1-or-later is fully compatible with GPL-3.0-or-later.

- No proprietary or non-free encoders/decoders (such as `libfdk-aac`) are enabled.
- Video codecs, network protocols (`http`, `https`, `rtsp`, `tcp`, `udp`), muxers, and encoders are disabled in FFmpeg (`--disable-network`) to minimize binary size and attack surface, keeping native audio decoding strictly offline. Optional LRCLIB lyrics lookup in `:data` uses HTTPS independently of FFmpeg.

## Enabled Demuxers & Decoders

| Format | Container Demuxer | Audio Decoder | Tier / Engine | License |
|---|---|---|---|---|
| MP3 | `mp3` | Media3 / `mp3float` | Tier 1 (Media3) / Tier 2 (FFmpeg fallback) | LGPL-2.1+ |
| AAC | `aac` | Media3 / `aac` | Tier 1 (Media3) / Tier 2 (FFmpeg fallback) | LGPL-2.1+ |
| M4A / ALAC | `mov` | Media3 (`mp4a`) / `alac` | Tier 1 (AAC) / Tier 2 (ALAC) | LGPL-2.1+ |
| WAV | `wav` | Media3 / `pcm_*` | Tier 1 (Media3) | LGPL-2.1+ |
| FLAC | `flac` | Media3 / `flac` | Tier 1 (Media3) | LGPL-2.1+ |
| OGG Vorbis | `ogg` | Media3 / `vorbis` | Tier 1 (Media3) | LGPL-2.1+ |
| Opus | `ogg`, `matroska` | Media3 / `opus` | Tier 1 (Media3) | LGPL-2.1+ |
| WMA | `asf` | `wmav1`, `wmav2`, `wmapro`, `wmalossless` | Tier 2 (FFmpeg) | LGPL-2.1+ |
| AIFF | `aiff` | `pcm_*` (BE/LE/float) | Tier 2 (FFmpeg) | LGPL-2.1+ |
| AMR | `amr` | Media3 / `amrnb`, `amrwb` | Tier 1 (Media3) | LGPL-2.1+ |
| APE | `ape` | `ape` | Tier 2 (FFmpeg) | LGPL-2.1+ |
| WavPack | `wv` | `wavpack` | Tier 2 (FFmpeg) | LGPL-2.1+ |
| TTA | `tta` | `tta` | Tier 2 (FFmpeg) | LGPL-2.1+ |
| AC-3 | `ac3` | `ac3` | Tier 2 (FFmpeg) | LGPL-2.1+ |
| E-AC-3 | `eac3` | `eac3` | Tier 2 (FFmpeg) | LGPL-2.1+ |
| DTS | `dts` | `dca` | Tier 2 (FFmpeg) | LGPL-2.1+ |
| DSD (DSF/DFF) | `dsf` (and DSDIFF via `libswresample` PCM) | `dsd_lsbf`, `dsd_msbf`, `dsd_*_planar` | Tier 2 (FFmpeg -> high-rate PCM) | LGPL-2.1+ |
| Matroska Audio (MKA) | `matroska` | All enabled audio codecs | Tier 2 (FFmpeg) | LGPL-2.1+ |
| Core Audio Format (CAF) | `caf` | `alac`, `aac`, `pcm_*`, `opus` | Tier 2 (FFmpeg) | LGPL-2.1+ |

## Distribution & Source Offer
Full FFmpeg build configuration and scripts are included in `scripts/build_ffmpeg_android.sh`. Dynamic shared libraries (`libavcodec.so`, `libavformat.so`, `libswresample.so`, `libavutil.so`) are packaged so users can inspect or relink compatible LGPL builds.
