# AntiFreecam

Server-side terrain visibility for **Paper 1.21.11** with ray-traced line of sight. Players (including
freecam / x-ray clients) only receive the landscape shell and the terrain they can legitimately see;
hidden caves, ores, chests and tunnels below the surface are replaced with natural rock before the chunk
reaches the client.

AntiFreecam is the terrain policy of the ServerDev stack. Terrain caching, ray tracing and chunk resends
live in [AntiCore](https://github.com/csgo228cheese-blip/AntiCore), shared with the other modules:

| Module | Responsibility |
|---|---|
| [AntiCore](https://github.com/csgo228cheese-blip/AntiCore) | Terrain cache, ray tracing, visibility snapshots, resend scheduler |
| **AntiFreecam** (this plugin) | Which blocks below the surface band are hidden and with what fill |
| [AntiESP](https://github.com/csgo228cheese-blip/AntiESP) | Entity visibility |
| [AntiOre](https://github.com/csgo228cheese-blip/AntiOre) | Ore hiding |
| [AntiBaritone](https://github.com/csgo228cheese-blip/AntiBaritone) | Baritone and pathfinding-automation detection (standalone; shares only PacketEvents) |
| [AntiHide](https://github.com/csgo228cheese-blip/AntiHide) | Client mod and translation-filter detection (standalone; shares only PacketEvents) |

## Requirements

* Paper 1.21.11 (or a compatible fork)
* Java 21
* [AntiCore](https://github.com/csgo228cheese-blip/AntiCore) 1.1.0
* PacketEvents 2.15.0 (installed as a server plugin)

## Build

```bash
mvn clean package
```

The plugin is written to `plugin/target/AntiFreecam-1.0.1.jar`.

```bash
mvn test
```

## Install

1. Put `packetevents-spigot-2.15.0.jar`, `AntiCore-1.1.0.jar` and `AntiFreecam-1.0.1.jar` in `plugins/`.
2. Restart the server. `config.yml` is created on first start.

AntiFreecam declares AntiCore as a required Paper plugin dependency with `join-classpath: true`.

## How it works

AntiFreecam registers a `TerrainMaskLayer` with AntiCore. For every chunk column, AntiCore supplies the
real parsed terrain and the player's current visibility snapshot; the layer:

* keeps the top `surface-layers` blocks of every column real (landscape and minimap protection);
* keeps every block reached by AntiCore's ray tracing real, including exposed cave walls, tunnel air and
  visible ores/chests;
* keeps the **3 blocks behind every visible surface** real too (`visibility.backfill-depth: 3` in
  AntiCore). In a mine the client sees the shaft it can see plus that 3-block shell, never the cave
  system behind it. This is also the digging safety buffer: breaking a visible wall reveals real
  terrain, not the replacer material;
* fills everything else below with the section's dominant natural material (`fill-material: AUTO`) or
  an explicit material, so hidden walls look like the surrounding rock;
* blanks the light arrays of fully hidden sections and strips block entities / block actions / break
  animations;
* cancels particles, sounds and effects originating from hidden blocks;
* rejects digging/placing on hidden blocks beyond interaction reach.

The expensive masked form of a column is player-independent for most chunks at a large view distance.
AntiFreecam caches that base mask per chunk and only builds a per-player mask for chunks where the player
actually has visible sections.

Chunk resends after a visibility change are handled by AntiCore. A direct block edit (digging or
placing) forces a resend of the touched chunk(s) even when fewer than `resend.min-changed-blocks`
blocks changed, so digging does not leave stale replacer blocks in front of the player. The server
remains authoritative for collision: removing a block client-side cannot make the player fall through
terrain the server still has. AntiCore and AntiFreecam both run on Paper's global region scheduler; ray
casting is asynchronous, packet masking runs on the Netty thread.

## Configuration

`config.yml` is created on first start. Ray tracing, look-ahead, worker threads and resend budgets are
configured in **AntiCore's** `config.yml`, because AntiFreecam, AntiESP and AntiOre share one visibility
computation.

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch |
| `default-enabled` | `true` | Default for worlds not listed under `worlds` |
| `surface-layers` | `5` | Top N blocks of each column stay real |
| `fill-material` | `AUTO` | Hidden-block material (`AUTO` = dominant natural material) |
| `masking.hide-light` | `true` | Blank light of fully hidden sections |
| `masking.filter-block-entities` | `true` | Hide block entity data / break animations |
| `masking.filter-block-actions` | `true` | Hide block actions (chest opening, etc.) |
| `masking.filter-effects` | `true` | Hide particles/effects from hidden blocks |
| `masking.filter-sounds` | `true` | Hide sounds from hidden blocks |
| `interaction.guard` | `true` | Reject remote interaction with hidden blocks |
| `interaction.reach` | `6.0` | Maximum legitimate reach in blocks |
| `worlds.<name>.enabled` | `true` | Per-world switch |
| `worlds.<name>.surface-layers` | `5` | Per-world surface band |
| `worlds.<name>.fill-material` | `AUTO` | Per-world fill |
| `debug` | `false` | Verbose logging |

## Commands

| Command | Description |
|---|---|
| `/antifreecam status` | Active settings, cached base masks, base builds, per-player masks |
| `/antifreecam reload` | Reload config/messages and re-send the player neighbourhood |
| `/antifreecam debug` | Toggle debug logging |
| `/antifreecam block` | Inspect the block you are looking at (surface, visibility, masked) |

Permission: `antifreecam.admin`. Bypass: `antifreecam.bypass` (default `false`).
Visibility and resend statistics are available through `/anticore status`.

## Compatibility notes

* **Orebfuscator** — not recommended alongside this stack. Orebfuscator uses ProtocolLib, which intercepts
  outbound chunks before PacketEvents; AntiCore would cache Orebfuscator's decoy column as "real" terrain,
  corrupting surface and line-of-sight data. The earlier workaround moved Orebfuscator's random blocks out
  of the world Y range. Use **AntiOre** instead: it is GPLv3, shares AntiCore's per-player ray visibility,
  uses PacketEvents only, and now includes Orebfuscator-style weighted random replacements and layer
  obfuscation.
* **AntiESP** — independent; it owns entities only. Both can run together.

## License

MIT

