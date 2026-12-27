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

import it.unimi.dsi.fastutil.doubles.DoubleList;
import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The space that is left for more pieces of a village, trial chamber and so on. Minecraft cuts every piece out of one
 * shape, which becomes more complex, and slower, with each of them. This keeps the space from before the first piece
 * and a list of the pieces. Only for JigsawPlacement: to anything else it looks like the space before the first piece.
 */
public final class FreeSpace extends VoxelShape {
	private static final int SIZE = 6;
	private final VoxelShape start;
	/** Minimum x, y, z and maximum x, y, z of each piece. */
	private double[] taken = new double[16 * SIZE];
	private int length;

	private FreeSpace(final VoxelShape start) {
		super(start.shape);
		this.start = start;
	}

	/** The space without this box. Reuses the given space, as its old state is not needed any more. */
	public static FreeSpace without(final VoxelShape space, final VoxelShape box) {
		FreeSpace result = space instanceof FreeSpace free ? free : new FreeSpace(space);
		if (result.length == result.taken.length) {
			result.taken = Arrays.copyOf(result.taken, result.length * 2);
		}

		for (Direction.Axis axis : Direction.Axis.VALUES) {
			result.taken[result.length + axis.ordinal()] = box.min(axis);
			result.taken[result.length + 3 + axis.ordinal()] = box.max(axis);
		}

		result.length += SIZE;
		return result;
	}

	/** Whether some part of the box is not free. */
	public boolean isBlocked(final VoxelShape box) {
		double minX = box.min(Direction.Axis.X);
		double minY = box.min(Direction.Axis.Y);
		double minZ = box.min(Direction.Axis.Z);
		double maxX = box.max(Direction.Axis.X);
		double maxY = box.max(Direction.Axis.Y);
		double maxZ = box.max(Direction.Axis.Z);
		double[] taken = this.taken;
		for (int i = 0; i < this.length; i += SIZE) {
			if (minX < taken[i + 3] && maxX > taken[i]
				&& minY < taken[i + 4] && maxY > taken[i + 1]
				&& minZ < taken[i + 5] && maxZ > taken[i + 2]) {
				return true;
			}
		}

		return Shapes.joinIsNotEmpty(this.start, box, BooleanOp.ONLY_SECOND);
	}

	@Override
	public DoubleList getCoords(final Direction.Axis axis) {
		return this.start.getCoords(axis);
	}
}