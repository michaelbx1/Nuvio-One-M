# Nuvio One enhanced development

Target Android TV and Android mobile, maintaining separate repositories and native navigation. Preserve existing features and preferences; use isolated development branches.

## Requirements
- Playback: relocate Live TV tab, Content Warnings, Pinned stream sources and Background stream prefetch from Nuvio Enhanced; remove Player Status Overlay only.
- Content & Discovery: existing Addons and Plugins lists with vetted popular and recent English and Spanish sources; CloudStream/CS3 below Plugins, subject to compatibility, authorization and extension security. Preserve media servers.
- Notifications: independent IPTV provider and Nuvio addon switches for newly added movies/shows and newly released movies/episodes; deduplicate and link to content.
- Integrations: only Connected Services, Ratings & Reviews and Anime-Skip. Preserve TorBox and Premiumize; evaluate Real-Debrid, AllDebrid, Debrid-Link, EasyDebrid, Offcloud, Put.io and Google Drive. Secure credentials, account status, preferred service and supported fallback.
- Ratings: migrate TMDB/MDBList configuration; evaluate IMDb, Rotten Tomatoes critic/audience, Metacritic critic/user, Trakt, Letterboxd, FilmAffinity, MyAnimeList and AniList; independent toggles and display settings, licensed APIs only.
- Cloud library: All and individual connected providers; browse, search, refresh, play supported files and isolate provider failures.
- Google Drive: OAuth with appropriate media scopes separate from backup; browse authorized existing videos, stream through native player with seeking, subtitles, audio tracks and resume. Download directly to Drive using bounded buffers/resumable uploads where supported; upload existing downloads (copy) or move only after verified completion; bulk episodes/seasons/series, folder organization, transfer progress, retry, cancel, storage checks. Mobile-only Wi-Fi restriction. No DRM bypass.
- Trailers and screensaver: independent settings and sound; TV OK plays featured movie through normal playback flow; mobile tap equivalent. Review user trailer patch and showcase before implementation.
- OneTube: automatic focused previews, sound switch, 5/15/30 second duration, stop on focus change, one active preview, full video on OK/tap; mobile-only Wi-Fi option; proposed default 15 seconds muted, 2-second focus delay.
- Updates: verify platform-specific upstreams, merge compatible changes into custom forks, review conflicts, test and publish signed APKs from own releases. Preserve settings and custom code. Never embed signing secrets or tokens.

## Acceptance gates
Baseline build; preference migration tests; TV D-pad and mobile touch tests; provider API and licensing verification; OAuth and token refresh; interrupted transfer and checksum verification; playback and seeking tests; notification deduplication; upstream conflict handling; signed APK installation/update tests. No feature is complete until implemented and tested.
