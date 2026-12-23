# AntiFreecam

> [!WARNING]
> **We strongly do not recommend using AntiFreecam in the Nether or The End.**
> Terrain masking breaks in those dimensions. Keep AntiFreecam restricted to the Overworld
> until Nether/End support is fixed in a future release. If you still enable it there, you
> do so at your own risk.

Server-side terrain visibility for **Paper 1.21.0-26.4.0**. Players (including freecam / x-ray clients)
only receive the landscape shell and the line-of-sight visible terrain around them; hidden caves, ores, chests
and tunnels below the surface are replaced with natural rock before the chunk reaches the client.

AntiFreecam is the terrain policy of the ServerDev stack. Terrain caching, ray tracing and chunk resends
live in [AntiCore](https://github.com/csgo228cheese-blip/AntiCore), shared with the other modules:

| Module | Responsibility |
|---|---|
| [AntiCore](https://github.com/csgo228cheese-blip/AntiCore) | Terrain cache, ray tracing, visibility snapshots, resend scheduler |
| **AntiFreecam** (this plugin) | Which blocks below the surface band are hidden and with what fill |
| [AntiESP](https://github.com/csgo228cheese-blip/AntiESP) | Entity visibility |
| [AntiXray](https://github.com/csgo228cheese-blip/AntiXray) | Ray-traced ore hiding |
| [AntiBaritone](https://github.com/csgo228cheese-blip/AntiBaritone) | Baritone and pathfinding-automation detection (standalone; shares only PacketEvents) |
| [AntiScope](https://github.com/csgo228cheese-blip/AntiScope) | Client mod detection, device ids and persistent player statistics (standalone; shares only PacketEvents) |
| [AntiCheat](https://github.com/csgo228cheese-blip/AntiCheat) | Simulation anticheat with ServerDev detection extensions |

## Requirements

* Paper 1.21.0–26.4.0 (or a compatible fork)
* Java 21 for 1.21.x, Java 25 for 26.x
* [AntiCore](https://github.com/csgo228cheese-blip/AntiCore) 1.9.0
* PacketEvents 2.15.1 (installed as a server plugin)

26.4.1 is not supported until PacketEvents 2.15.2 is released. 1.20.x is not supported.

## Build

```bash
mvn clean package
```

The plugin is written to `plugin/target/AntiFreecam-1.2.9.jar`.

```bash
mvn test
```

## Install

1. Put `packetevents-spigot-2.15.1.jar`, `AntiCore-1.9.0.jar` and `AntiFreecam-1.2.9.jar` in `plugins/`.
2. Restart the server. `config.yml` is created on first start.

AntiFreecam declares AntiCore as a required Paper plugin dependency with `join-classpath: true`.

## How it works

AntiFreecam registers a `TerrainMaskLayer` with AntiCore. For every chunk column, AntiCore supplies the
real parsed terrain and the player's current visibility snapshot; the layer:

* keeps the top `surface-layers` blocks of every landscape column real (landscape and minimap
  protection). The landscape surface is the highest solid block; sky-exposed water, leaves and logs
  are skipped, so an ocean or a tree canopy never hides the ground under it;
* keeps the line-of-sight visible volume from the eye real, including exposed cave walls, visible
  liquids and visible ores/chests. Solid rock is never traversed, so caves, lakes and dripstone behind
  walls stay masked; the pass is computed by AntiCore's breadth-first voxel line-of-sight;
* hides open caves/shafts by filling hidden **air** with the section's dominant solid natural material
  (`fill-material: AUTO`) or an explicit material. Air above hidden liquids is filled as well. Hidden
  liquid block updates (source and flowing levels) are filtered, so flowing lava/water cannot leak
  through block-change packets; visible liquid updates still pass; open air below a natural floating
  island (including an island above normal ground) stays real while the island interior is masked
  normally, and cave roofs connected to ground across a chunk border stay masked;
* keeps hidden **solid rock/soil terrain** (stone, granite, diorite, andesite, deepslate, tuff,
  gravel, dirt, sand, ...) at its original block type, so mines do not turn into a uniform grey stone
  wall; hidden liquids (water, lava), pointed dripstone, ores, chests and other non-solid/non-terrain
  blocks are replaced by fill;
* the protected surface band overlays the incoming column, so AntiXray's decision for ores inside
  the band is respected instead of being re-revealed by the shared base;
* does not mask spectators: freecam/spectator clients see the same protected columns as survival
  players;
* strips block entities / block actions / break animations; light masking is off by default so
  preserved terrain keeps its natural lighting;
* cancels particles, sounds and effects originating from hidden blocks;
* rejects digging/placing on hidden blocks beyond interaction reach.

The expensive masked form of a column is player-independent for most chunks at a large view distance.
AntiFreecam caches that base mask per chunk and only builds a per-player mask for chunks where the player
actually has visible sections.

Visibility changes are sent by AntiCore as incremental `MULTI_BLOCK_CHANGE` updates instead of full
chunk columns, so revealing new terrain does not hitch the client or desync anticheat world caches.
A direct block edit (digging or placing) forces a full chunk resend of the touched chunk(s) even when
fewer than `resend.min-changed-blocks` blocks changed, so digging does not leave stale replacer blocks
in front of the player. The server
remains authoritative for collision: removing a block client-side cannot make the player fall through
terrain the server still has. AntiCore and AntiFreecam both run on Paper's global region scheduler; ray
casting is asynchronous, packet masking runs on the Netty thread.

## Configuration

`config.yml` is created on first start. Sphere radius, ocean grid, look-ahead, worker threads and
resend budgets are configured in **AntiCore's** `config.yml`, because AntiFreecam, AntiESP and AntiXray
share one visibility computation. Block transparency overrides (`landscape.transparent-blocks`, `landscape.opaque-blocks`) and player-build transparency (`landscape.player-builds-transparent`, default `false`) are configured in AntiCore's `config.yml`; changing them requires `/anticore reload`.

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch |
| `default-enabled` | `true` | Default for worlds not listed under `worlds` |
| `surface-layers` | `5` | Top N blocks of each column stay real |
| `fill-material` | `AUTO` | Hidden-block material (`AUTO` = dominant natural material) |
| `structures.exempt-enabled` | `true` | Keep configured generated structures completely real |
| `structures.exempt` | surface structures | Structure keys (`minecraft:mansion`, `minecraft:pillager_outpost`, ... or `*`) whose bounding boxes are never masked |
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

Generated structures listed under `structures.exempt` (woodland mansions, pillager outposts,
villages, temples, huts, shipwrecks, ocean ruins, ruined portals, monuments, trail ruins, end
cities by default) are indexed from `Chunk#getStructures()` on the server thread. Their bounding
boxes are passed to the core masker, so interiors, air, chests and blocks stay exactly as the
server sent them; underground dungeons (mineshafts, strongholds, ancient cities, trial chambers)
remain hidden. Use `exempt-enabled: false` to mask everything, or `exempt: ["*"]` to exempt every
structure. `/antifreecam reload` rebuilds the index for loaded chunks.

## Localization and per-world

`language: en_EN|ru_RU` selects `messages.yml` or `messages_ru_RU.yml`;
`player-locale: true` follows each player's `Player#locale()` (`ru` → Russian, any other
locale → English); console/non-player senders use `language`.
`update-check: true` performs one asynchronous GitHub release check on startup.

`worlds.<worldName>` supports `enabled`, `surface-layers` and `fill-material`. World names
are Bukkit names, matching Multiverse-Core (`/mv list`). The shared per-chunk base mask is
built once and only visible blocks are restored per player, so a crowd in one chunk does
not recompute the whole column per player.

## Commands

| Command | Permission | Description |
|---|---|---|
| `/antifreecam help` | `antifreecam.command.help` | command list |
| `/antifreecam status` | `antifreecam.command.status` | settings, cached base masks, per-player masks |
| `/antifreecam reload` | `antifreecam.command.reload` | reload config/messages and re-send the neighbourhood |
| `/antifreecam block` | `antifreecam.command.block` | inspect the block you are looking at |
| `/antifreecam debug` | `antifreecam.command.debug` | toggle debug logging |

`antifreecam.admin` (default `op`) grants every `antifreecam.command.*` node as a
child. `antifreecam.bypass` (default `false`) skips all terrain masking for that
player. Alias: `/afc`. Visibility/resend statistics: `/anticore status`.

## Compatibility notes

* **Orebfuscator** — not recommended alongside this stack. Orebfuscator uses ProtocolLib, which intercepts
  outbound chunks before PacketEvents; AntiCore would cache Orebfuscator's decoy column as "real" terrain,
  corrupting surface and line-of-sight data. The earlier workaround moved Orebfuscator's random blocks out
  of the world Y range. Use **AntiXray** instead: it is GPLv3, shares AntiCore's per-player sphere
  visibility, uses PacketEvents only, and includes Orebfuscator-style weighted random replacements and
  layer obfuscation.
* **AntiESP** — independent; it owns entities only. Both can run together.

## License

MIT

