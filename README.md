# resonance-server — Phase 1

Server skeleton, auth, and device management for the [Resonance](../resonance)
Android app's companion backend. Corresponds to Phase 1 of the roadmap:
Spring Boot project, Postgres via Compose, Flyway migrations for
`users`/`devices`, and login/refresh/device endpoints.

## What's here

- Spring Boot 3.3 (Java 21), Spring Security (stateless JWT), Spring Data JPA
- PostgreSQL via Flyway migration (`V1__init.sql`): `users`, `devices`, and a
  `uuid_generate_v7()` function used as the PK scheme for every table going
  forward (time-ordered, globally unique)
- `POST /api/v1/auth/login` — username/password, registers the calling
  device inline, returns an access JWT (15 min) + opaque refresh token (30
  days, rotated on every use, stored server-side only as a SHA-256 hash)
- `POST /api/v1/auth/refresh` — rotates the refresh token
- `POST /api/v1/auth/logout` — clears the refresh token for one device
- `GET /api/v1/devices`, `PATCH /api/v1/devices/{id}`, `DELETE /api/v1/devices/{id}`
  (revoke) — all scoped to the authenticated user's own devices

**Scope cut from the original design doc:** device registration happens
inline as part of `/auth/login` rather than via a separate short-lived
pairing-code flow. For a single-user server this is simpler and just as
safe (the new device already has to present the password once); the
pairing-code flow is worth adding later specifically for a web client you
don't want to type a password into.

## Local setup

Requires Java 21 and Maven (with normal access to Maven Central — this
was written in a sandboxed environment with no outbound network, so **it
has not been compiled or run yet**. Build it locally first: `mvn clean
verify` before you rely on it.)

```bash
# 1. Start Postgres
docker compose up -d postgres

# 2. Run the app (env vars below create your one user on first boot)
SEED_USERNAME=ash SEED_PASSWORD='change-me' \
JWT_SECRET=$(openssl rand -base64 32) \
mvn spring-boot:run
```

`JWT_SECRET` must be a base64-encoded value — `openssl rand -base64 32`
gives you a fresh 256-bit one. Keep whatever you generate; changing it
invalidates every outstanding access token.

## Verify (matches the Phase 1 checklist: "can register a device and get a
valid JWT via curl")

```bash
# Log in — this also registers "My Test Client" as a device and returns tokens
curl -s -X POST http://localhost:8443/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{
    "username": "ash",
    "password": "change-me",
    "deviceName": "My Test Client",
    "platform": "DESKTOP"
  }' | tee /tmp/login.json

ACCESS_TOKEN=$(jq -r .accessToken /tmp/login.json)
REFRESH_TOKEN=$(jq -r .refreshToken /tmp/login.json)
DEVICE_ID=$(jq -r .deviceId /tmp/login.json)

# Use the access token on an authenticated endpoint
curl -s http://localhost:8443/api/v1/devices \
  -H "Authorization: Bearer $ACCESS_TOKEN" | jq

# Rotate via refresh
curl -s -X POST http://localhost:8443/api/v1/auth/refresh \
  -H 'Content-Type: application/json' \
  -d "{\"deviceId\": \"$DEVICE_ID\", \"refreshToken\": \"$REFRESH_TOKEN\"}" | jq

# Revoke the device
curl -s -X DELETE "http://localhost:8443/api/v1/devices/$DEVICE_ID" \
  -H "Authorization: Bearer $ACCESS_TOKEN" -w '%{http_code}\n'

# The old refresh token should now fail
curl -s -X POST http://localhost:8443/api/v1/auth/refresh \
  -H 'Content-Type: application/json' \
  -d "{\"deviceId\": \"$DEVICE_ID\", \"refreshToken\": \"$REFRESH_TOKEN\"}" -w '\n%{http_code}\n'
```

## Not in Phase 1 (by design)

Library, streaming, uploads, sync, WebSocket control plane, YT resolution —
all later phases per the roadmap. This phase is deliberately just enough
to prove auth + device lifecycle end-to-end before anything else is built
on top of it.

## Local genre classification

`tools/classify_genres.py` predicts a broad genre from the audio waveform using
the pretrained `dima806/music_genres_classification` model (Apache-2.0, trained
on GTZAN's ten genres). The model weights are downloaded on first use; song audio
is processed locally. Install the optional dependencies with:

```bash
python3 -m pip install -r tools/requirements-genre-classifier.txt
```

Preview predictions for a library:

```bash
python3 tools/classify_genres.py \
  --db-url 'postgresql://resonance:YOUR_PASSWORD@localhost:5433/resonance' \
  --owner-id YOUR_USER_UUID
```

Add `--apply` to save predictions to the tracks table. By default, every local
track is classified, replacing any existing genre when applied. Add
`--only-missing` to skip tracks that already have a genre. Supply `--data-root`
if the library's storage directory is not `./data`. Predictions are broad
estimates, not definitive labels.

## Background audio analysis

Local-upload audio is analyzed asynchronously after the application is ready.
Each queued job is keyed by media-file ID, its existing SHA-256 content hash,
and `analysis-version`; track title/artist/album edits do not invalidate it.
The V9 Flyway migration stores job state and one compact JSON result per
content/version. Raw PCM and per-frame FFT values are discarded.

The analyzer uses FFmpeg to decode MP3, FLAC, AAC/M4A, OGG/Opus, WAV, and other
formats supported by the installed FFmpeg build. It also uses `ffprobe` to read
source rate, channel count, and duration. The Docker runtime image installs both
through Alpine's `ffmpeg` package. For local development, install FFmpeg and
ensure `ffmpeg` and `ffprobe` are on `PATH`; on Windows, set
`RESONANCE_FFMPEG_PATH` and `RESONANCE_FFPROBE_PATH` to the executable paths.
This dependency is external to Java and performs the codec-specific decoding.

Decoded interleaved PCM is streamed in fixed-size buffers, resampled to 22.05
kHz by FFmpeg, and downmixed to mono by averaging channel samples. The DSP keeps
only its configured FFT frame/overlap, accumulators, and waveform buckets. It
uses a Hann window and defaults to FFT size 2048 and hop size 512. Magnitudes
are coherent-gain corrected linear amplitudes; RMS and peak are linear full-scale
values, not dB. Spectral bandwidth is magnitude-weighted standard deviation,
rolloff is the 85% cumulative-magnitude frequency, flux is positive change in
L1-normalized magnitude, and frequency bands contain mean squared magnitude.

Useful settings live under `resonance.audio-analysis` in `application.yml`:

| Setting | Default | Environment variable |
| --- | ---: | --- |
| `enabled` | `true` | `RESONANCE_AUDIO_ANALYSIS_ENABLED` |
| `worker-count` | `1` | `RESONANCE_AUDIO_ANALYSIS_WORKER_COUNT` |
| `batch-size` | `10` | `RESONANCE_AUDIO_ANALYSIS_BATCH_SIZE` |
| `sample-rate` | `22050` | `RESONANCE_AUDIO_ANALYSIS_SAMPLE_RATE` |
| `fft-size` / `hop-size` | `2048` / `512` | `RESONANCE_AUDIO_ANALYSIS_FFT_SIZE` / `RESONANCE_AUDIO_ANALYSIS_HOP_SIZE` |
| `waveform-buckets` | `4096` | `RESONANCE_AUDIO_ANALYSIS_WAVEFORM_BUCKETS` |
| `analysis-version` | `1` | `RESONANCE_AUDIO_ANALYSIS_VERSION` |
| `max-attempts` | `3` | `RESONANCE_AUDIO_ANALYSIS_MAX_ATTEMPTS` |

Configuration rejects non-power-of-two FFT sizes, hop sizes larger than the
FFT, and unreasonable worker/sample-rate/bucket limits. To start the initial
library run, deploy the V9 migration and start the server with analysis enabled;
the ready-event scheduler discovers at most one configured batch per poll and
workers claim jobs using PostgreSQL `SKIP LOCKED`. In-flight work is leased and
recovered after expiry on restart. A failed file is retried with backoff up to
the configured attempt limit without stopping other files.

With an authenticated access token, inspect a track using
`GET /api/v1/library/tracks/{trackId}/analysis` (`202` while pending/processing,
`200` when complete or terminally failed). Monitor the owner's current-version
queue with `GET /api/v1/library/analysis/status`. Results are associated with
the audio file, so changing metadata does not re-run analysis; changed file
hashes or analysis versions naturally produce new jobs.
