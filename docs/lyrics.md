# Yaazh Lyrics Architecture (`docs/lyrics.md`)

Yaazh prioritizes **accuracy and privacy**: showing the wrong song's lyrics is worse than showing none, and local sources always take precedence over the network.

---

## 1. Strict Resolution Pipeline Order

When a track starts playing (after a 200 ms debounce), `LyricsRepositoryImpl.resolveLyricsInternal` runs asynchronously on `Dispatchers.IO` and stops at the first confident hit:

1. **Cache (`lyrics_cache` Room table)**
   - Manual edits, imported `.lrc` files, and manually picked LRCLIB results (`source = "manual"`) always win and are never overwritten by automatic fetches.
   - Cached `SOURCE_EMBEDDED` entries containing promotional site watermarks (`isPromoOrWatermarkText`) are automatically bypassed so upgraded libraries fetch clean lyrics.
   - Normalized SHA-256 key (`title|artist|album|durationSec`) is verified against the active `file_uri_or_path` so modified files invalidate cleanly.
   - Positive hits never expire; negative misses (`source = "negative"`) expire after **7 days**.
2. **Embedded Audio Tags (`EmbeddedLyricsReader`)**
   - **MP3**: ID3v2.2/2.3/2.4 `SYLT` (decoded into `[mm:ss.xx]` timed lines) and `USLT` frames (ISO-8859-1, UTF-16, UTF-8).
   - **FLAC / OGG / Opus**: Vorbis comments `SYNCEDLYRICS`, `LYRICS`, and `UNSYNCEDLYRICS`.
   - **M4A / MP4**: `moov → udta → meta → ilst → ©lyr` atom.
   - Native FFmpeg `probeMetadata` acts as fallback when available.
   - **Promo watermark guard**: Short embedded blurbs containing download/website watermarks (e.g. `"MassTamilan.com - Download 320kbps, 128kbps latest songs for free"`) are skipped automatically so local `.lrc` sidecars or LRCLIB can provide real lyrics.
3. **Local Sidecar File**
   - Scans the track's folder for a same-base-name `.lrc` (case-insensitive) or `.txt` file.
   - Detects UTF-16LE/BE and UTF-8 (with or without BOM), preserving Tamil and other complex scripts.
4. **LRCLIB 3-Pass Automatic Online Resolution** *(only when **Fetch Lyrics Online** is enabled or **Get Lyrics** / **Fetch Lyrics** is triggered)*
   - Query cleanup via `LyricsNormalizer.cleanTagMetadata`: strips website URLs, domains (`MassTamilan.com`, etc.), bitrate tags, underscores, and clears duplicate artist tags equal to the track title.
   - **Pass 1 (Title + Artist)**: Queries `GET https://lrclib.net/api/get` (with album then without album when duration is valid), followed by `GET /api/search?track_name=...&artist_name=...`, scored strictly by `LyricsMatchScorer.score`.
   - **Pass 2 (Title alone fallback)**: If Pass 1 returns no match (or artist was omitted), automatically queries `GET /api/search?q=<title>` and requires strict title (`>= 0.85`) and duration (`<= 3 s`) alignment.
   - **Pass 3 (First two words fallback)**: If the cleaned title has more than two words and Pass 2 finds nothing, automatically queries `GET /api/search?q=<first two words>` and validates candidates using `LyricsMatchScorer.scoreFirstTwoWordsMatch` (prefix similarity, version match, duration `<= 3 s` or artist match).
5. **Not Found / Offline State**
   - Stores a 7-day negative cache entry on genuine `NotFound` responses (never on offline/network errors) and exposes prominent **Get Lyrics**, **Add .LRC**, **Paste Lyric**, and **Search manually** controls in Now Playing.

---

## 2. Normalization & Match Scoring

### Script-Safe Normalization (`LyricsNormalizer.normalizeForMatch`)
- Unicode **NFKC** normalization + lowercase.
- **Latin-only diacritic stripping**: combining marks (`\p{Mn}`) are removed strictly on Latin characters (`Beyoncé → beyonce`) while Tamil, Devanagari, and other non-Latin vowel signs/viramas remain untouched.
- Drops edition/remaster noise (`(Remastered 2011)`, `- Single Version`, `(From "...")`) while preserving version keywords (`Live`, `Remix`, `Acoustic`, `Cover`, `Slowed`) so studio vs live/remix versions are never conflated.

### Scoring Formula (`LyricsMatchScorer`)
- **Hard duration guard**: Rejects any candidate where `|candidate.duration - track.duration| > 3 s`.
- **Title similarity** (`0.40` weight when artist present; `0.72` weight for title-only fallback): Blend of Jaro-Winkler (`0.45`) and Token Dice (`0.55`).
- **Artist similarity** (`0.30` weight): Best match across primary + featured artists (`feat.` / `ft.`).
- **Album similarity** (`0.10` weight when both exist).
- **Duration closeness** (`0.20` weight when artist present; `0.28` weight for title-only fallback): Full score within `<= 1 s`, linear decay to `0` at `3 s`.
- **Acceptance**: Score `>= 0.80`, zero version-keyword mismatch, and duration diff `<= 3 s`. Ties break in favor of `syncedLyrics`.

---

## 3. LRC Parser & Player UI (`EnhancedLrcParser` & `NowPlayingScreen`)
- Parses `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss]`, and multi-timestamp lines (`[00:12.00][01:05.50]text`).
- Applies `[offset:+/-ms]` cleanly and retains `[ar:]`, `[ti:]`, `[al:]`, `[by:]`, `[length:]` metadata.
- Extracts enhanced `<mm:ss.xx>` word-level timing spans into `LyricWordSpan` while keeping display text readable.
- Resolves the active line via $O(\log N)$ binary search (`findActiveLineIndex`).
- Auto-scroll uses `listState.interactionSource.collectIsDraggedAsState()` so programmatic scrolling never triggers false `"Sync paused — tap to center"` banners, paired with keyed `LyricLineRow` composables for smooth playback scrolling.
- Always keeps **Get Lyrics**, **Add .LRC**, and **Paste Lyric** accessible in both the populated header and the empty-state panel.

---

## 4. Settings, Home Shortcut & Privacy
- **Home → Fetch Lyrics** (`AssistChip` next to library Refresh) + **Settings → Lyrics & LRCLIB**:
  - **Fetch Lyrics Online (LRCLIB)**: Optional toggle (sent with `User-Agent: Yaazh/1.0 (https://github.com/sureshsoudararajan/Yaazh)`).
  - **Prefer Synced Lyrics (.LRC)**: Selects synchronized lines over plain text when both are available.
  - **Clear Lyrics Cache**: Wipes cached and negative entries from `lyrics_cache` and `lyrics`.
  - **Fetch Library Lyrics**: Rate-limited (350 ms spacing), pausable/resumable background job with live progress controls on both Home and Settings.

---

## 5. Adding a New `LyricsProvider`

1. Implement the pluggable interface in `:domain` ([Repositories.kt](file:///home/ubuntu/Yaazh/domain/src/main/kotlin/com/sureshsoudararajan/yaazh/domain/repository/Repositories.kt)).
2. Score returned candidates through `LyricsMatchScorer.score(query, candidate)` and enforce the `0.80` confidence threshold and `3 s` duration check inside `fetchByTags`.
3. Inject `LyricsHttpClient` (10 s timeouts, exponential backoff on 5xx, no retries on 404) so your provider stays unit-testable without hitting the network.
4. Bind your provider or composite chain in `DataModule.bindLyricsProvider`.
