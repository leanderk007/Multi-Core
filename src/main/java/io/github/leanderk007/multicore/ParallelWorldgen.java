/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * Minecraft computes biomes and terrain on all worker threads, but places features (trees, ores, structures)
 * for one chunk at a time per dimension. Features of a chunk only touch the 3x3 chunks around it, so chunks
 * that are far enough apart can be decorated at the same time.
 */
public final class ParallelWorldgen {
	private static volatile boolean enabled;

	private ParallelWorldgen() {
	}

	public static boolean isEnabled() {
		return enabled;
	}

	/**
	 * For worlds that are opened from now on. An open world stays as it is: the two ways do not know of each other's
	 * running tasks, so changing it while chunks generate could damage them.
	 */
	public static void setEnabled(final boolean value) {
		enabled = value;
	}

	/** Whether this world was opened with parallel world generation. */
	public static boolean isUsedBy(final ServerLevel level) {
		return ((Holder)level).multicore$areaScheduler() != null;
	}

	public static <T> CompletableFuture<T> run(
		final ServerLevel level, final ChunkPos pos, final int radius, final Supplier<CompletableFuture<T>> work
	) {
		AreaScheduler scheduler = ((Holder)level).multicore$areaScheduler();
		return scheduler != null ? scheduler.submit(pos.x(), pos.z(), radius, work) : work.get();
	}

	/** Implemented by ProtoChunk: from now on its light follows every change of a block. */
	public interface LightStart {
		void multicore$startLight();
	}

	/** Implemented by ServerLevel: every dimension has its own scheduler. */
	public interface Holder {
		/** Null if the world was opened without parallel world generation. */
		@Nullable AreaScheduler multicore$areaScheduler();
	}
}
