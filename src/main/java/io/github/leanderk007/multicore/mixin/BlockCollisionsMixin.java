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

import com.google.common.collect.AbstractIterator;
import io.github.leanderk007.multicore.fast.FastEntities;
import io.github.leanderk007.multicore.fast.LargeShapes;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Leaves out the blocks around the box where no block can reach into it. The others come in the same order. */
@Mixin(BlockCollisions.class)
abstract class BlockCollisionsMixin<T> extends AbstractIterator<T> {
	@Unique
	private static final int multicore$NEW = 0;
	@Unique
	private static final int multicore$ONLY_INSIDE = 1;
	@Unique
	private static final int multicore$AS_MINECRAFT = 2;
	@Shadow
	@Final
	private AABB box;
	@Shadow
	@Final
	private CollisionContext context;
	@Shadow
	@Final
	private BlockPos.MutableBlockPos pos;
	@Shadow
	@Final
	private VoxelShape entityShape;
	@Shadow
	@Final
	private CollisionGetter collisionGetter;
	@Shadow
	@Final
	private boolean onlySuffocatingBlocks;
	@Shadow
	@Final
	private BiFunction<BlockPos.MutableBlockPos, VoxelShape, T> resultProvider;
	@Unique
	private int multicore$way;
	@Unique
	private int multicore$minX;
	@Unique
	private int multicore$minY;
	@Unique
	private int multicore$maxX;
	@Unique
	private int multicore$maxY;
	@Unique
	private int multicore$maxZ;
	@Unique
	private int multicore$x;
	@Unique
	private int multicore$y;
	@Unique
	private int multicore$z;

	@Shadow
	private @Nullable BlockGetter getChunk(final int x, final int z) {
		throw new AssertionError();
	}

	@Inject(method = "computeNext", at = @At("HEAD"), cancellable = true)
	private void multicore$onlyInside(final CallbackInfoReturnable<T> callback) {
		if (this.multicore$way == multicore$NEW) {
			this.multicore$way = FastEntities.isEnabled() && this.multicore$start() ? multicore$ONLY_INSIDE : multicore$AS_MINECRAFT;
		}

		if (this.multicore$way == multicore$ONLY_INSIDE) {
			callback.setReturnValue(this.multicore$next());
		}
	}

	/** @return whether no block around the box can reach into it */
	@Unique
	private boolean multicore$start() {
		AABB box = this.box;
		int minX = Mth.floor(box.minX - 1.0E-7);
		int minY = Mth.floor(box.minY - 1.0E-7);
		int minZ = Mth.floor(box.minZ - 1.0E-7);
		int maxX = Mth.floor(box.maxX + 1.0E-7);
		int maxY = Mth.floor(box.maxY + 1.0E-7);
		int maxZ = Mth.floor(box.maxZ + 1.0E-7);
		// Broken boxes and those at the limits of int: as Minecraft.
		if (maxX < minX || maxY < minY || maxZ < minZ || (long)maxX - minX > 64 || (long)maxY - minY > 512 || (long)maxZ - minZ > 64) {
			return false;
		}

		for (int chunkZ = SectionPos.blockToSectionCoord(minZ - 1); chunkZ <= SectionPos.blockToSectionCoord(maxZ + 1); chunkZ++) {
			for (int chunkX = SectionPos.blockToSectionCoord(minX - 1); chunkX <= SectionPos.blockToSectionCoord(maxX + 1); chunkX++) {
				BlockGetter getter = this.getChunk(SectionPos.sectionToBlockCoord(chunkX), SectionPos.sectionToBlockCoord(chunkZ));
				if (getter == null) {
					continue;
				}

				if (!(getter instanceof LevelChunk chunk)) {
					return false;
				}

				LevelChunkSection[] sections = chunk.getSections();
				int from = Math.max(0, chunk.getSectionIndex(minY - 1));
				int to = Math.min(sections.length - 1, chunk.getSectionIndex(maxY + 1));
				for (int i = from; i <= to; i++) {
					if (!sections[i].hasOnlyAir() && LargeShapes.mayBeIn(sections[i])) {
						return false;
					}
				}
			}
		}

		this.multicore$minX = this.multicore$x = minX;
		this.multicore$minY = this.multicore$y = minY;
		this.multicore$z = minZ;
		this.multicore$maxX = maxX;
		this.multicore$maxY = maxY;
		this.multicore$maxZ = maxZ;
		return true;
	}

	@Unique
	private T multicore$next() {
		while (this.multicore$z <= this.multicore$maxZ) {
			int x = this.multicore$x;
			int y = this.multicore$y;
			int z = this.multicore$z;
			if (x < this.multicore$maxX) {
				this.multicore$x = x + 1;
			} else {
				this.multicore$x = this.multicore$minX;
				if (y < this.multicore$maxY) {
					this.multicore$y = y + 1;
				} else {
					this.multicore$y = this.multicore$minY;
					this.multicore$z = z + 1;
				}
			}

			BlockGetter chunk = this.getChunk(x, z);
			if (chunk == null) {
				continue;
			}

			this.pos.set(x, y, z);
			BlockState state = chunk.getBlockState(this.pos);
			if (state.getBlock() == Blocks.AIR || this.onlySuffocatingBlocks && !state.isSuffocating(chunk, this.pos)) {
				continue;
			}

			VoxelShape blockShape = this.context.getCollisionShape(state, this.collisionGetter, this.pos);
			if (blockShape == Shapes.block()) {
				if (this.box.intersects(x, y, z, x + 1.0, y + 1.0, z + 1.0)) {
					return this.resultProvider.apply(this.pos, blockShape.move(this.pos));
				}
			} else if (!blockShape.isEmpty()) {
				VoxelShape shape = blockShape.move(this.pos);
				if (Shapes.joinIsNotEmpty(shape, this.entityShape, BooleanOp.AND)) {
					return this.resultProvider.apply(this.pos, shape);
				}
			}
		}

		return this.endOfData();
	}
}