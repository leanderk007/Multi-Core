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

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import io.github.leanderk007.multicore.client.fast.CubeMesh;
import io.github.leanderk007.multicore.client.fast.FastModels;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Several vertices can be added at once. */
@Mixin(BufferBuilder.class)
abstract class BufferBuilderMixin implements VertexConsumer, FastModels.Buffer {
	@Shadow
	@Final
	private ByteBufferBuilder buffer;
	@Shadow
	private long vertexPointer;
	@Shadow
	private int vertices;
	@Shadow
	@Final
	private PrimitiveTopology primitiveTopology;
	@Shadow
	@Final
	private boolean entityFormat;
	@Shadow
	@Final
	private int vertexSize;
	@Unique
	private CubeMesh.Scratch multicore$scratch;

	@Shadow
	private void ensureBuilding() {
	}

	@Shadow
	private void endLastVertex() {
	}

	@Override
	public boolean multicore$takesCubes() {
		return this.entityFormat && this.vertexSize == CubeMesh.VERTEX_SIZE && this.primitiveTopology != PrimitiveTopology.LINES;
	}

	@Override
	public long multicore$addVertices(final int count) {
		this.ensureBuilding();
		this.endLastVertex();
		if (this.vertices > 16777215 - count) {
			throw new IllegalStateException("Trying to write too many vertices (>16777215) into BufferBuilder");
		}

		this.vertices += count;
		long pointer = this.buffer.reserve(count * CubeMesh.VERTEX_SIZE);
		this.vertexPointer = pointer + (count - 1L) * CubeMesh.VERTEX_SIZE;
		return pointer;
	}

	@Override
	public CubeMesh.Scratch multicore$scratch() {
		CubeMesh.Scratch scratch = this.multicore$scratch;
		if (scratch == null) {
			scratch = new CubeMesh.Scratch();
			this.multicore$scratch = scratch;
		}

		return scratch;
	}

	/** Overrides the version of VertexConsumer, which adds one vertex after the other. */
	@Override
	public void putBakedQuad(final PoseStack.Pose pose, final BakedQuad quad, final QuadInstance instance) {
		if (FastModels.isEnabled() && this.multicore$takesCubes()) {
			CubeMesh.writeQuad(this.multicore$addVertices(4), pose, quad, instance, this.multicore$scratch());
		} else {
			VertexConsumer.super.putBakedQuad(pose, quad, instance);
		}
	}
}