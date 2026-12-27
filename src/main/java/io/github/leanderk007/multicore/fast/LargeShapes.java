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

import java.util.function.Predicate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;

/**
 * Whether a chunk section may contain blocks that reach into their neighbours: fences, walls, moving pistons and so on.
 * Without them, only blocks that a box touches can collide with it, and not the blocks around those.
 */
public final class LargeShapes {
	private static final Predicate<BlockState> LARGE = state -> state.hasLargeCollisionShape() || state.is(Blocks.MOVING_PISTON);

	private LargeShapes() {
	}

	public static boolean mayBeIn(final LevelChunkSection section) {
		PalettedContainer.Data<BlockState> data = section.getStates().data;
		int size = data.palette().getSize();
		Holder holder = (Holder)section;
		Answer answer = holder.multicore$largeShapes();
		// A palette only grows, and gets replaced when it is full. So with the same palette of the same size there cannot be a new kind of block.
		if (answer == null || answer.data != data || answer.paletteSize != size) {
			answer = new Answer(data, size, data.palette().maybeHas(LARGE));
			holder.multicore$setLargeShapes(answer);
		}

		return answer.large;
	}

	public record Answer(Object data, int paletteSize, boolean large) {
	}

	/** Implemented by LevelChunkSection. */
	public interface Holder {
		Answer multicore$largeShapes();

		void multicore$setLargeShapes(Answer answer);
	}
}