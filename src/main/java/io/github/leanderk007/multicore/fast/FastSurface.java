/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.fast;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.MaterialSystem;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import org.jspecify.annotations.Nullable;

/** MaterialSystem.buildSurface: turns stone into grass, dirt, sand, deepslate, ore veins and so on. */
public final class FastSurface {
	private FastSurface() {
	}

	/** Returns false, having done nothing, if this chunk needs the original code. */
	public static boolean build(
		final MaterialSystem system,
		final RandomState randomState,
		final BiomeManager biomeManager,
		final WorldGenerationContext generationContext,
		final ChunkAccess chunk,
		final NoiseChunk noiseChunk,
		final MaterialRule ruleSource,
		final @Nullable Set<Holder<Biome>> possibleBiomes
	) {
		if (chunk.getClass() != ProtoChunk.class
			|| chunk.getPersistedStatus().isOrAfter(ChunkStatus.TERRAIN)
			|| !chunk.hasPrimedHeightmap(Heightmap.Types.OCEAN_FLOOR_WG)
			|| !chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE_WG)) {
			return false;
		}

		BlockPos.MutableBlockPos columnPos = new BlockPos.MutableBlockPos();
		LevelHeightAccessor heightAccessor = chunk.getHeightAccessorForGeneration();
		int minY = heightAccessor.getMinY();
		int maxY = heightAccessor.getMaxY();
		BlockColumn column = new BlockColumn() {
			@Override
			public BlockState getBlock(final int blockY) {
				return chunk.getBlockState(columnPos.setY(blockY));
			}

			@Override
			public void setBlock(final int blockY, final BlockState state) {
				if (blockY >= minY && blockY <= maxY) {
					chunk.setBlockState(columnPos.setY(blockY), state);
					if (!state.getFluidState().isEmpty()) {
						chunk.markPosForPostProcessing(columnPos);
					}
				}
			}
		};

		int highestBlockY = chunk.getSectionYFromSectionIndex(chunk.getHighestFilledSectionIndex()) * 16 + 15;
		DensityVolume fullVolume = noiseChunk.volume();
		DensityVolume volume = new DensityVolume(
			fullVolume.sizeX(),
			Math.max(highestBlockY - fullVolume.minBlockY() + 1, 1),
			fullVolume.sizeZ(),
			fullVolume.minBlockX(),
			fullVolume.minBlockY(),
			fullVolume.minBlockZ()
		);
		MaterialRuleContext context = new MaterialRuleContext(
			system, randomState, volume, noiseChunk.cachingSamplers(), biomeManager::getBiome, generationContext, possibleBiomes
		);
		int endY = chunk.getMinY();
		int topY = chunk.getMaxY();
		SurfaceRules rules = new SurfaceRules(ruleSource, context, possibleBiomes, endY, topY);
		ChunkStates chunkStates = ChunkStates.current();
		chunkStates.load(chunk);
		char[] ids = chunkStates.ids;
		byte[] kinds = chunkStates.kinds;
		Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
		Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		BlockPos.MutableBlockPos blockPos = new BlockPos.MutableBlockPos();

		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int blockX = chunk.getPos().getMinBlockX() + x;
				int blockZ = chunk.getPos().getMinBlockZ() + z;
				int startingHeight = worldSurface.getFirstAvailable(x, z);
				columnPos.setX(blockX).setZ(blockZ);
				Holder<Biome> surfaceBiome = biomeManager.getBiome(blockPos.set(blockX, startingHeight, blockZ));
				if (surfaceBiome.is(Biomes.ERODED_BADLANDS)) {
					system.erodedBadlandsExtension(column, blockX, blockZ, startingHeight, chunk);
					chunkStates.loadColumn(chunk, x, z);
					kinds = chunkStates.kinds;
				}

				int height = worldSurface.getFirstAvailable(x, z);
				context.updateXZ(blockX, blockZ, MaterialSystem.getSurfaceGradientX(chunk, x, z), MaterialSystem.getSurfaceGradientZ(chunk, x, z));
				int preliminarySurface = rules.usesPreliminarySurface() ? context.getMinSurfaceLevel() : Integer.MIN_VALUE;
				// Blocks up to here cannot change the height maps.
				int deepY = Math.min(oceanFloor.getFirstAvailable(x, z), worldSurface.getFirstAvailable(x, z)) - 2;
				int start = chunkStates.column(x, z) - endY;
				int stoneAboveDepth = 0;
				int waterHeight = Integer.MIN_VALUE;
				// The lowest block of the stone that the current block belongs to.
				int stoneBottomY = Integer.MAX_VALUE;

				for (int y = Math.min(height, topY); y >= endY; y--) {
					byte kind = kinds[ids[start + y]];
					if (kind == ChunkStates.KIND_AIR) {
						stoneAboveDepth = 0;
						waterHeight = Integer.MIN_VALUE;
						continue;
					}

					if (kind == ChunkStates.KIND_FLUID) {
						if (waterHeight == Integer.MIN_VALUE) {
							waterHeight = y + 1;
						}

						continue;
					}

					stoneAboveDepth++;
					boolean abovePreliminarySurface = y >= preliminarySurface;
					SurfaceRules.Rule rule = rules.at(y, abovePreliminarySurface);
					if (rule == null || y < minY || y > maxY) {
						if (rule == null) {
							// The same for all stone down to where other rules begin.
							int end = abovePreliminarySurface ? Math.max(rules.rangeStart(y), preliminarySurface) : rules.rangeStart(y);
							int last = skipStone(ids, kinds, start + y, start + end) - start;
							stoneAboveDepth += y - last;
							y = last;
						}

						continue;
					}

					BlockState state;
					char id;
					if (rule instanceof SurfaceRules.Fixed fixed) {
						state = fixed.state;
						id = fixed.id(chunkStates);
						kinds = chunkStates.kinds;
						if (y <= deepY && kinds[id] != ChunkStates.KIND_FLUID) {
							int end = Math.max(abovePreliminarySurface ? Math.max(rules.rangeStart(y), preliminarySurface) : rules.rangeStart(y), minY);
							int last = fillStone(ids, kinds, start + y, start + end, id) - start;
							for (int section = last - endY >> 4; section <= y - endY >> 4; section++) {
								chunkStates.markChanged(section);
							}

							stoneAboveDepth += y - last;
							y = last;
							continue;
						}
					} else {
						if (stoneBottomY > y) {
							stoneBottomY = y;
							while (stoneBottomY > endY && kinds[ids[start + stoneBottomY - 1]] == ChunkStates.KIND_STONE) {
								stoneBottomY--;
							}
						}

						context.updateY(stoneAboveDepth, y - stoneBottomY + 1, waterHeight, y);
						state = rule.apply();
						if (state == null) {
							continue;
						}

						id = chunkStates.id(state);
					}

					kinds = chunkStates.kinds;
					ids[start + y] = id;
					if (y <= deepY) {
						// Written to the chunk below, a whole section at once.
						chunkStates.markChanged(y - endY >> 4);
						if (kinds[id] == ChunkStates.KIND_FLUID) {
							chunk.markPosForPostProcessing(columnPos.setY(y));
						}
					} else {
						column.setBlock(y, state);
						deepY = Math.min(oceanFloor.getFirstAvailable(x, z), worldSurface.getFirstAvailable(x, z)) - 2;
					}
				}

				if (surfaceBiome.is(Biomes.FROZEN_OCEAN) || surfaceBiome.is(Biomes.DEEP_FROZEN_OCEAN)) {
					chunkStates.writeColumn(chunk, x, z);
					system.frozenOceanExtension(context.getMinSurfaceLevel(), surfaceBiome.value(), column, blockPos, blockX, blockZ, startingHeight);
					chunkStates.loadColumn(chunk, x, z);
					kinds = chunkStates.kinds;
				}
			}
		}

		chunkStates.writeChanged(chunk);
		return true;
	}

	// Most of the work happens in these two loops. In small methods of their own, they stay compiled when new kinds of
	// rules show up and Java has to compile the large method again.

	/** Replaces this block and all stone directly below it, down to the end. Returns the index of the last one. */
	private static int fillStone(final char[] ids, final byte[] kinds, final int from, final int end, final char id) {
		int i = from;
		ids[i] = id;
		while (i > end && kinds[ids[i - 1]] == ChunkStates.KIND_STONE) {
			ids[--i] = id;
		}

		return i;
	}

	/** Returns the index of the last stone directly below this block, down to the end. */
	private static int skipStone(final char[] ids, final byte[] kinds, final int from, final int end) {
		int i = from;
		while (i > end && kinds[ids[i - 1]] == ChunkStates.KIND_STONE) {
			i--;
		}

		return i;
	}

	/** Call when the chunk's surface is done: its blocks may change from now on. */
	public static void forgetChunk() {
		ChunkStates.current().forget();
	}
}
