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

import io.github.leanderk007.multicore.fast.FastEntities;
import io.github.leanderk007.multicore.fast.SectionIndex;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.util.Continuation;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntitySection.class)
abstract class EntitySectionMixin<T extends EntityAccess> implements FastEntities.Section<T> {
	@Shadow
	@Final
	private ClassInstanceMultiMap<T> storage;
	/** Only while the section is crowded. */
	@Unique
	private @Nullable SectionIndex multicore$index;
	@Unique
	private @Nullable List<T> multicore$solids;
	@Unique
	private FastEntities.@Nullable SolidCount multicore$solidCount;

	@Override
	public @Nullable List<T> multicore$solids() {
		return this.multicore$solids;
	}

	@Override
	public void multicore$countSolidsIn(final FastEntities.SolidCount count) {
		this.multicore$solidCount = count;
	}

	@Inject(method = "add", at = @At("TAIL"))
	private void multicore$add(final T entity, final CallbackInfo callback) {
		if (this.multicore$index != null) {
			this.multicore$index.add(entity);
		}

		if (FastEntities.canBeSolid(entity)) {
			if (this.multicore$solids == null) {
				this.multicore$solids = new ArrayList<>();
			}

			this.multicore$solids.add(entity);
			if (this.multicore$solidCount != null) {
				this.multicore$solidCount.value++;
			}
		}
	}

	@Inject(method = "remove", at = @At("RETURN"))
	private void multicore$remove(final T entity, final CallbackInfoReturnable<Boolean> callback) {
		if (this.multicore$index != null) {
			this.multicore$index.remove(entity);
			if (this.storage.size() < SectionIndex.MIN_ENTITIES / 2) {
				this.multicore$index.clear();
				this.multicore$index = null;
			}
		}

		if (this.multicore$solids != null && this.multicore$solids.remove(entity)) {
			if (this.multicore$solids.isEmpty()) {
				this.multicore$solids = null;
			}

			if (this.multicore$solidCount != null) {
				this.multicore$solidCount.value--;
			}
		}
	}

	@Inject(
		method = "getEntities(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;",
		at = @At("HEAD"), cancellable = true
	)
	private void multicore$find(final AABB bb, final AbortableIterationConsumer<T> entities, final CallbackInfoReturnable<Continuation> callback) {
		SectionIndex.Slot[] found = this.multicore$search(this.storage.size(), bb);
		if (found == null) {
			return;
		}

		for (SectionIndex.Slot slot : found) {
			if (slot == null) {
				break;
			}

			@SuppressWarnings("unchecked")
			T entity = (T)slot.entity();
			if (entities.accept(entity).shouldAbort()) {
				callback.setReturnValue(Continuation.ABORT);
				return;
			}
		}

		callback.setReturnValue(Continuation.CONTINUE);
	}

	@Inject(
		method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;",
		at = @At("HEAD"), cancellable = true
	)
	private <U extends T> void multicore$findType(
		final EntityTypeTest<T, U> type, final AABB bb, final AbortableIterationConsumer<? super U> consumer, final CallbackInfoReturnable<Continuation> callback
	) {
		if (this.storage.size() < SectionIndex.MIN_ENTITIES) {
			return;
		}

		// Minecraft keeps a list for every type. If it is short, looking at all of it is faster.
		Class<? extends EntityAccess> baseClass = type.getBaseClass();
		SectionIndex.Slot[] found = this.multicore$search(this.storage.find(baseClass).size(), bb);
		if (found == null) {
			return;
		}

		for (SectionIndex.Slot slot : found) {
			if (slot == null) {
				break;
			}

			if (baseClass.isInstance(slot.entity())) {
				@SuppressWarnings("unchecked")
				U entity = type.tryCast((T)slot.entity());
				if (entity != null && consumer.accept(entity).shouldAbort()) {
					callback.setReturnValue(Continuation.ABORT);
					return;
				}
			}
		}

		callback.setReturnValue(Continuation.CONTINUE);
	}

	/**
	 * @param candidates how many entities Minecraft would look at
	 * @return null if Minecraft's own way is better
	 */
	@Unique
	private SectionIndex.Slot @Nullable [] multicore$search(final int candidates, final AABB bb) {
		if (candidates < SectionIndex.MIN_ENTITIES || !FastEntities.isEnabled()) {
			return null;
		}

		if (this.multicore$index == null) {
			SectionIndex index = null;
			for (T entity : this.storage) {
				if (index == null) {
					index = new SectionIndex(entity.blockPosition());
				}

				index.add(entity);
			}

			this.multicore$index = index;
		}

		return this.multicore$index.find(bb);
	}
}