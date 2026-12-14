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
- When playback becomes unresponsive after seeking, the player no longer freezes the whole app: the back button keeps working and the player exits cleanly instead of hanging until you force-stop it.
