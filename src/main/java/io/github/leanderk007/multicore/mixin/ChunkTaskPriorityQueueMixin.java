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
import io.github.leanderk007.multicore.fast.FastMemory;
import net.minecraft.server.level.ChunkTaskPriorityQueue;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkTaskPriorityQueue.class)
abstract class ChunkTaskPriorityQueueMixin {
	@ModifyExpressionValue(
		method = "<clinit>",
		at = @At(value = "FIELD", target = "Lnet/minecraft/server/level/ChunkLevel;MAX_LEVEL:I", opcode = Opcodes.GETSTATIC)
	)
	private static int multicore$enoughLevels(final int original) {
		return Math.max(original, FastMemory.QUEUE_LEVELS);
	}
}