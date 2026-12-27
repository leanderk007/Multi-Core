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
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.leanderk007.multicore.client.fast.FastItems;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.List;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Puts items with the same state into the same draw call. See FastItems. */
@Mixin(targets = "net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group")
abstract class RenderTypeGroupMixin {
	@Shadow
	@Final
	private boolean canReorder;
	@Shadow
	@Final
	private List<StagedVertexBuffer.Draw> draws;
	@Shadow
	private RenderType lastRenderType;
	@Shadow
	private StagedVertexBuffer.Draw lastDraw;
	/** The latest draw call of each render type that more items can be added to. */
	@Unique
	private Reference2IntOpenHashMap<RenderType> multicore$open;
	@Unique
	private int multicore$unit;
	/** The last draw call the current item is in. Its next parts must not be drawn before it. */
	@Unique
	private int multicore$lastIndex;

	@WrapMethod(method = "getVertexBuilder")
	private VertexConsumer multicore$startItem(final RenderType renderType, final Operation<VertexConsumer> original) {
		int unit = FastItems.unit();
		if (unit != 0 && unit != this.multicore$unit) {
			this.multicore$unit = unit;
			this.multicore$lastIndex = -1;
			if (this.lastRenderType != null && FastItems.canMerge(this.lastRenderType)) {
				this.lastDraw = null;
			}
		}

		return original.call(renderType);
	}

	@WrapMethod(method = "getOrAddDraw")
	private StagedVertexBuffer.Draw multicore$merge(final RenderType renderType, final Operation<StagedVertexBuffer.Draw> original) {
		if (FastItems.unit() == 0 || !this.canReorder) {
			return original.call(renderType);
		}

		Reference2IntOpenHashMap<RenderType> open = this.multicore$open;
		if (open == null) {
			open = new Reference2IntOpenHashMap<>();
			open.defaultReturnValue(-1);
			this.multicore$open = open;
		}

		if (!FastItems.canMerge(renderType)) {
			// Here the order matters: nothing that comes later may move before it.
			open.clear();
			return original.call(renderType);
		}

		int index = open.getInt(renderType);
		if (index < 0 || index < this.multicore$lastIndex) {
			original.call(renderType);
			index = this.draws.size() - 1;
			open.put(renderType, index);
		}

		this.multicore$lastIndex = index;
		return this.draws.get(index);
	}

	@WrapOperation(method = "getOrAddDraw", at = @At(value = "INVOKE", target = "Ljava/util/List;indexOf(Ljava/lang/Object;)I"))
	private int multicore$skipSearch(final List<?> list, final Object value, final Operation<Integer> original) {
		return FastItems.isSearchUseless() ? -1 : original.call(list, value);
	}
}