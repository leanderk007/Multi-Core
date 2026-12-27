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
import io.github.leanderk007.multicore.fast.FastAquifer;
import io.github.leanderk007.multicore.fast.FastTerrain;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** For carvers and height lookups. Filling a chunk uses its own FastAquifer directly. */
@Mixin(Aquifer.NoiseBasedAquifer.class)
abstract class NoiseBasedAquiferMixin {
	@Unique
	private @Nullable FastAquifer multicore$fast;

	@WrapMethod(method = "computeSubstance")
	private @Nullable BlockState multicore$fastSubstance(
		final int blockX, final int blockY, final int blockZ, final double density, final Operation<BlockState> original
	) {
		if (density > 0.0 || !FastTerrain.isEnabled() || SharedConstants.DEBUG_DISABLE_FLUID_GENERATION) {
			return original.call(blockX, blockY, blockZ, density);
		}

		if (this.multicore$fast == null) {
			this.multicore$fast = new FastAquifer((Aquifer.NoiseBasedAquifer)(Object)this);
		}

		return this.multicore$fast.compute(blockX, blockY, blockZ, density);
	}
}