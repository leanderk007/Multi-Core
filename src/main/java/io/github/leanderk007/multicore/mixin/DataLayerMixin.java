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

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.leanderk007.multicore.fast.FastMemory;
import java.lang.invoke.VarHandle;
import net.minecraft.world.level.chunk.DataLayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DataLayer.class)
abstract class DataLayerMixin implements FastMemory.SharedLight {
	@Shadow
	protected byte @Nullable [] data;
	@Shadow
	private int defaultValue;
	@Unique
	private volatile boolean multicore$shared;

	@Override
	public void multicore$markShared() {
		this.multicore$shared = true;
	}

	@Override
	public byte[] multicore$share() {
		byte[] light = this.data;
		if (light == null) {
			return FastMemory.filledLight(this.defaultValue);
		}

		this.multicore$shared = true;
		byte[] filled = FastMemory.withoutDuplicate(light);
		if (filled != light) {
			this.data = filled;
		}

		return filled;
	}

	@ModifyExpressionValue(
		method = "set(II)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/DataLayer;getData()[B")
	)
	private byte[] multicore$ownBeforeWriting(final byte[] original) {
		if (!this.multicore$shared) {
			return original;
		}

		byte[] copy = original.clone();
		VarHandle.storeStoreFence();
		this.data = copy;
		this.multicore$shared = false;
		return copy;
	}
}