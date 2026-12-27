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

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.leanderk007.multicore.fast.FastTerrain;
import io.github.leanderk007.multicore.fast.FreeSpace;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** All chunks around a village or trial chamber wait until its layout is known. */
@Mixin(targets = "net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer")
abstract class JigsawPlacerMixin {
	@WrapOperation(
		method = "tryPlacingChildren",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/phys/shapes/Shapes;joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z"
		)
	)
	private boolean multicore$isBlocked(final VoxelShape free, final VoxelShape box, final BooleanOp op, final Operation<Boolean> original) {
		return free instanceof FreeSpace space ? space.isBlocked(box) : original.call(free, box, op);
	}

	@WrapOperation(
		method = "tryPlacingChildren",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/phys/shapes/Shapes;joinUnoptimized(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Lnet/minecraft/world/phys/shapes/VoxelShape;"
		)
	)
	private VoxelShape multicore$takeSpace(final VoxelShape free, final VoxelShape box, final BooleanOp op, final Operation<VoxelShape> original) {
		return free instanceof FreeSpace || FastTerrain.isEnabled() ? FreeSpace.without(free, box) : original.call(free, box, op);
	}
}