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
import io.github.leanderk007.multicore.client.fast.FastStartup;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Everything is loaded when the logo starts to fade out, which takes two seconds. Only with the setting skipFade. */
@Mixin(LoadingOverlay.class)
abstract class LoadingOverlayMixin {
	@Shadow
	@Final
	private boolean fadeIn;

	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;getMillis()J"))
	private long multicore$skipFade(final long original) {
		return FastStartup.skipsFade() && !this.fadeIn ? Math.max(0, original - 2000) : original;
	}
}