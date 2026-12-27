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
import io.github.leanderk007.multicore.fast.FastLoading;
import net.minecraft.server.level.ThrottlingChunkTaskDispatcher;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Minecraft waits for four chunks to be completely ready before it starts with others, no matter how many cores there are. */
@Mixin(ThrottlingChunkTaskDispatcher.class)
abstract class ThrottlingChunkTaskDispatcherMixin {
	@ModifyExpressionValue(
		method = "popTasks",
		at = @At(value = "FIELD", target = "Lnet/minecraft/server/level/ThrottlingChunkTaskDispatcher;maxChunksInExecution:I", opcode = Opcodes.GETFIELD)
	)
	private int multicore$moreAtOnce(final int original) {
		return FastLoading.limit(original);
	}
}