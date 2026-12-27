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

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

/** NoiseBasedChunkGenerator.doFill: turns densities into stone, air, water and lava. */
public final class FastFill {
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	private FastFill() {
	}

	/** Returns false, having done nothing, if this chunk needs the original code. */
	public static boolean fill(final NoiseGeneratorSettings settings, final NoiseChunk noiseChunk, final ChunkAccess chunk) {
		if (chunk.getClass() != ProtoChunk.class || SharedConstants.DEBUG_AQUIFERS || SharedConstants.DEBUG_DISABLE_FLUID_GENERATION) {
			return false;
		}

		for (int i = 0; i < chunk.getSectionsCount(); i++) {
			LevelChunkSection section = chunk.getSection(i);
			if (!section.hasOnlyAir() || section.getStates().bitsPerEntry() != 0) {
				return false;
			}
		}

		Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
		Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		if (!isNew(oceanFloor) || !isNew(worldSurface)) {
			return false;
		}

		Aquifer aquifer = noiseChunk.aquifer();
		FastAquifer fastAquifer = aquifer.getClass() == Aquifer.NoiseBasedAquifer.class ? new FastAquifer((Aquifer.NoiseBasedAquifer)aquifer) : null;
		DensityVolume volume = noiseChunk.volume();
		DensitySampler.Bound finalDensity = noiseChunk.cachingSamplers().get(settings.noiseRouter().finalDensity());
		BlockState stone = settings.defaultBlock();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		ChunkStates chunkStates = ChunkStates.current();
		chunkStates.startEmpty(chunk);
		char stoneId = chunkStates.id(stone);
		char[] ids = chunkStates.ids;

		try (ScopedDensityBuffer densityBuffer = finalDensity.sampleVolume(volume)) {
			float[] densities = densityBuffer.values;
			int yOffset = volume.minBlockY() - chunk.getMinY();
			for (int z = 0; z < volume.sizeZ(); z++) {
				int blockZ = volume.blockZ(z);
				for (int x = 0; x < volume.sizeX(); x++) {
					int blockX = volume.blockX(x);
					int densityColumn = volume.indexUnchecked(x, 0, z);
					int column = chunkStates.column(x, z) + yOffset;
					boolean floorFound = false;
					boolean surfaceFound = false;
					for (int y = volume.sizeY() - 1; y >= 0; y--) {
						float density = densities[densityColumn + y];
						BlockState state;
						if (fastAquifer != null && density > 0.0F) {
							state = stone;
						} else {
							int blockY = volume.blockY(y);
							state = fastAquifer != null ? fastAquifer.compute(blockX, blockY, blockZ, density) : aquifer.computeSubstance(blockX, blockY, blockZ, density);
							if (state == null) {
								state = stone;
							} else if (state == AIR) {
								continue;
							}

							if (aquifer.shouldScheduleFluidUpdate() && !state.getFluidState().isEmpty()) {
								chunk.markPosForPostProcessing(pos.set(blockX, blockY, blockZ));
							}
						}

						ids[column + y] = state == stone ? stoneId : chunkStates.id(state);
						// From the top down, so only the first block that counts changes a height map.
						if (!floorFound) {
							int blockY = volume.blockY(y);
							oceanFloor.update(x, blockY, z, state);
							floorFound = oceanFloor.getFirstAvailable(x, z) > blockY;
						}

						if (!surfaceFound) {
							int blockY = volume.blockY(y);
							worldSurface.update(x, blockY, z, state);
							surfaceFound = worldSurface.getFirstAvailable(x, z) > blockY;
						}
					}
				}
			}
		}

		chunkStates.writeAll(chunk);
		chunkStates.remember(chunk);
		return true;
	}

	private static boolean isNew(final Heightmap heightmap) {
		for (long value : heightmap.getRawData()) {
			if (value != 0L) {
				return false;
			}
		}

		return true;
	}
}
