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
import com.llamalad7.mixinextras.sugar.Local;
import io.github.leanderk007.multicore.fast.FastMemory;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import java.util.function.LongPredicate;
import net.minecraft.world.ticks.LevelTicks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelTicks.class)
abstract class LevelTicksMixin {
	@Shadow
	@Final
	private LongPredicate tickCheck;

	/**
	 * Chunks that are only visible wait with their updates, often thousands of them. Minecraft looks up the next update of
	 * each and then finds out that the chunk does not tick. Asked first, the rest is not needed.
	 */
	@ModifyExpressionValue(
		method = "sortContainersToTick",
		at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2LongMap$Entry;getLongValue()J")
	)
	private long multicore$skipWaiting(final long nextTick, @Local(argsOnly = true) final long currentTick, @Local final Long2LongMap.Entry entry) {
		return nextTick <= currentTick && FastMemory.isEnabled() && !this.tickCheck.test(entry.getLongKey()) ? Long.MAX_VALUE : nextTick;
	}
}