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

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.leanderk007.multicore.fast.ContainerLock;
import io.github.leanderk007.multicore.fast.FastMemory;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import net.minecraft.util.BitStorage;
import net.minecraft.util.ThreadingDetector;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Each container has two locks that only find mistakes in the code, together larger than most of the containers. */
@Mixin(PalettedContainer.class)
abstract class PalettedContainerMixin implements ContainerLock.Holder {
	@Shadow
	@Final
	private ThreadingDetector threadingDetector;
	@Unique
	private static final AtomicIntegerFieldUpdater<PalettedContainer> MULTICORE$LOCK = AtomicIntegerFieldUpdater.newUpdater(PalettedContainer.class, "multicore$lock");
	@Unique
	private volatile int multicore$lock;

	@WrapOperation(method = "<init>*", at = @At(value = "NEW", target = "(Ljava/lang/String;)Lnet/minecraft/util/ThreadingDetector;"))
	private ThreadingDetector multicore$noLocks(final String name, final Operation<ThreadingDetector> original) {
		return FastMemory.isEnabled() ? null : original.call(name);
	}

	@WrapMethod(method = "acquire")
	private void multicore$acquire(final Operation<Void> original) {
		if (this.threadingDetector == null) {
			ContainerLock.acquire(this);
		} else {
			original.call();
		}
	}

	@WrapMethod(method = "release")
	private void multicore$release(final Operation<Void> original) {
		if (this.threadingDetector == null) {
			ContainerLock.release(this);
		} else {
			original.call();
		}
	}

	@Override
	public boolean multicore$changeLock(final int from, final int to) {
		return MULTICORE$LOCK.compareAndSet((PalettedContainer)(Object)this, from, to);
	}

	@Override
	public int multicore$lock() {
		return this.multicore$lock;
	}

	@Override
	public void multicore$setLock(final int value) {
		this.multicore$lock = value;
	}

	/** Content from the server can be written into the array that was there before. */
	@WrapOperation(method = "read", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/BitStorage;getRaw()[J"))
	private long[] multicore$ownBeforeReading(final BitStorage storage, final Operation<long[]> original) {
		return storage instanceof FastMemory.SharedLongs shared ? shared.multicore$own() : original.call(storage);
	}

	@WrapOperation(method = {"createOrReuseData", "unpack"}, at = @At(value = "NEW", target = "(I)Lnet/minecraft/util/ZeroBitStorage;"))
	private static ZeroBitStorage multicore$oneIsEnough(final int size, final Operation<ZeroBitStorage> original) {
		return FastMemory.isEnabled() ? FastMemory.zeros(size) : original.call(size);
	}
}