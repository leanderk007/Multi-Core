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
import io.github.leanderk007.multicore.fast.FastSurface;
import io.github.leanderk007.multicore.fast.FastTerrain;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.material.MaterialSystem;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(MaterialSystem.class)
abstract class MaterialSystemMixin {
	@WrapMethod(method = "buildSurface")
	private void multicore$fastSurface(
		final RandomState randomState, final BiomeManager biomeManager, final WorldGenerationContext generationContext, final ChunkAccess protoChunk,
		final NoiseChunk noiseChunk, final MaterialRule ruleSource, final @Nullable Set<Holder<Biome>> possibleBiomes, final Operation<Void> original
	) {
		if (!FastTerrain.isEnabled()
			|| !FastSurface.build((MaterialSystem)(Object)this, randomState, biomeManager, generationContext, protoChunk, noiseChunk, ruleSource, possibleBiomes)) {
			original.call(randomState, biomeManager, generationContext, protoChunk, noiseChunk, ruleSource, possibleBiomes);
		}
	}
}