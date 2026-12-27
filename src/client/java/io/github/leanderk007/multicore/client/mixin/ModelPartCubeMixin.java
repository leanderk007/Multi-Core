/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.leanderk007.multicore.client.fast.CubeMesh;
import io.github.leanderk007.multicore.client.fast.FastModels;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Writes a cube at once instead of vertex by vertex. */
@Mixin(ModelPart.Cube.class)
abstract class ModelPartCubeMixin {
	@Shadow
	@Final
	public ModelPart.Polygon[] polygons;
	@Unique
	private CubeMesh multicore$mesh;
	@Unique
	private boolean multicore$unusual;

	@WrapMethod(method = "compile")
	private void multicore$writeAtOnce(
		final PoseStack.Pose pose, final VertexConsumer builder, final int lightCoords, final int overlayCoords, final int color, final Operation<Void> original
	) {
		if (FastModels.isEnabled() && !this.multicore$unusual && builder instanceof FastModels.Buffer buffer && buffer.multicore$takesCubes()) {
			CubeMesh mesh = this.multicore$mesh;
			if (mesh == null) {
				mesh = CubeMesh.of(this.polygons);
				this.multicore$mesh = mesh;
				this.multicore$unusual = mesh == null;
			}

			if (mesh != null) {
				FastModels.write(buffer, mesh, pose, lightCoords, overlayCoords, color);
				return;
			}
		}

		original.call(pose, builder, lightCoords, overlayCoords, color);
	}
}
