/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.leanderk007.multicore.ParallelWorldgen;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Features write to the 3x3 chunks around their own. The other steps here run on the same single thread in
 * vanilla and read blocks of chunks that a neighbour may still be decorating, so they take part in the claims.
 */
@Mixin(ChunkStatusTasks.class)
abstract class ChunkStatusTasksMixin {
	@WrapMethod(method = "generateFeatures")
	private static CompletableFuture<ChunkAccess> multicore$features(
		final WorldGenContext context, final ChunkStep step, final StaticCache2D<GenerationChunkHolder> chunks, final ChunkAccess chunk,
		final Operation<CompletableFuture<ChunkAccess>> original
	) {
		return ParallelWorldgen.run(context.level(), chunk.getPos(), 1, () -> original.call(context, step, chunks, chunk));
	}

	@WrapMethod(method = "initializeLight")
	private static CompletableFuture<ChunkAccess> multicore$initializeLight(
		final WorldGenContext context, final ChunkStep step, final StaticCache2D<GenerationChunkHolder> chunks, final ChunkAccess chunk,
		final Operation<CompletableFuture<ChunkAccess>> original
	) {
		return ParallelWorldgen.run(context.level(), chunk.getPos(), 0, () -> {
			CompletableFuture<ChunkAccess> result = original.call(context, step, chunks, chunk);
			if (ParallelWorldgen.isUsedBy(context.level())) {
				((ParallelWorldgen.LightStart)chunk).multicore$startLight();
			}

			return result;
		});
	}

	@WrapMethod(method = "generateSpawn")
	private static CompletableFuture<ChunkAccess> multicore$spawn(
		final WorldGenContext context, final ChunkStep step, final StaticCache2D<GenerationChunkHolder> chunks, final ChunkAccess chunk,
		final Operation<CompletableFuture<ChunkAccess>> original
	) {
		return ParallelWorldgen.run(context.level(), chunk.getPos(), 1, () -> original.call(context, step, chunks, chunk));
	}
}
