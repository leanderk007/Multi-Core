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
import io.github.leanderk007.multicore.fast.FastBiomeZoom;
import io.github.leanderk007.multicore.fast.FastTerrain;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BiomeManager.class)
abstract class BiomeManagerMixin {
	@Shadow
	@Final
	private NoiseBiomeResolver noiseBiomeSource;
	@Shadow
	@Final
	private long biomeZoomSeed;

	@WrapMethod(method = "getBiome(III)Lnet/minecraft/core/Holder;")
	private Holder<Biome> multicore$fastBiome(final int x, final int y, final int z, final Operation<Holder<Biome>> original) {
		if (!FastTerrain.isEnabled()) {
			return original.call(x, y, z);
		}

		int parentX = x - 2 >> 2;
		int parentY = y - 2 >> 2;
		int parentZ = z - 2 >> 2;
		int corner = FastBiomeZoom.closestCorner(this.biomeZoomSeed, parentX, parentY, parentZ, x - 2 & 3, y - 2 & 3, z - 2 & 3);
		return this.noiseBiomeSource.getNoiseBiome(parentX + (corner >> 2), parentY + (corner >> 1 & 1), parentZ + (corner & 1));
	}
}
