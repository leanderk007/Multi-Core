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
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Strongholds and Nether fortresses keep the state of the one that is being built in static fields. So only one
 * structure of each type is built at a time, except for jigsaw structures: those keep nothing, and take the longest.
 */
@Mixin(Structure.class)
abstract class StructureMixin {
	@Shadow
	public abstract StructureType<?> type();

	@WrapMethod(method = "generate")
	private @Nullable StructureStart multicore$oneOfEachType(
		final Holder<Structure> selected, final ResourceKey<Level> dimension, final HolderGetter.Provider registryAccess, final ChunkGenerator chunkGenerator,
		final BiomeSource biomeSource, final Climate.Sampler climateSampler, final RandomState randomState,
		final StructureTemplateManager structureTemplateManager, final long seed, final ChunkPos sourceChunkPos,
		final LevelHeightAccessor heightAccessor, final Predicate<Holder<Biome>> validBiome, final Operation<StructureStart> original
	) {
		StructureType<?> type = this.type();
		if (type == StructureType.JIGSAW) {
			return original.call(
				selected, dimension, registryAccess, chunkGenerator, biomeSource, climateSampler, randomState, structureTemplateManager, seed,
				sourceChunkPos, heightAccessor, validBiome
			);
		}

		synchronized (type) {
			return original.call(
				selected, dimension, registryAccess, chunkGenerator, biomeSource, climateSampler, randomState, structureTemplateManager, seed,
				sourceChunkPos, heightAccessor, validBiome
			);
		}
	}
}