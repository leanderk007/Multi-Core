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

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseColumn;
import org.apache.commons.lang3.mutable.MutableDouble;
import org.jspecify.annotations.Nullable;

/**
 * NoiseBasedAquifer.computeSubstance. Minecraft asks for the blocks column by column. The 12 aquifer centres around a
 * block, and their horizontal distances, stay the same for 12 blocks of a column, so they are only looked up once.
 */
public final class FastAquifer {
	private static final int CENTRES = 12;
	private final Aquifer.NoiseBasedAquifer aquifer;
	private final BlockState lava = Blocks.LAVA.defaultBlockState();
	private final int[] indices = new int[CENTRES];
	private final int[] centreY = new int[CENTRES];
	private final int[] horizontal = new int[CENTRES];
	private int blockX;
	private int blockZ;
	private int yAnchor;
	private boolean hasCentres;

	public FastAquifer(final Aquifer.NoiseBasedAquifer aquifer) {
		this.aquifer = aquifer;
	}

	private void findCentres(final int yAnchor) {
		Aquifer.NoiseBasedAquifer aquifer = this.aquifer;
		int xAnchor = this.blockX - 5 >> 4;
		int zAnchor = this.blockZ - 5 >> 4;
		int next = 0;
		// The order matters: of two centres at the same distance the later one counts as closer.
		for (int x1 = 0; x1 <= 1; x1++) {
			for (int y1 = -1; y1 <= 1; y1++) {
				for (int z1 = 0; z1 <= 1; z1++) {
					int gridX = xAnchor + x1;
					int gridY = yAnchor + y1;
					int gridZ = zAnchor + z1;
					int index = aquifer.getIndex(gridX, gridY, gridZ);
					long location = aquifer.aquiferLocationCache[index];
					if (location == Long.MAX_VALUE) {
						RandomSource random = aquifer.positionalRandomFactory.at(gridX, gridY, gridZ);
						location = BlockPos.asLong((gridX << 4) + random.nextInt(10), gridY * 12 + random.nextInt(9), (gridZ << 4) + random.nextInt(10));
						aquifer.aquiferLocationCache[index] = location;
					}

					int dx = BlockPos.getX(location) - this.blockX;
					int dz = BlockPos.getZ(location) - this.blockZ;
					this.indices[next] = index;
					this.centreY[next] = BlockPos.getY(location);
					this.horizontal[next] = dx * dx + dz * dz;
					next++;
				}
			}
		}

		this.yAnchor = yAnchor;
		this.hasCentres = true;
	}

	/** SharedConstants.DEBUG_DISABLE_FLUID_GENERATION must be off. */
	public @Nullable BlockState compute(final int blockX, final int blockY, final int blockZ, final double density) {
		if (density > 0.0) {
			this.aquifer.shouldScheduleFluidUpdate = false;
			return NoiseColumn.SOLID;
		}

		if (blockX != this.blockX || blockZ != this.blockZ) {
			this.blockX = blockX;
			this.blockZ = blockZ;
			this.hasCentres = false;
		}

		Aquifer.NoiseBasedAquifer aquifer = this.aquifer;
		Aquifer.FluidStatus globalFluid = aquifer.globalFluidPicker.computeFluid(this.blockX, blockY, this.blockZ);
		BlockState global = blockY < globalFluid.fluidLevel() ? globalFluid.fluidType() : NoiseColumn.AIR;
		if (blockY > aquifer.skipSamplingAboveY) {
			aquifer.shouldScheduleFluidUpdate = false;
			return global;
		}

		if (global.getBlock() == Blocks.LAVA) {
			aquifer.shouldScheduleFluidUpdate = false;
			return this.lava;
		}

		int yAnchor = Math.floorDiv(blockY + 1, 12);
		if (!this.hasCentres || yAnchor != this.yAnchor) {
			this.findCentres(yAnchor);
		}

		// Distance and centre in one number, smallest first. Of two equal distances the later centre comes first.
		int first = Integer.MAX_VALUE;
		int second = Integer.MAX_VALUE;
		for (int i = 0; i < CENTRES; i++) {
			int dy = this.centreY[i] - blockY;
			int key = (this.horizontal[i] + dy * dy << 4) + (CENTRES - 1 - i);
			int larger = Math.max(first, key);
			first = Math.min(first, key);
			second = Math.min(second, larger);
		}

		int distance1 = first >> 4;
		int distance2 = second >> 4;
		int closest1 = CENTRES - 1 - (first & 15);
		int closest2 = CENTRES - 1 - (second & 15);
		double flowing = Aquifer.NoiseBasedAquifer.FLOWING_UPDATE_SIMULARITY;
		Aquifer.FluidStatus status1 = aquifer.getAquiferStatus(this.indices[closest1]);
		double similarity12 = Aquifer.NoiseBasedAquifer.similarity(distance1, distance2);
		BlockState fluid = blockY < status1.fluidLevel() ? status1.fluidType() : NoiseColumn.AIR;
		if (similarity12 <= 0.0) {
			aquifer.shouldScheduleFluidUpdate = similarity12 >= flowing && !same(status1, aquifer.getAquiferStatus(this.indices[closest2]));
			return fluid;
		}

		if (fluid.getBlock() == Blocks.WATER
			&& aquifer.globalFluidPicker.computeFluid(this.blockX, blockY - 1, this.blockZ).at(blockY - 1).getBlock() == Blocks.LAVA) {
			aquifer.shouldScheduleFluidUpdate = true;
			return fluid;
		}

		MutableDouble barrierNoise = new MutableDouble(Double.NaN);
		Aquifer.FluidStatus status2 = aquifer.getAquiferStatus(this.indices[closest2]);
		double barrier12 = similarity12 * aquifer.calculatePressure(this.blockX, blockY, this.blockZ, barrierNoise, status1, status2);
		if (density + barrier12 > 0.0) {
			aquifer.shouldScheduleFluidUpdate = false;
			return NoiseColumn.SOLID;
		}

		int third = Integer.MAX_VALUE;
		int fourth = Integer.MAX_VALUE;
		for (int i = 0; i < CENTRES; i++) {
			if (i != closest1 && i != closest2) {
				int dy = this.centreY[i] - blockY;
				int key = (this.horizontal[i] + dy * dy << 4) + (CENTRES - 1 - i);
				int larger = Math.max(third, key);
				third = Math.min(third, key);
				fourth = Math.min(fourth, larger);
			}
		}

		int distance3 = third >> 4;
		int distance4 = fourth >> 4;
		int closest3 = CENTRES - 1 - (third & 15);
		int closest4 = CENTRES - 1 - (fourth & 15);
		Aquifer.FluidStatus status3 = aquifer.getAquiferStatus(this.indices[closest3]);
		double similarity13 = Aquifer.NoiseBasedAquifer.similarity(distance1, distance3);
		if (similarity13 > 0.0) {
			double barrier13 = similarity12 * similarity13 * aquifer.calculatePressure(this.blockX, blockY, this.blockZ, barrierNoise, status1, status3);
			if (density + barrier13 > 0.0) {
				aquifer.shouldScheduleFluidUpdate = false;
				return NoiseColumn.SOLID;
			}
		}

		double similarity23 = Aquifer.NoiseBasedAquifer.similarity(distance2, distance3);
		if (similarity23 > 0.0) {
			double barrier23 = similarity12 * similarity23 * aquifer.calculatePressure(this.blockX, blockY, this.blockZ, barrierNoise, status2, status3);
			if (density + barrier23 > 0.0) {
				aquifer.shouldScheduleFluidUpdate = false;
				return NoiseColumn.SOLID;
			}
		}

		if (!same(status1, status2) || similarity23 >= flowing && !same(status2, status3) || similarity13 >= flowing && !same(status1, status3)) {
			aquifer.shouldScheduleFluidUpdate = true;
		} else {
			aquifer.shouldScheduleFluidUpdate = similarity13 >= flowing
				&& Aquifer.NoiseBasedAquifer.similarity(distance1, distance4) >= flowing
				&& !same(status1, aquifer.getAquiferStatus(this.indices[closest4]));
		}

		return fluid;
	}

	private static boolean same(final Aquifer.FluidStatus a, final Aquifer.FluidStatus b) {
		return a == b || a.fluidLevel() == b.fluidLevel() && a.fluidType() == b.fluidType();
	}
}
