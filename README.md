Copyright (c) 2026 Leander Kioutsoukis

This Source Code Form is subject to the terms of the Mozilla Public
License, v. 2.0. If a copy of the MPL was not distributed with this
file, You can obtain one at https://mozilla.org/MPL/2.0/.

SPDX-License-Identifier: MPL-2.0

# Multi-Core releases

Multi-Core is a Fabric mod that makes Minecraft faster without changing how it plays. This branch holds the finished mod. The source code is on the branch [`main`](../../tree/main).

## All releases

| Version | Date | Minecraft | Status | Download |
| --- | --- | --- | --- | --- |
| [1.2.0](#120) | 28 December 2026 | 26.4.1 | Pre-release, newest | [multi-core-1.2.0.jar](https://github.com/leanderk007/Multi-Core/releases/download/v1.2.0/multi-core-1.2.0.jar) |
| [1.1.0](#110) | 28 December 2026 | 26.4 | Pre-release | [multi-core-1.1.0.jar](https://github.com/leanderk007/Multi-Core/releases/download/v1.1.0/multi-core-1.1.0.jar) |
| [1.0.0](#100) | 27 December 2026 | 26.3 | Pre-release | [multi-core-1.0.0.jar](https://github.com/leanderk007/Multi-Core/releases/download/v1.0.0/multi-core-1.0.0.jar) |

Each version is for one version of Minecraft. The first number goes up when the mod is rebuilt in a big way, the middle one for each new version of Minecraft, and the last one for each update of the mod for that version of Minecraft.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for your version of Minecraft.
2. Download the jar from the table and put it into the `mods` folder. Nothing else is needed; the few parts of Fabric API that it uses are inside (Apache License 2.0).
3. When you update, delete the old Multi-Core jar.

> Make a copy of your worlds first. The mod has hardly been used in normal play yet.

## Compatibility

| Multi-Core | Minecraft | Fabric Loader | Java | Fabric API |
| --- | --- | --- | --- | --- |
| 1.2.0 | 26.4.1 | 0.20.1 or newer | 25 or newer | Not needed, but can be installed |
| 1.1.0 | 26.4 | 0.20.1 or newer | 25 or newer | Not needed, but can be installed |
| 1.0.0 | 26.3 | 0.20.1 or newer | 25 or newer | Not needed, but can be installed |

Forge, NeoForge and Quilt are not supported.

| System | 1.0.0, 1.1.0 and 1.2.0 |
| --- | --- |
| Windows | Tested on Windows 11 |
| macOS, Linux | Should work, not tested. The CPU core limit covers only Minecraft's worker threads there, not the whole game. |

| Where | 1.0.0, 1.1.0 and 1.2.0 |
| --- | --- |
| Singleplayer | Passes the automated tests |
| Multiplayer | Not tested. The memory saved by sharing chunks is only for singleplayer. |

| Other mod | 1.0.0, 1.1.0 and 1.2.0 |
| --- | --- |
| Sodium, Iris | Not tested. Multi-Core leaves drawing mobs and items to them. |
| Lithium | Not tested. Multi-Core leaves the searches for mobs and items to it. |
| C2ME | Not tested. Multi-Core leaves world generation to it. |

## Changes

### 1.2.0

28 December 2026, for Minecraft 26.4.1. The same changes as in 1.1.0.

### 1.1.0

28 December 2026, for Minecraft 26.4.

**New**

- Works with Minecraft 26.4, which generates land and draws items faster by itself. With Multi-Core, new land appears about twice as fast as without it, and the game starts in about 6 instead of 7.5 seconds.

**Changed**

- Parts that Minecraft 26.4 now does as fast by itself were removed, such as drawing items. Mobs are still drawn with less work.

**Known limits**

- The same as in 1.0.0.
- Memory, loading times in the running game and higher render distances were not measured again.
### 1.0.0

27 December 2026, for Minecraft 26.3. The first release.

**New**

- New land appears about three times as fast: many chunks are generated at once, with the same terrain.
- The game starts in about 8 instead of 11.5 seconds.
- Many mobs and items need less work: from 1.2 times as fast (villagers) to 17 times (large piles of items).
- In singleplayer, 45 % more chunks fit into the same memory.
- The render distance can be set up to 48 instead of 32 (needs `-Xmx4G`).
- New settings under Options > CPU Cores...: choose how many CPU cores the game may use, or leave it on Auto.
- English and German.

**Fixed**

- Nothing yet, as this is the first release.

**Known limits**

- Terrain that is already loaded is not drawn faster.
- Mobs still think as much as in Minecraft, which takes most of their time.
- Higher render distances need a little more CPU and graphics memory.

The speeds were measured on one computer (Ryzen 7 9800X3D). Results on other computers will differ.

## License

Multi-Core is subject to the terms of the Mozilla Public License, v. 2.0. The full text is in [LICENSE](LICENSE), and the source code is on the branch `main`.

Made with the help of [Claude](https://claude.com) (Anthropic)
