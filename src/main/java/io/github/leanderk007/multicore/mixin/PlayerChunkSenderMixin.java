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

import io.github.leanderk007.multicore.fast.ChunkHandover;
import io.github.leanderk007.multicore.fast.FastMemory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerChunkSender.class)
abstract class PlayerChunkSenderMixin {
	/** Only for the player in the same process, not for guests in the network. */
	@Inject(method = "sendChunk", at = @At("HEAD"))
	private static void multicore$offer(final ServerGamePacketListenerImpl connection, final ServerLevel level, final LevelChunk chunk, final CallbackInfo info) {
		if (FastMemory.isEnabled() && connection.connection.isMemoryConnection() && level.getServer().isSameThread()) {
			ChunkHandover.offer(level, chunk);
		}
	}
}