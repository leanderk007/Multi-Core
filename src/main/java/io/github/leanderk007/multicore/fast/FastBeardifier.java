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

import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

/**
 * Beardifier.sampleVolume: raises or lowers the terrain around structures. A piece only matters within 12 blocks,
 * so for each column only the pieces close to it are looked at. The others would add exactly 0.
 */
public final class FastBeardifier {
	private static final int RADIUS = 12;

	private FastBeardifier() {
	}

	public static void sampleVolume(
		final List<Beardifier.Rigid> pieces, final List<JigsawJunction> junctions, final BoundingBox affectedBox, final DensityBuffer output, final DensityVolume volume
	) {
		output.fill(0.0F);
		if (!volume.intersects(affectedBox)) {
			return;
		}

		int minX = Math.floorDiv(Math.max(0, affectedBox.minX() - volume.minBlockX()), volume.stepBlockX());
		int minY = Math.floorDiv(Math.max(0, affectedBox.minY() - volume.minBlockY()), volume.stepBlockY());
		int minZ = Math.floorDiv(Math.max(0, affectedBox.minZ() - volume.minBlockZ()), volume.stepBlockZ());
		int maxX = Math.min(volume.sizeX() - 1, Math.floorDiv(affectedBox.maxX() - volume.minBlockX(), volume.stepBlockX()));
		int maxY = Math.min(volume.sizeY() - 1, Math.floorDiv(affectedBox.maxY() - volume.minBlockY(), volume.stepBlockY()));
		int maxZ = Math.min(volume.sizeZ() - 1, Math.floorDiv(affectedBox.maxZ() - volume.minBlockZ(), volume.stepBlockZ()));
		Beardifier.Rigid[] allPieces = pieces.toArray(Beardifier.Rigid[]::new);
		JigsawJunction[] allJunctions = junctions.toArray(JigsawJunction[]::new);
		Beardifier.Rigid[] nearPieces = new Beardifier.Rigid[allPieces.length];
		int[] pieceDx = new int[allPieces.length];
		int[] pieceDz = new int[allPieces.length];
		JigsawJunction[] nearJunctions = new JigsawJunction[allJunctions.length];

		for (int z = minZ; z <= maxZ; z++) {
			int blockZ = volume.blockZ(z);
			for (int x = minX; x <= maxX; x++) {
				int blockX = volume.blockX(x);
				int pieceCount = 0;
				// In their original order: the order in which floats are added changes the result.
				for (Beardifier.Rigid piece : allPieces) {
					BoundingBox box = piece.box();
					int dx = Math.max(0, Math.max(box.minX() - blockX, blockX - box.maxX()));
					int dz = Math.max(0, Math.max(box.minZ() - blockZ, blockZ - box.maxZ()));
					if (dx < RADIUS && dz < RADIUS && piece.terrainAdjustment() != TerrainAdjustment.NONE) {
						nearPieces[pieceCount] = piece;
						pieceDx[pieceCount] = dx;
						pieceDz[pieceCount++] = dz;
					}
				}

				int junctionCount = 0;
				for (JigsawJunction junction : allJunctions) {
					if (Math.abs(blockX - junction.getSourceX()) <= RADIUS && Math.abs(blockZ - junction.getSourceZ()) <= RADIUS) {
						nearJunctions[junctionCount++] = junction;
					}
				}

				if (pieceCount == 0 && junctionCount == 0) {
					continue;
				}

				int column = volume.indexUnchecked(x, 0, z);
				for (int y = minY; y <= maxY; y++) {
					int blockY = volume.blockY(y);
					float value = 0.0F;
					for (int i = 0; i < pieceCount; i++) {
						value += contribution(nearPieces[i], pieceDx[i], pieceDz[i], blockY);
					}

					for (int i = 0; i < junctionCount; i++) {
						JigsawJunction junction = nearJunctions[i];
						int dy = blockY - junction.getSourceGroundY();
						value += Beardifier.getBeardContribution(blockX - junction.getSourceX(), dy, blockZ - junction.getSourceZ(), dy) * 0.4F;
					}

					output.values[column + y] = value;
				}
			}
		}
	}

	private static float contribution(final Beardifier.Rigid piece, final int dx, final int dz, final int blockY) {
		BoundingBox box = piece.box();
		int groundY = box.minY() + piece.groundLevelDelta();
		int dyToGround = blockY - groundY;
		return switch (piece.terrainAdjustment()) {
			case NONE -> 0.0F;
			case BURY -> Beardifier.getBuryContribution(dx, dyToGround / 2.0F, dz);
			case BEARD_THIN -> Beardifier.getBeardContribution(dx, dyToGround, dz, dyToGround) * 0.8F;
			case BEARD_BOX -> Beardifier.getBeardContribution(dx, Math.max(0, Math.max(groundY - blockY, blockY - box.maxY())), dz, dyToGround) * 0.8F;
			case ENCAPSULATE -> Beardifier.getBuryContribution(
				dx / 2.0F, Math.max(0, Math.max(box.minY() - blockY, blockY - box.maxY())) / 2.0F, dz / 2.0F
			) * 0.8F;
		};
	}
}