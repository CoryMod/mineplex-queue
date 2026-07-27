# Mineplex Queue Test Server Plugin

Tiny Paper plugin for private Mineplex Queue testing. It recreates enough of the Mineplex compass flow for the Fabric client mod to scan without touching Mineplex.

## Build

From the main `MineplexQueue` repo folder:

```powershell
.\gradlew.bat -p paper-test-plugin build
```

Plugin jar:

```text
paper-test-plugin/build/libs/mineplex-queue-test-server-0.1.0.jar
```

## Test Flow

1. Put the plugin jar in a clean Paper server's `plugins` folder.
2. Join the private server with Mineplex Queue installed.
3. Run `/mpq config testserver on`.
4. Run `/mpq config packetaudit on`.
5. Run `/mpq scan`.

The private server log will show compass opens, category clicks, and fake `/sv` joins. The client log will show `[MPQ PacketAudit]` entries for outgoing packets during each MPQ scan.

## Commands

- `/mpqtest give` - give yourself the fake Game Browser compass.
- `/mpqtest browser` - open the fake Game Browser directly.
- `/mpqtest category <category>` - open a fake category menu directly.
- `/sv <server>` - fake join command used by MPQ join buttons.
