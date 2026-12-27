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

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.leanderk007.multicore.client.fast.FastStartup;
import net.minecraft.client.main.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Main.class)
abstract class MainMixin {
	@Inject(method = "main", at = @At("HEAD"))
	private static void multicore$begin(final String[] args, final CallbackInfo info) {
		FastStartup.begin();
	}

	@Inject(method = "main", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/Bootstrap;validate()V"))
	private static void multicore$blocksDone(final String[] args, final CallbackInfo info) {
		FastStartup.blocksDone();
	}

	/** Writes a crash report that nobody reads, so that everything for a real one is loaded. Asking Windows about the hardware takes long. */
	@WrapOperation(method = "main", at = @At(value = "INVOKE", target = "Lnet/minecraft/CrashReport;preload()V"))
	private static void multicore$preloadInBackground(final Operation<Void> original) {
		if (FastStartup.isEnabled()) {
			FastStartup.inBackground("crash report", original::call);
		} else {
			original.call();
		}
	}
}