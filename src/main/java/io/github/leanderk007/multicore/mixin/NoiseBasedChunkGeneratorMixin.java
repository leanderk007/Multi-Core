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
import io.github.leanderk007.multicore.fast.FastFill;
import io.github.leanderk007.multicore.fast.FastSurface;
import io.github.leanderk007.multicore.fast.FastTerrain;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(NoiseBasedChunkGenerator.class)
abstract class NoiseBasedChunkGeneratorMixin {
	@Shadow
	@Final
	private Holder<NoiseGeneratorSettings> settings;

	@WrapMethod(method = "doFill")
	private void multicore$fastFill(final NoiseChunk noiseChunk, final ChunkAccess chunk, final Operation<Void> original) {
		if (!FastTerrain.isEnabled() || !FastFill.fill(this.settings.value(), noiseChunk, chunk)) {
			original.call(noiseChunk, chunk);
		}
	}

	@WrapMethod(method = "buildSurface")
	private void multicore$forgetChunk(
		final ChunkAccess protoChunk, final NoiseChunk noiseChunk, final RandomState randomState, final BiomeManager biomeManager,
		final Set<Holder<Biome>> possibleBiomes, final MaterialRule materialRule, final Operation<Void> original
	) {
		try {
			original.call(protoChunk, noiseChunk, randomState, biomeManager, possibleBiomes, materialRule);
		} finally {
			FastSurface.forgetChunk();
		}
	}
}