# Yaazh Lyrics Architecture (`docs/lyrics.md`)

Yaazh prioritizes **accuracy and privacy**: showing the wrong song's lyrics is worse than showing none, and local sources always take precedence over the network.

---

## 1. Strict Resolution Pipeline Order

When a track starts playing (after a 200 ms debounce), `LyricsRepositoryImpl.resolveLyricsInternal` runs asynchronously on `Dispatchers.IO` and stops at the first confident hit:

1. **Cache (`lyrics_cache` Room table)**
   - Manual edits, imported `.lrc` files, and manually picked LRCLIB results (`source = "manual"`) always win and are never overwritten by automatic fetches.
   - Normalized SHA-256 key (`title|artist|album|durationSec`) is verified against the active `file_uri_or_path` so modified files invalidate cleanly.
   - Positive hits never expire; negative misses (`source = "negative"`) expire after **7 days**.
2. **Embedded Audio Tags (`EmbeddedLyricsReader`)**
   - **MP3**: ID3v2.2/2.3/2.4 `SYLT` (decoded into `[mm:ss.xx]` timed lines) and `USLT` frames (ISO-8859-1, UTF-16, UTF-8).
   - **FLAC / OGG / Opus**: Vorbis comments `SYNCEDLYRICS`, `LYRICS`, and `UNSYNCEDLYRICS`.
   - **M4A / MP4**: `moov → udta → meta → ilst → ©lyr` atom.
   - Native FFmpeg `probeMetadata` acts as fallback when available.
   - If embedded lyrics exist, the network is **never** touched.
3. **Local Sidecar File**
   - Scans the track's folder for a same-base-name `.lrc` (case-insensitive) or `.txt` file.
   - Detects UTF-16LE/BE and UTF-8 (with or without BOM), preserving Tamil and other complex scripts.
4. **LRCLIB Exact Signature (`GET https://lrclib.net/api/get`)** *(only when **Fetch Lyrics Online** is enabled)*
   - Sends `track_name`, `artist_name`, optional `album_name`, and decoded `duration` in whole seconds.
   - Retries once without `album_name` if the album-qualified request returns `404`.
   - Applies the match scorer before accepting.
5. **LRCLIB Search Fallback (`GET https://lrclib.net/api/search`)**
   - Queries `track_name` + `artist_name`, or `q=` using `LyricsNormalizer.parseFilename` when tags are missing/generic.
   - Every candidate is scored with `LyricsMatchScorer.score`.
6. **Not Found / Offline State**
   - Stores a 7-day negative cache entry on genuine `NotFound` responses (never on offline/network errors) and exposes a **Search manually** dialog in Now Playing.

---

## 2. Normalization & Match Scoring

### Script-Safe Normalization (`LyricsNormalizer.normalizeForMatch`)
- Unicode **NFKC** normalization + lowercase.
- **Latin-only diacritic stripping**: combining marks (`\p{Mn}`) are removed strictly on Latin characters (`Beyoncé → beyonce`) while Tamil, Devanagari, and other non-Latin vowel signs/viramas remain untouched.
- Drops edition/remaster noise (`(Remastered 2011)`, `- Single Version`, `(From "...")`) while preserving version keywords (`Live`, `Remix`, `Acoustic`, `Cover`, `Slowed`) so studio vs live/remix versions are never conflated.

### Scoring Formula (`LyricsMatchScorer`)
- **Hard duration guard**: Rejects any candidate where `|candidate.duration - track.duration| > 3 s`.
- **Title similarity** (`0.40` weight): Blend of Jaro-Winkler (`0.45`) and Token Dice (`0.55`).
- **Artist similarity** (`0.30` weight): Best match across primary + featured artists (`feat.` / `ft.`).
- **Album similarity** (`0.10` weight when both exist; proportional weight re-normalization when absent).
- **Duration closeness** (`0.20` weight): Full score within `<= 1 s`, linear decay to `0` at `3 s`.
- **Acceptance**: Score `>= 0.80`, zero version-keyword mismatch (`Live`, `Remix`, etc.), and duration diff `<= 3 s`. Ties break in favor of `syncedLyrics`.

---

## 3. LRC Parser (`EnhancedLrcParser`)
- Parses `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss]`, and multi-timestamp lines (`[00:12.00][01:05.50]text`).
- Applies `[offset:+/-ms]` cleanly and retains `[ar:]`, `[ti:]`, `[al:]`, `[by:]`, `[length:]` metadata.
- Extracts enhanced `<mm:ss.xx>` word-level timing spans cleanly into `LyricWordSpan` while keeping display text readable.
- Keeps empty-text lines for instrumental gaps, counts malformed bracket lines without crashing, and resolves the active line via $O(\log N)$ binary search (`findActiveLineIndex`).

---

## 4. Settings & Privacy
Located under **Settings → Lyrics & LRCLIB**:
- **Fetch Lyrics Online (LRCLIB)**: Optional toggle (sent only with `User-Agent: Yaazh/1.0 (https://github.com/sureshsoudararajan/Yaazh)`). Privacy notice explains that track title, artist, album, and duration are sent to `lrclib.net` only when local sources are absent.
- **Prefer Synced Lyrics (.LRC)**: Selects synchronized lines over plain text when both are available.
- **Clear Lyrics Cache**: Wipes cached and negative entries from `lyrics_cache` and `lyrics`.
- **Fetch Library Lyrics**: Rate-limited (350 ms spacing), pausable/resumable background job with progress reporting.

---

## 5. Adding a New `LyricsProvider`

1. Implement the pluggable interface in `:domain` ([Repositories.kt](file:///home/ubuntu/Yaazh/domain/src/main/kotlin/com/sureshsoudararajan/yaazh/domain/repository/Repositories.kt)):
   ```kotlin
   interface LyricsProvider {
       val providerId: String
       suspend fun fetchByTags(query: LyricsQuery): LyricsProviderResult
       suspend fun search(query: LyricsQuery): List<LyricsSearchCandidate>
   }
   ```
2. Score returned candidates through `LyricsMatchScorer.score(query, candidate)` and enforce the `0.80` confidence threshold and `3 s` duration check inside `fetchByTags`.
3. Inject `LyricsHttpClient` (10 s timeouts, exponential backoff on 5xx, no retries on 404) so your provider stays unit-testable without hitting the network.
4. Bind your provider or composite chain in `DataModule.bindLyricsProvider`.
