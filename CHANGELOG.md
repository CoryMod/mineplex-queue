# Changelog

## 0.1.0 - Unreleased

Initial private build for Minecraft 1.21.11.

### Added

- Fabric client mod that scans the Mineplex compass game browser for watched games.
- Watch rules for Mixed Arcade games and dedicated Mineplex categories.
- Per-watch player thresholds, including `0`.
- Per-watch join prefixes for `/sv` quick join commands.
- Optional per-watch alert sounds.
- Configurable automatic scanning, AFK pause, notifications, list limit, scan interval, debug output, and stealth menu rendering.
- Clickable join notifications in chat.
- Private Paper test plugin for reproducing Mineplex-style compass menus off Mineplex.
- Packet audit logging for private server debugging.

### Changed

- Moved private testing/debug controls to `/mpq admin`.
- Require confirmation before enabling packet audit or private test server mode.
- Keep private test server mode limited to non-Mineplex servers.

### Fixed

- Removed duplicate hotbar selection packet during scans.
- Show multiple joinable matches up to `/mpq config listlimit`.
- Improved command autocomplete for watch add/remove and config values.

### Safety

- Mineplex scans now only run after MPQ has observed a current server name matching `Lobby-#`.
- If the lobby server is unknown, manual `/mpq scan` asks you to run `/sv` once in the lobby instead of touching the compass.
