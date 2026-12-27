/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.client.fast;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Which faces of a shape can hold something. While the blocks are created, Minecraft calculates this for each state of
 * each block, but most share their shapes. Only used by the thread that creates the blocks, and thrown away afterwards. FastStartup decides when, so that this class and those it needs are not initialized before the blocks.
 */
public final class SupportCache {
	private static final int TYPES = SupportType.values().length;
	private static @Nullable Map<VoxelShape, byte[]> known = new IdentityHashMap<>();

	private SupportCache() {
	}

	static void clear() {
		known = null;
	}

	public static boolean get(final VoxelShape shape, final SupportType type, final Direction direction, final BooleanSupplier original) {
		byte[] answers = known.computeIfAbsent(shape, _ -> new byte[Direction.values().length * TYPES]);
		int index = direction.ordinal() * TYPES + type.ordinal();
		if (answers[index] == 0) {
			answers[index] = (byte)(original.getAsBoolean() ? 1 : 2);
		}

		return answers[index] == 1;
	}
}