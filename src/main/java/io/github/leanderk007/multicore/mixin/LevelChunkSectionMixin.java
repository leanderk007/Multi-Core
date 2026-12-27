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

import io.github.leanderk007.multicore.fast.LargeShapes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunkSection.class)
abstract class LevelChunkSectionMixin implements LargeShapes.Holder {
	@Unique
	private LargeShapes.Answer multicore$largeShapes;

	@Override
	public LargeShapes.Answer multicore$largeShapes() {
		return this.multicore$largeShapes;
	}

	@Override
	public void multicore$setLargeShapes(final LargeShapes.Answer answer) {
		this.multicore$largeShapes = answer;
	}

	/** A chunk from the server can replace the content of a palette. */
	@Inject(method = "read", at = @At("RETURN"))
	private void multicore$forget(final FriendlyByteBuf buffer, final CallbackInfo callback) {
		this.multicore$largeShapes = null;
	}
}