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

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.leanderk007.multicore.ParallelWorldgen;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Minecraft notes where the sky light of a chunk starts, but only follows later changes once the chunk has the next
 * status. Trees that a neighbour places in between are missed. That is rare in vanilla, but would happen more often
 * when many chunks are decorated at the same time.
 */
@Mixin(ProtoChunk.class)
abstract class ProtoChunkMixin implements ParallelWorldgen.LightStart {
	@Unique
	private volatile boolean multicore$lightStarted;

	@Override
	public void multicore$startLight() {
		this.multicore$lightStarted = true;
	}

	@ModifyExpressionValue(
		method = "setBlockState",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/status/ChunkStatus;isOrAfter(Lnet/minecraft/world/level/chunk/status/ChunkStatus;)Z")
	)
	private boolean multicore$followChanges(final boolean hasStatus) {
		return hasStatus || this.multicore$lightStarted;
	}
}