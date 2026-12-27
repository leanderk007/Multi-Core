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

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.leanderk007.multicore.fast.FastMemory;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(Options.class)
abstract class OptionsMixin {
	/** Only the limit of the render distance: keys and the simulation distance use the same number. */
	@ModifyExpressionValue(
		method = "<init>",
		at = @At(value = "CONSTANT", args = "intValue=32", ordinal = 0),
		slice = @Slice(
			from = @At(value = "CONSTANT", args = "stringValue=options.renderDistance"),
			to = @At(value = "CONSTANT", args = "stringValue=options.simulationDistance")
		)
	)
	private int multicore$farther(final int original) {
		return Math.max(original, FastMemory.maxDistance());
	}
}