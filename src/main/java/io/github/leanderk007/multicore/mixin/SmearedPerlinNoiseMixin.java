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
import io.github.leanderk007.multicore.fast.FastNoise;
import io.github.leanderk007.multicore.fast.FastTerrain;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@SuppressWarnings("deprecation")
@Mixin(SmearedPerlinNoise.class)
abstract class SmearedPerlinNoiseMixin extends PerlinNoise {
	protected SmearedPerlinNoiseMixin(final RandomSource random) {
		super(random);
	}

	@Shadow
	private double computeFudgeY(final double originalY, final double relativeY) {
		throw new AssertionError();
	}

	@WrapMethod(method = "addToVolume")
	private void multicore$fastNoise(
		final DensityBuffer buffer, final DensityVolume volume, final double xzScale, final double yScale, final float amplitude, final Operation<Void> original
	) {
		if (FastTerrain.isEnabled()) {
			FastNoise.addToVolume(this.perms, this.offsetX, this.offsetY, this.offsetZ, this::computeFudgeY, buffer, volume, xzScale, yScale, amplitude);
		} else {
			original.call(buffer, volume, xzScale, yScale, amplitude);
		}
	}
}