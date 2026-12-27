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
import io.github.leanderk007.multicore.fast.FastTerrain;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** While it looks for a piece that fits, JigsawPlacement asks for the same turned jigsaw blocks again and again. */
@Mixin(StructureTemplate.class)
abstract class StructureTemplateMixin {
	@Shadow
	@Final
	private List<StructureTemplate.Palette> palettes;

	@Unique
	private final AtomicReferenceArray<Turned> multicore$turned = new AtomicReferenceArray<>(Rotation.values().length);

	@WrapMethod(method = "getJigsaws")
	private List<StructureTemplate.JigsawBlockInfo> multicore$cachedJigsaws(
		final BlockPos position, final Rotation rotation, final Operation<List<StructureTemplate.JigsawBlockInfo>> original
	) {
		if (!FastTerrain.isEnabled() || this.palettes.size() != 1 || !position.equals(BlockPos.ZERO)) {
			return original.call(position, rotation);
		}

		// A template that is loaded again gets a new palette.
		StructureTemplate.Palette palette = this.palettes.getFirst();
		Turned turned = this.multicore$turned.get(rotation.ordinal());
		if (turned == null || turned.palette != palette) {
			turned = new Turned(palette, List.copyOf(original.call(position, rotation)));
			this.multicore$turned.set(rotation.ordinal(), turned);
		}

		// The caller shuffles it.
		return new ArrayList<>(turned.jigsaws);
	}

	@Unique
	private record Turned(StructureTemplate.Palette palette, List<StructureTemplate.JigsawBlockInfo> jigsaws) {
	}
}