# Mineplex Queue

Mineplex Queue is the working code name for a client-side Fabric mod that watches Mineplex's lobby game browser and notifies you when selected games are ready to join.

## Requirements

- Minecraft Version: `1.21.11`
- Fabric Loader `0.19.3`
- Fabric API `0.141.4+1.21.11`

## Install

1. Install Fabric Loader: https://fabricmc.net/use/installer/
2. Add Fabric API to your `mods` directory: https://www.curseforge.com/minecraft/mc-mods/fabric-api/download/8073350
3. Add Mineplex Queue to your `mods` directory: add release URL here.

## First Milestone

This first pass is intentionally simple and visible. It can open the lobby compass, click watched categories, parse their server lists, and notify when watched games reach their configured player threshold.

On Mineplex, scans only start after the mod has seen a current server name matching `Lobby-#`, such as `Lobby-2` or `Lobby-24`. Mineplex usually sends that in chat when you join a lobby; if MPQ says the lobby is unknown, run `/sv` once in the lobby and scan again.

Default watched rules:

- Mixed Arcade > Snake
- Mixed Arcade > Sheep Quest

Default threshold: `6` players. Individual watch rules can override that threshold, including `0`.

## Client Commands

- `/mpq scan` - run one scan now.
- `/mpq config` - show global configuration.
- `/mpq config enabled on|off` - enable or disable automatic checking. Manual `/mpq scan` still works.
- `/mpq config afkpause on|off` - pause automatic checking while you are idle.
- `/mpq config notifications on|off` - enable or disable match messages and alert sounds.
- `/mpq config threshold <players>` - set the default notification threshold.
- `/mpq config listlimit <matches>` - set how many joinable matches are shown per scan.
- `/mpq config interval <seconds>` - set the automatic checking interval.
- `/mpq config debug on|off` - enable or disable parser/debug chat output.
- `/mpq config stealth on|off` - enable or disable hidden menu rendering during scans.
- `/mpq admin` - show private testing/debug controls.
- `/mpq admin packetaudit on confirm` - log MPQ-relevant outgoing packet class names while MPQ scans. Use this for private-server testing.
- `/mpq admin packetaudit off` - disable packet audit logging.
- `/mpq admin testserver on confirm` - allow MPQ scans on a non-Mineplex private test server. This does not bypass the Mineplex `Lobby-#` guard.
- `/mpq admin testserver off` - disable private test server mode.
- `/mpq watch list` - show watched categories/games and thresholds.
- `/mpq watch add <game>` - add a watched Mixed Arcade game using the default threshold.
- `/mpq watch add game <game> threshold <players>` - add or update a Mixed Arcade game threshold.
- `/mpq watch add category <category> join <prefix> threshold <players>` - add or update a dedicated category, for example `/mpq watch add category The Bridges join BR threshold 0`.
- `/mpq watch add category <category> game <game> join <prefix> threshold <players> sound <sound>` - add or update a game inside a category with an optional alert, for example `/mpq watch add category Mixed Arcade game Snake join MIN threshold 0 sound minecraft:block.note_block.pling`.
- `/mpq watch add game <game> sound none` - clear the alert sound for a watched Mixed Arcade game.
- `/mpq watch remove <game>` - remove a watched Mixed Arcade game.
- `/mpq watch remove category <category>` - remove a watched dedicated category.
- `/mpq watch remove category <category> game <game>` - remove a watched game inside a category.

Config is stored at `.minecraft/config/mineplexqueue.json`.

## Private Server Testing

Use a private server to reproduce the compass/game-browser flow without testing on Mineplex:

1. Join your private test server.
2. Run `/mpq admin testserver on confirm`.
3. Run `/mpq admin packetaudit on confirm`.
4. Run `/mpq scan`.
5. Review `logs/latest.log` for `[MPQ PacketAudit]` lines. The audit intentionally filters out normal movement, keepalive, and tick packets.

Turn test server mode back off with `/mpq admin testserver off` before joining public servers.

The companion Paper test plugin lives in `paper-test-plugin/`.

Known Mineplex join prefixes:

- The Bridges: `BR`
- Cake Wars: `CW`
- Super Smash Mobs: `SSM`
- Nano Games: `NANO`
- Champions: `CH`
- Turf Wars: `TF`
- Super Paintball: `PB`
- Speed Builders: `SB`
- Minestrike: `MS`
- Mixed Arcade: `MIN`
