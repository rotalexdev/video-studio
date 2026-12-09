# Studio webApp delivery: download the bundle from the GitHub Release (Phase 4/7)

Objective: production launches never compile the webApp locally. `studio serve` ensures the webApp bundle is present — downloaded from the matching GitHub Release, sha256-verified, cached per version — then serves it same-origin on the backend port. No separate dev-port mode. Decision recorded in PLAN §18 (2026-12-08).
Branch (future implementation): `feat/studio-webapp-delivery`.
Test runner: Gradle + CI only; the fetcher is injectable so tests never touch the network.

## Specs

S1. **Bundle source precedence** when the studio starts: (1) a local webApp build if present (developer path via `studio build`), (2) the per-version cache, (3) download from the GitHub Release, (4) fail with guidance (build locally or connect once). The API works regardless: without any bundle, `/` answers the current JSON 404 and every `/api/*` route stays functional.

S2. **Deterministic release URL.** A released CLI embeds its exact version, so the bundle URL is `https://github.com/rotalexdev/video-studio/releases/download/v<cli-version>/video-studio-webapp-<cli-version>.zip` — no GitHub API lookup (no rate-limit exposure). SNAPSHOT builds resolve the latest release's `v*` tag instead.

S3. **Integrity.** The download is verified against `checksums.txt` from the same release (sha256 of the zip); a mismatch aborts installation and never reaches the cache. Extraction is traversal-safe (entries confined to the target version directory; absolute/`..` entries rejected).

S4. **Cache.** Bundles live under a per-version cache directory (e.g. `~/.cache/video-studio/webapp/<version>/`); a verified cached bundle is reused offline without re-downloading. No cleanup/GC in this unit beyond keeping the running version.

S5. **Release assets.** The release workflow publishes `video-studio-webapp-<version>.zip` (the built webApp bundle: host page + js/wasm assets) and `checksums.txt` (sha256 lines) on every non-dry-run release, so S2/S3 have something to fetch.

S6. **No double-port dev mode.** Development uses the same single backend port: rebuild the bundle (`studio build`, developer-only) or use the downloaded release bundle; there is no separate web dev server and no CORS enablement for it.

S7. **Testability.** The HTTP fetch is behind an injectable interface (like `StudioAudioServices`); tests drive it with in-memory zips covering: happy-path install, checksum mismatch rejected, traversal entry rejected, cache hit skips fetch, offline fallback to cache, and no-bundle guidance error.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4, S7 | inline | completed | RED run `48193612356`: unresolved `WebAppDelivery`/`WebAppFetcher` |
| T2 | S1–S4 | inline | completed | `WebAppDelivery` + `KtorWebAppFetcher`, `serve` wiring (commits `6422b03`, `d987efc`) |
| T3 | S5 | inline | completed | Release workflow packages `video-studio-webapp-<version>.zip` + `checksums.txt` (commit `6422b03`) |
| T4 | S1–S7 | inline | completed | CI green `48194451532` (Ubuntu+Windows+acceptance); README; PR; merge on green |

## Log

L1 (user): "El modo dev doble puerto no es necesario… `video-studio studio build` no me gusta porque en producción, cuando lanzamos `video-studio studio`, va a descargarse desde los releases disponible (la última) los archivos necesarios de la webApp" — production must download the webApp from releases instead of building locally; drop the double-port dev mode.

L2 (assistant): Recorded in PLAN §18 same day. Deterministic versioned URL preferred over "latest" API lookup for released CLIs (embedded version is exact); latest-release resolution only for SNAPSHOT builds. `studio build` stays as the developer path and takes precedence when a local build exists.

L3 (assistant): GREEN `48194451532` after one compile fix (`Stream.max(...).orElse(null)` instead of the collection-only `maxWithOrNull`). Tests pin: deterministic release URLs, checksum verification and mismatch rejection, zip traversal rejection, missing-index rejection, SNAPSHOT latest-resolution, offline newest-cache fallback, local-build precedence with zero fetches, cache-hit without refetch, and the guidance error. No network in tests (injectable fetcher).
