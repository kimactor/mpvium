## Unreleased

<!-- Scratch pad. One short line per user-facing change while you work.
     At release time these are rewritten into the announcement style used in
     CHANGELOG.md — see AGENTS.md "What's New". -->

### Added

- JAV performer profiles support aliases, descriptions, merging, unmerging, and portrait refresh.
- JAV library has browse pages for studios, labels, series, directors, and genres.
- JAV statistics show totals, top performers, top studios, top genres, and recent activity.

### Changed

- In the Modern player, dragging the seekbar now commits one seek when you release it, so playback stays smooth instead of dropping frames during the drag.

### Fixed

- One JAV performer scraped under several names no longer appears as separate people with split stats.
- Starting a large video no longer risks a player UI stall while the decoder initializes.
- Deleting a video outside the app now removes its JAV entry and cached cover the next time the JAV library opens.
- Seeking in a JAV video no longer freezes the player when the audio core stalls; the player restarts instead.
- After that restart the video reopens at the position where it stopped, and a notification lets you resume with one tap instead of finding the file again.
- When playback becomes unresponsive after seeking, the player no longer freezes the whole app: the back button keeps working and the player exits cleanly instead of hanging until you force-stop it.
- Tapping a JAV library video whose file moved or was re-indexed no longer opens a silent black player: the app finds the file again when it can, and shows an error instead of a black screen when the file is truly gone.
- Starting a video from the JAV library no longer ends with the system killing the app about ten seconds in: the playback service now posts its notification before reading player state, so a slow or wedged player can no longer trip the foreground-service timeout.
