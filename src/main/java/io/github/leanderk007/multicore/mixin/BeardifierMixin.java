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
import io.github.leanderk007.multicore.fast.FastBeardifier;
import io.github.leanderk007.multicore.fast.FastTerrain;
import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Beardifier.class)
abstract class BeardifierMixin {
	@Shadow
	@Final
	private List<Beardifier.Rigid> pieces;
	@Shadow
	@Final
	private List<JigsawJunction> junctions;
	@Shadow
	@Final
	private @Nullable BoundingBox affectedBox;

	@WrapMethod(method = "sampleVolume")
	private void multicore$onlyNearPieces(
		final SamplerContext context, final DensityBuffer outputBuffer, final DensityVolume volume, final Operation<Void> original
	) {
		if (FastTerrain.isEnabled() && this.affectedBox != null) {
			FastBeardifier.sampleVolume(this.pieces, this.junctions, this.affectedBox, outputBuffer, volume);
		} else {
			original.call(context, outputBuffer, volume);
		}
	}
}