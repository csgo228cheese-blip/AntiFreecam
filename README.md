# AntiFreecam

Server-side terrain visibility for **Paper 1.21.11** with partial ray-traced line of
sight. Players (including freecam/x-ray clients) only receive the landscape shell and
the terrain they can legitimately see; hidden caves, ores, chests and tunnels below the
surface are replaced with natural rock before the chunk reaches the client.

AntiFreecam is the terrain module of a small server-side stack:

* **AntiFreecam** — terrain and block visibility (this plugin).
* **AntiESP** — entity visibility (optional sibling plugin).
* **Orebfuscator** — visible-ore obfuscation (optional; see the note below).

## Requirements

* Paper 1.21.11 (or a compatible fork)
* Java 21
* PacketEvents 2.15.0 (installed as a server plugin)

## Build

```bash
mvn clean package
```

The shaded plugin is written to `plugin/target/AntiFreecam-1.0.0.jar`.

Run the unit tests with:

```bash
mvn test
```

## Install

1. Put `packetevents-spigot-2.15.0.jar` in `plugins/`.
2. Put `AntiFreecam-1.0.0.jar` in `plugins/`.
3. Restart the server. The default `config.yml` is created on first start.

## How it works

* The top five blocks of every column stay real, so minimaps and the visible landscape
  are not broken.
* Everything below that shell is replaced with the section's dominant natural material
  (or a configured fill) unless the player has line of sight.
* Visibility is computed per player from:
  * a near flood fill through non-occluding blocks;
  * a spherical fan of 512 rays up to 40 blocks;
  * one dilation pass that expands ray paths to the full tunnel cross-section.
* Air, cave air, water, lava and other transparent media are classified separately;
  lava is treated as visually opaque.
* Chunk data, block changes, block entities, break animations, world sounds, particles
  and effects are filtered only when the target block is hidden for that player.
* Interaction with hidden blocks beyond vanilla reach is rejected.

## Configuration

`config.yml` is documented inline. Core defaults:

```yaml
surface-layers: 5
fill-material: AUTO

visibility:
  reveal-radius: 40
  near-radius: 6
  dilation-radius: 16
  ray-count: 512
  update-interval-ticks: 4
  movement-threshold: 2.0
  max-millis-per-tick: 4

masking:
  hide-light: true
  filter-block-entities: true
  filter-block-actions: true
  filter-effects: true
  filter-sounds: true
  max-chunk-resends-per-tick: 8
  resend-min-changed-blocks: 24

interaction:
  guard: true
  reach: 6.0
```

Worlds can override `enabled`, `surface-layers` and `fill-material`.

## Commands and permissions

| Command | Permission | Description |
| --- | --- | --- |
| `/antifreecam status` | `antifreecam.admin` | runtime counters and timings |
| `/antifreecam reload` | `antifreecam.admin` | reload configuration and messages |
| `/antifreecam debug` | `antifreecam.admin` | toggle detailed logging |
| `/antifreecam block <x> <y> <z>` | `antifreecam.admin` | inspect a block's visibility |

`antifreecam.bypass` (default `false`) lets a player skip all terrain masking.

## Optional integrations

* **AntiESP** — install it next to AntiFreecam. AntiFreecam never touches entity
  packets; AntiESP never touches terrain packets.
* **Orebfuscator** — keep its ore obfuscation, but move the `randomBlocks.section-global`
  section outside the playable Y range (`minY: 5000`, `maxY: 5001`). Orebfuscator's
  default cave-air replacement rewrites air into stone before AntiFreecam sees the
  chunk and destroys the line-of-sight signal. Ore obfuscation itself remains active.

## License

MIT — see `LICENSE`.