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

import com.llamalad7.mixinextras.sugar.Local;
import io.github.leanderk007.multicore.client.CpuCoresScreen;
import java.util.function.Supplier;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In the main options and not in the video settings, because Sodium replaces that screen. */
@Mixin(OptionsScreen.class)
abstract class OptionsScreenMixin {
	@Shadow
	@Final
	private Options options;

	@Shadow
	private Button openScreenButton(final Component message, final Supplier<Screen> screenToScreen) {
		throw new AssertionError();
	}

	@Inject(
		method = "init",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/layouts/HeaderAndFooterLayout;addToContents(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;"
		)
	)
	private void multicore$addButton(final CallbackInfo ci, @Local final GridLayout.RowHelper helper) {
		Screen self = (Screen)(Object)this;
		helper.addChild(
			this.openScreenButton(Component.translatable("multi-core.options.button"), () -> new CpuCoresScreen(self, this.options)), 2
		);
	}
}
