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
import io.github.leanderk007.multicore.fast.FastOre;
import io.github.leanderk007.multicore.fast.FastTerrain;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(OreFeature.class)
abstract class OreFeatureMixin {
	@Unique
	private volatile @Nullable FastOre multicore$fastOre;

	@WrapMethod(method = "doPlace")
	private boolean multicore$fastPlace(
		final WorldGenLevel level, final RandomSource random, final double x0, final double x1, final double z0, final double z1, final double y0,
		final double y1, final int xStart, final int yStart, final int zStart, final int sizeXZ, final int sizeY, final Operation<Boolean> original
	) {
		// Subclasses from other mods can have their own canPlaceOre.
		if (FastTerrain.isEnabled() && ((Object)this).getClass() == OreFeature.class) {
			FastOre ore = this.multicore$fastOre;
			if (ore == null) {
				ore = new FastOre((OreFeature)(Object)this);
				this.multicore$fastOre = ore;
			}

			if (ore.supports(level)) {
				return ore.place(level, random, x0, x1, z0, z1, y0, y1, xStart, yStart, zStart, sizeXZ, sizeY);
			}
		}

		return original.call(level, random, x0, x1, z0, z1, y0, y1, xStart, yStart, zStart, sizeXZ, sizeY);
	}
}
