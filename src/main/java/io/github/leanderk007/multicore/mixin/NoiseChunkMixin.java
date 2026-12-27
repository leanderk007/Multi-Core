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
import io.github.leanderk007.multicore.fast.FastTerrain;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft reuses the large arrays for densities, except the ones that hold cached densities: it never gives
 * those back, so every chunk allocates megabytes of new ones.
 */
@Mixin(NoiseChunk.class)
abstract class NoiseChunkMixin {
	@Unique
	private @Nullable SamplerContext multicore$samplerContext;

	@ModifyExpressionValue(
		method = "<init>",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/levelgen/densityfunction/SamplerContext$Builder;build()Lnet/minecraft/world/level/levelgen/densityfunction/SamplerContext;"
		)
	)
	private SamplerContext multicore$rememberContext(final SamplerContext context) {
		this.multicore$samplerContext = context;
		return context;
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void multicore$giveBackCachedDensities(final CallbackInfo ci) {
		SamplerContext context = this.multicore$samplerContext;
		if (context != null && context.cacheCells != null && FastTerrain.isEnabled()) {
			this.multicore$samplerContext = null;
			for (SamplerContext.CacheCell cell : context.cacheCells) {
				if (cell.buffer != null) {
					cell.buffer.close();
					cell.buffer = null;
				}
			}
		}
	}
}