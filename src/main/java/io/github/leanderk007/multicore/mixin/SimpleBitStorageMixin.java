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
import java.util.Arrays;
import net.minecraft.util.SimpleBitStorage;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SimpleBitStorage.class)
abstract class SimpleBitStorageMixin implements FastMemory.SharedLongs {
	@Shadow
	@Final
	@Mutable
	private long[] data;
	@Unique
	private boolean multicore$shared;

	@Override
	public long[] multicore$share() {
		this.multicore$shared = true;
		return this.data;
	}

	@Override
	public void multicore$adopt(final long[] other) {
		if (this.data != other && Arrays.equals(this.data, other)) {
			this.multicore$shared = true;
			this.data = other;
		}
	}

	@Override
	public long[] multicore$own() {
		if (this.multicore$shared) {
			long[] copy = this.data.clone();
			// Other threads may be reading: they must not see the new array before its content.
			VarHandle.storeStoreFence();
			this.data = copy;
			this.multicore$shared = false;
		}

		return this.data;
	}

	/** The first access in each method that writes. The next one reads the field again. */
	@ModifyExpressionValue(
		method = {"set", "getAndSet", "fill"},
		at = @At(value = "FIELD", target = "Lnet/minecraft/util/SimpleBitStorage;data:[J", opcode = Opcodes.GETFIELD, ordinal = 0)
	)
	private long[] multicore$ownBeforeWriting(final long[] original) {
		return this.multicore$shared ? this.multicore$own() : original;
	}
}