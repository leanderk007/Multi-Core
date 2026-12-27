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
import io.github.leanderk007.multicore.client.fast.FastItems;
import io.github.leanderk007.multicore.client.fast.FastModels;
import java.util.List;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells FastItems where each item starts. */
@Mixin(ItemFeatureRenderer.class)
abstract class ItemFeatureRendererMixin {
	@WrapMethod(method = "buildGroup(Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Ljava/util/List;)V")
	private void multicore$mergeItems(final FeatureFrameContext context, final List<ItemFeatureRenderer.Submit> submits, final Operation<Void> original) {
		if (!FastModels.isEnabled()) {
			original.call(context, submits);
			return;
		}

		FastItems.begin();
		try {
			original.call(context, submits);
		} finally {
			FastItems.end();
		}
	}

	@Inject(method = "prepareSubmit", at = @At("HEAD"))
	private void multicore$nextItem(final ItemFeatureRenderer.Submit submit, final CallbackInfo callback) {
		FastItems.nextItem(submit.pose().pose());
	}
}