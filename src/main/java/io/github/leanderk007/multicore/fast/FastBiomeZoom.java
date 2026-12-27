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

import net.minecraft.util.LinearCongruentialGenerator;

/**
 * BiomeManager.getBiome: biomes are known for every fourth block, and a block takes the biome of the closest of the
 * 8 corners around it, after each corner was moved a bit at random. Corners are tried in the order of the smallest
 * distance they can possibly have, so that most of them need no random numbers at all.
 */
public final class FastBiomeZoom {
	private static final int CORNERS = 8;
	/** Dividing by 1024 is exact, so this gives the same result as the original's two steps. */
	private static final double FIDDLE_SCALE = 0.9 / 1024.0;
	/** For each of the 4x4x4 positions between the corners: the corners by their smallest possible distance. */
	private static final byte[] ORDER = new byte[64 * CORNERS];
	/** The smallest possible distances, in the same order. */
	private static final double[] MIN_DISTANCE = new double[64 * CORNERS];

	static {
		// The smallest square along one axis, for 0 to 3 quarters from the lower corner and then from the upper one.
		double[] minSquare = new double[8];
		for (int i = 0; i < 8; i++) {
			double min = Double.POSITIVE_INFINITY;
			for (int random = 0; random < 1024; random++) {
				min = Math.min(min, square(distance(i & 3, i >> 2) + (random - 512) * FIDDLE_SCALE));
			}

			minSquare[i] = min;
		}

		for (int position = 0; position < 64; position++) {
			int start = position * CORNERS;
			for (int corner = 0; corner < CORNERS; corner++) {
				// Added in the same order as the real distance. Rounding never turns a smaller sum into a larger one.
				double min = minSquare[position & 3 | (corner & 1) << 2]
					+ minSquare[position >> 2 & 3 | (corner >> 1 & 1) << 2]
					+ minSquare[position >> 4 | (corner >> 2) << 2];
				int index = start + corner;
				while (index > start && MIN_DISTANCE[index - 1] > min) {
					MIN_DISTANCE[index] = MIN_DISTANCE[index - 1];
					ORDER[index] = ORDER[index - 1];
					index--;
				}

				MIN_DISTANCE[index] = min;
				ORDER[index] = (byte)corner;
			}
		}
	}

	private FastBiomeZoom() {
	}

	/**
	 * The parent is the lower corner, the quarters (0 to 3) are the position between the corners.
	 * Bit 2 of the result is set for the upper corner in x, bit 1 in y, bit 0 in z.
	 */
	public static int closestCorner(
		final long seed, final int parentX, final int parentY, final int parentZ, final int quarterX, final int quarterY, final int quarterZ
	) {
		long mixedSeed = LinearCongruentialGenerator.next(seed, 0L);
		int start = (quarterX << 4 | quarterY << 2 | quarterZ) * CORNERS;
		int closest = 0;
		double minDistance = Double.POSITIVE_INFINITY;
		// With equal distances the corner with the lowest number wins, so a corner that can still be equal is tried too.
		for (int i = start; i < start + CORNERS && !(MIN_DISTANCE[i] > minDistance); i++) {
			int corner = ORDER[i];
			int upperX = corner >> 2;
			int upperY = corner >> 1 & 1;
			int upperZ = corner & 1;
			int x = parentX + upperX;
			int y = parentY + upperY;
			int z = parentZ + upperZ;
			long random = mixedSeed + x;
			random = LinearCongruentialGenerator.next(random, y);
			random = LinearCongruentialGenerator.next(random, z);
			random = LinearCongruentialGenerator.next(random, x);
			random = LinearCongruentialGenerator.next(random, y);
			random = LinearCongruentialGenerator.next(random, z);
			double fiddleX = fiddle(random);
			random = LinearCongruentialGenerator.next(random, seed);
			double fiddleY = fiddle(random);
			random = LinearCongruentialGenerator.next(random, seed);
			double fiddleZ = fiddle(random);
			double distance = square(distance(quarterZ, upperZ) + fiddleZ)
				+ square(distance(quarterY, upperY) + fiddleY)
				+ square(distance(quarterX, upperX) + fiddleX);
			if (distance < minDistance || distance == minDistance && corner < closest) {
				closest = corner;
				minDistance = distance;
			}
		}

		return closest;
	}

	private static double distance(final int quarter, final int upper) {
		return quarter / 4.0 - upper;
	}

	private static double fiddle(final long random) {
		return (((int)(random >> 24) & 1023) - 512) * FIDDLE_SCALE;
	}

	private static double square(final double value) {
		return value * value;
	}
}
