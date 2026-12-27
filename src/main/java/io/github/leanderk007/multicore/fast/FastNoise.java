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

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.GradientNoise;

/**
 * PerlinNoise.addToVolume and SmearedPerlinNoise.addToVolume. Everything that only depends on the height is
 * computed once per volume and not once per column.
 */
public final class FastNoise {
	private static final float[] GRADIENT_X = {1, -1, 1, -1, 1, -1, 1, -1, 0, 0, 0, 0, 1, 0, -1, 0};
	private static final float[] GRADIENT_Y = {1, 1, -1, -1, 0, 0, 0, 0, 1, -1, 1, -1, 1, -1, 1, -1};
	private static final float[] GRADIENT_Z = {0, 0, 0, 0, 1, 1, -1, -1, 1, 1, -1, -1, 0, 1, 0, -1};
	private static final ThreadLocal<Heights> HEIGHTS = ThreadLocal.withInitial(Heights::new);

	private FastNoise() {
	}

	/** Computes the shifted height within the noise cell, see SmearedPerlinNoise. */
	public interface Fudge {
		double compute(double originalY, double relativeY);
	}

	private static final class Heights {
		private int[] floor = new int[0];
		private float[] alpha = new float[0];
		private float[] relative = new float[0];

		private void resize(final int size) {
			if (this.floor.length < size) {
				this.floor = new int[size];
				this.alpha = new float[size];
				this.relative = new float[size];
			}
		}
	}

	public static void addToVolume(
		final byte[] perms, final double offsetX, final double offsetY, final double offsetZ, final Fudge fudge,
		final DensityBuffer buffer, final DensityVolume volume, final double xzScale, final double yScale, final float amplitude
	) {
		int sizeX = volume.sizeX();
		int sizeY = volume.sizeY();
		int sizeZ = volume.sizeZ();
		Heights heights = HEIGHTS.get();
		heights.resize(sizeY);
		int[] floorYs = heights.floor;
		float[] alphaYs = heights.alpha;
		float[] relativeYs = heights.relative;
		for (int indexY = 0; indexY < sizeY; indexY++) {
			double originalY = volume.blockY(indexY) * yScale;
			double y = GradientNoise.wrap(originalY) + offsetY;
			int floorY = Mth.floor(y);
			double relativeY = y - floorY;
			floorYs[indexY] = floorY;
			alphaYs[indexY] = Mth.smoothstep((float)relativeY);
			relativeYs[indexY] = fudge == null ? (float)relativeY : (float)(relativeY - fudge.compute(originalY, relativeY));
		}

		float[] values = buffer.values;
		int index = 0;
		for (int indexZ = 0; indexZ < sizeZ; indexZ++) {
			double z = GradientNoise.wrap(volume.blockZ(indexZ) * xzScale) + offsetZ;
			int floorZ = Mth.floor(z);
			float z0 = (float)(z - floorZ);
			float z1 = z0 - 1.0F;
			float alphaZ = Mth.smoothstep(z0);

			for (int indexX = 0; indexX < sizeX; indexX++) {
				double x = GradientNoise.wrap(volume.blockX(indexX) * xzScale) + offsetX;
				int floorX = Mth.floor(x);
				float x0 = (float)(x - floorX);
				float x1 = x0 - 1.0F;
				float alphaX = Mth.smoothstep(x0);
				int permX0 = perms[floorX & 0xFF];
				int permX1 = perms[floorX + 1 & 0xFF];

				int indexY = 0;
				while (indexY < sizeY) {
					int floorY = floorYs[indexY];
					int xy00 = perms[permX0 + floorY & 0xFF] + floorZ;
					int xy01 = perms[permX0 + floorY + 1 & 0xFF] + floorZ;
					int xy10 = perms[permX1 + floorY & 0xFF] + floorZ;
					int xy11 = perms[permX1 + floorY + 1 & 0xFF] + floorZ;
					int g000 = perms[xy00 & 0xFF] & 15;
					int g100 = perms[xy10 & 0xFF] & 15;
					int g010 = perms[xy01 & 0xFF] & 15;
					int g110 = perms[xy11 & 0xFF] & 15;
					int g001 = perms[xy00 + 1 & 0xFF] & 15;
					int g101 = perms[xy10 + 1 & 0xFF] & 15;
					int g011 = perms[xy01 + 1 & 0xFF] & 15;
					int g111 = perms[xy11 + 1 & 0xFF] & 15;
					float d000 = GRADIENT_X[g000] * x0 + GRADIENT_Z[g000] * z0;
					float d100 = GRADIENT_X[g100] * x1 + GRADIENT_Z[g100] * z0;
					float d010 = GRADIENT_X[g010] * x0 + GRADIENT_Z[g010] * z0;
					float d110 = GRADIENT_X[g110] * x1 + GRADIENT_Z[g110] * z0;
					float d001 = GRADIENT_X[g001] * x0 + GRADIENT_Z[g001] * z1;
					float d101 = GRADIENT_X[g101] * x1 + GRADIENT_Z[g101] * z1;
					float d011 = GRADIENT_X[g011] * x0 + GRADIENT_Z[g011] * z1;
					float d111 = GRADIENT_X[g111] * x1 + GRADIENT_Z[g111] * z1;
					float y000 = GRADIENT_Y[g000];
					float y100 = GRADIENT_Y[g100];
					float y010 = GRADIENT_Y[g010];
					float y110 = GRADIENT_Y[g110];
					float y001 = GRADIENT_Y[g001];
					float y101 = GRADIENT_Y[g101];
					float y011 = GRADIENT_Y[g011];
					float y111 = GRADIENT_Y[g111];

					do {
						float y0 = relativeYs[indexY];
						float y1 = y0 - 1.0F;
						values[index] = values[index]
							+ amplitude
								* Mth.lerp3(
									alphaX, alphaYs[indexY], alphaZ,
									d000 + y000 * y0, d100 + y100 * y0, d010 + y010 * y1, d110 + y110 * y1,
									d001 + y001 * y0, d101 + y101 * y0, d011 + y011 * y1, d111 + y111 * y1
								);
						index++;
						indexY++;
					} while (indexY < sizeY && floorYs[indexY] == floorY);
				}
			}
		}
	}
}