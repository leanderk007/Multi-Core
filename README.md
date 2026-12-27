Copyright (c) 2026 Leander Kioutsoukis

This Source Code Form is subject to the terms of the Mozilla Public
License, v. 2.0. If a copy of the MPL was not distributed with this
file, You can obtain one at https://mozilla.org/MPL/2.0/.

SPDX-License-Identifier: MPL-2.0

# Multi-Core

A Fabric mod that makes Minecraft 26.4 and 26.4.1 faster without changing how it plays:

- New land is generated about twice as fast.
- The game starts in about 6 instead of 7.5 seconds.
- Many mobs and items need less work: from 1.2 times as fast (villagers) to 18 times (large piles of items).
- In singleplayer, 45 % more chunks fit into the same memory, and the render distance goes up to 48.
- You choose how many CPU cores the game may use.

These numbers are from one computer, see [Measurements](#measurements).

> **Early version.** The automated tests pass, but the mod has hardly been used in normal play, and not at all in multiplayer or together with Sodium, Iris, Lithium or C2ME. Make a copy of your worlds first.

## What it does

- **Parallel world generation.** Minecraft computes biomes and terrain on many threads, but lays out structures and places trees, ores and buildings for one chunk at a time per dimension. Multi-Core does this for many chunks at once, as long as they cannot affect each other.
- **More chunks at once.** Around a player, Minecraft waits for four chunks to be completely ready before it starts with others, no matter how many cores there are. Multi-Core starts four for each core.
- **Faster start.** Until the menu appears, Minecraft reads thousands of classes one after the other. Multi-Core reads them ahead on up to six threads, without running any of their code early, prepares the crash report in the background and calculates only once per shape which faces of a block can hold something.
- **More land in the same memory.** In singleplayer the game has every chunk twice, for the server and for the client. With Multi-Core both use the same data for blocks, biomes and light, and whoever changes something first makes a copy for itself. Two locks in every block container, which only find programming mistakes, became a single number that finds the same mistakes. The render distance can be set up to 48 instead of 32 if Java may use at least 3.5 GB (`-Xmx4G`).
- **Cheaper calculations.** Terrain, caves, water, surfaces, ore veins, biomes and village layouts are computed with less work and the same result.
- **Many mobs and items.** Minecraft compares every mob and item with all others nearby, several times per tick. Multi-Core looks only where something can be, and finds the same ones in the same order.
- **Drawing mobs.** The same vertices are calculated with less work. Items with the same texture are drawn together by Minecraft itself since 26.4.
- **CPU core settings.** Options > CPU Cores...

It does not make terrain that is already loaded faster to draw, at any render distance, and the game tick stays on one thread. Mobs still think as much as in Minecraft, which takes most of their time.

### Modes

| Mode | What it does |
| --- | --- |
| Auto | Chooses the number of cores while you play, and leaves cores to other programs that need them. You can set the lowest and the highest number. This is the default. |
| Manual | Always uses the number of cores that you choose, from 1 to all logical cores (8 cores with 16 threads count as 16). |
| Default | Like Minecraft without this mod: no core limit and the original world generation. Open a world again after switching to or from this mode. |

- Windows: the limit covers the whole game, up to 64 logical cores. In Auto, this is the highest number; below it, only the number of worker threads changes.
- Linux, macOS and more than 64 cores: only Minecraft's worker threads are limited.

### Measurements

Ryzen 7 9800X3D (8 cores, 16 threads), with other programs running at times. Results on other computers will differ.

With Minecraft 26.4 or 26.4.1, which generate land and draw items faster than 26.3 even without mods:

| | Minecraft | Multi-Core |
| --- | --- | --- |
| Generating 2,523 chunks as fast as possible | 5.3 to 5.6 s | 2.6 s |
| From the launch of Java until the menu can be used | 7.5 to 7.6 s | 6.1 to 6.2 s |
| The same with `skipFade` | | 4.9 s |
| Tick with 5,000 items in a pile (12x12 blocks) | 46.1 ms | 2.6 ms |
| Tick with 5,000 items on 96x96 blocks | 13.4 ms | 3.4 ms |
| Tick with 1,000 cows on 16x16 blocks | 12.7 ms | 5.8 ms |
| Tick with 2,000 zombies on 48x48 blocks | 26.7 ms | 11.8 ms |
| Tick with 500 villagers on 24x24 blocks | 10.6 ms | 8.5 ms |
| Tick with 3,000 mobs on 144x144 blocks | 18.5 ms | 11.1 ms |
| CPU time of a frame with 2,000 mobs in view | 4.4 ms | 3.2 ms |
| CPU time of a frame with 5,000 items in view | 29 ms | 29 ms |

The game keeps up as long as a tick takes less than 50 ms.

The rest was measured with Minecraft 26.3 and Multi-Core 1.0.0, and not again since:

| | Minecraft | Multi-Core |
| --- | --- | --- |
| Cores' worth of work at a steady 150 chunks per second | 3.2 | 1.8 |
| Busiest thread at 150 chunks per second | 21 % | 12 % |
| Busiest logical core of the whole computer at 150 chunks per second | 37 % | 24 % |
| Typical wait for a chunk at 150 chunks per second | 91 ms | 40 ms |

Standing still in a loaded world (memory of Java after a cleanup, processor time in cores, 60 frames per second):

| | Chunks | Memory | Processor | Server tick | Graphics memory of the whole PC |
| --- | --- | --- | --- | --- | --- |
| Minecraft, render distance 32 | 3,725 | 1,079 MB | 0.27 to 0.39 cores | 1.9 ms | 2.1 GB |
| Multi-Core, render distance 32 | 3,725 | 855 MB | 0.39 cores | 1.6 ms | 2.1 GB |
| Multi-Core, render distance 39 | 5,397 | 1,079 MB | 0.53 to 0.59 cores | 1.8 ms | 2.4 GB |
| Multi-Core, render distance 48 | 7,985 | 1,443 MB | 0.72 cores | 2.7 ms | 2.5 GB |

Loading in the running game, until all chunks are there and drawn:

| | Minecraft | Multi-Core |
| --- | --- | --- |
| Opening a new world, render distance 32 (3,725 chunks) | 27.3 s | 10.4 to 10.5 s |
| Jumping to new land, render distance 32 | 27.7 s | 7.7 to 9.0 s |
| Jumping to new land, render distance 16 (1,057 chunks) | 8.9 to 10.0 s | 3.3 to 3.4 s |
| CPU time for new land, render distance 32 | 138 s | 71 to 89 s |
| Slowest 1 % of the times between frames meanwhile, render distance 32 | from 27 ms | from 41 to 45 ms |

Mobs and items:

| | Minecraft | Multi-Core |
| --- | --- | --- |
| Items in a pile until a tick takes 50 ms | 3,114 | 37,005 |
| Zombies on 48x48 blocks until a tick takes 50 ms | 2,481 | 5,376 |
| Cows on 16x16 blocks until a tick takes 50 ms (without the cramming limit) | 2,250 | 2,796 |
| CPU time of a frame with only terrain, render distance 32 | 0.9 ms | 0.9 ms |

### Same mobs, items and pictures

The tests run the same mobs and items for 160 ticks with and without Multi-Core. Afterwards the position, speed, health, age and random numbers of each one must be exactly the same. They also compare every model byte by byte, and pictures of mobs and items pixel by pixel.

### Same worlds

The tests compare Multi-Core with Minecraft's own code: every block, biome and height of the terrain in all three dimensions, decorated single chunks, and the layout of every kind of structure. Where trees of neighbouring chunks compete for the same spot, the chunk that comes first wins. That order varies in Minecraft too, so such details can differ each time a world is generated, with and without this mod. In a test with 648 chunks of Minecraft 26.3, 0.05 % of the blocks differed between two worlds from Minecraft, and 0.07 to 0.08 % between Minecraft and Multi-Core.

One thing is deliberately better: Minecraft sometimes misses a tree when it notes where the sky light starts. Multi-Core does not.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer for your version of Minecraft.
2. Put `multi-core-1.2.0.jar` (Minecraft 26.4.1) or `multi-core-1.1.0.jar` (Minecraft 26.4) into the `mods` folder. That is all: the few parts of [Fabric API](https://modrinth.com/mod/fabric-api) that it needs are inside (Apache License 2.0). If Fabric API is installed for other mods, that is fine too.

## Config

`config/multi-core.properties`

| Key | Values |
| --- | --- |
| `mode` | `auto`, `manual` or `default` |
| `cores` | For `manual`: `all`, or 1 to the number of logical cores |
| `autoMin`, `autoMax` | Limits for `auto`, with the same values |
| `parallelWorldgen` | `true` or `false`. Set it to `false` if another world generation mod misbehaves. |
| `fastTerrain` | `true` or `false`: the cheaper calculations. Set it to `false` if another world generation mod misbehaves. |
| `fastLoading` | `true` or `false`: more chunks at once. Set it to `false` if the game stutters while chunks load. |
| `lessMemory` | `true` or `false`: shared chunks and smaller locks. |
| `farDistance` | `true` or `false`: allows render distances up to 48. Read when the game starts. Without this mod, Minecraft resets a render distance above 32. |
| `fastStartup` | `true` or `false`: the faster start. |
| `skipFade` | `true` or `false` (default): skips the two seconds in which the logo fades out although everything is loaded. |
| `fastEntities` | `true` or `false`: the faster code for mobs and items. Set it to `false` if another mod for mobs, items or rendering misbehaves. |

With C2ME installed, Multi-Core leaves world generation to it. With Lithium it leaves the searches for mobs and items to it, and with Sodium or Iris the drawing. These combinations are not tested.

## Problems

Set `mode=default` in `config/multi-core.properties` to check whether Multi-Core is the cause. If it is, please open an issue with `logs/latest.log`, the list of your mods, and what you did.

## Development

Needs Java 25.

`gradlew build` builds `build/libs/multi-core-1.2.0.jar` for Minecraft 26.4.1. The command for 26.4 is in `gradle.properties`. The source of the tests is not published.

`multi-core.startup-classes.txt` lists the classes to read ahead. It should be recorded again for a new version of Minecraft (`-Xlog:class+load`), but names that no longer exist do no harm.

### Version numbers

In 1.2.0, the first number goes up when the mod is rebuilt in a big way, the middle one for each new version of Minecraft (1.0: 26.3, 1.1: 26.4, 1.2: 26.4.1), and the last one for each update of the mod for that version of Minecraft.

## License

[Mozilla Public License 2.0](LICENSE)

Multi-Core is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.

Made with the help of [Claude](https://claude.com) (Anthropic)
