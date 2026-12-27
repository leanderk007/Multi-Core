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
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import io.github.leanderk007.multicore.fast.ChunkHandover;
import io.github.leanderk007.multicore.fast.FastMemory;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	@WrapOperation(method = "readSectionList", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/SectionPos;of(III)Lnet/minecraft/core/SectionPos;"))
	private SectionPos multicore$remember(final int x, final int y, final int z, final Operation<SectionPos> original, @Share("y") final LocalIntRef section) {
		section.set(y);
		return original.call(x, y, z);
	}

	/** The light engine copies a shared array before it changes something. */
	@WrapOperation(method = "readSectionList", at = @At(value = "NEW", target = "([B)Lnet/minecraft/world/level/chunk/DataLayer;"))
	private DataLayer multicore$share(
		final byte[] read,
		final Operation<DataLayer> original,
		@Local(argsOnly = true, ordinal = 0) final int x,
		@Local(argsOnly = true, ordinal = 1) final int z,
		@Local(argsOnly = true) final LevelLightEngine engine,
		@Local(argsOnly = true) final LightLayer layer,
		@Share("y") final LocalIntRef section
	) {
		if (!FastMemory.isEnabled()) {
			return original.call((Object)read);
		}

		byte[] light = ChunkHandover.light(x, z, layer, section.get() - engine.getMinLightSection(), read);
		DataLayer data = original.call((Object)light);
		if (light != read) {
			((FastMemory.SharedLight)data).multicore$markShared();
		}

		return data;
	}

	@Inject(method = "applyLightData", at = @At("RETURN"))
	private void multicore$done(final int x, final int z, final ClientboundLightUpdatePacketData light, final boolean update, final CallbackInfo info) {
		if (!update) {
			ChunkHandover.done(x, z);
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void multicore$forget(final CallbackInfo info) {
		ChunkHandover.clear();
	}
}