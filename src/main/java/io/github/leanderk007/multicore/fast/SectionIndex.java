/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.fast;

import java.util.Arrays;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Finds the entities of a crowded section near a place without looking at all of them. Every entity is in the 1x1 block
 * column with the lowest corner of its bounding box. Positions outside of the section count for the nearest column.
 */
public final class SectionIndex {
	/** With fewer entities than this, looking at all of them is as fast. */
	public static final int MIN_ENTITIES = 16;
	private static final int COLUMNS = 256;
	/** Entities that are wider than {@link #MAX_WIDTH} are here, and every search looks at them. */
	private static final int WIDE = COLUMNS;
	private static final double MAX_WIDTH = 2.0;
	/** More than any rounding error of a coordinate inside of the world. */
	private static final double ROUNDING = 1.0E-4;
	private static final Comparator<Slot> BY_ORDER = Comparator.comparingLong(slot -> slot.order);
	private static final Slot[] NONE = new Slot[0];

	private final int originX;
	private final int originZ;
	private final Slot[][] columns = new Slot[COLUMNS + 1][];
	private final int[] counts = new int[COLUMNS + 1];
	/** The width of the widest entity in the 256 columns so far. */
	private double width;
	private long nextOrder;

	public SectionIndex(final BlockPos inside) {
		this.originX = inside.getX() & ~15;
		this.originZ = inside.getZ() & ~15;
		Arrays.fill(this.columns, NONE);
	}

	/** Has to be called in the order of the section. */
	public void add(final EntityAccess entity) {
		FastEntities.Indexed indexed = (FastEntities.Indexed)entity;
		Slot slot = new Slot(this, entity, this.nextOrder++);
		slot.box = entity.getBoundingBox();
		this.insert(slot, this.columnOf(slot.box));
		indexed.multicore$setSlot(slot);
	}

	public void remove(final EntityAccess entity) {
		FastEntities.Indexed indexed = (FastEntities.Indexed)entity;
		Slot slot = indexed.multicore$slot();
		if (slot != null && slot.index == this) {
			this.take(slot);
			indexed.multicore$setSlot(null);
		}
	}

	/** Afterwards this index must not be used any more. */
	public void clear() {
		for (int column = 0; column <= COLUMNS; column++) {
			for (int i = 0; i < this.counts[column]; i++) {
				((FastEntities.Indexed)this.columns[column][i].entity).multicore$setSlot(null);
			}
		}
	}

	private void move(final Slot slot, final AABB box) {
		slot.box = box;
		int column = this.columnOf(box);
		if (column != slot.column) {
			this.take(slot);
			this.insert(slot, column);
		}
	}

	private int columnOf(final AABB box) {
		double boxWidth = Math.max(box.maxX - box.minX, box.maxZ - box.minZ);
		// Also true for NaN.
		if (!(boxWidth <= MAX_WIDTH)) {
			return WIDE;
		}

		if (boxWidth > this.width) {
			this.width = boxWidth;
		}

		return column(box.minX, this.originX) << 4 | column(box.minZ, this.originZ);
	}

	private static int column(final double position, final int origin) {
		// As long: the difference of two far apart positions does not fit into an int.
		return (int)Math.clamp((long)Mth.floor(position) - origin, 0L, 15L);
	}

	private void insert(final Slot slot, final int column) {
		int count = this.counts[column];
		Slot[] slots = this.columns[column];
		if (count == slots.length) {
			slots = this.columns[column] = Arrays.copyOf(slots, Math.max(4, count * 2));
		}

		slots[count] = slot;
		this.counts[column] = count + 1;
		slot.column = column;
		slot.position = count;
	}

	private void take(final Slot slot) {
		Slot[] slots = this.columns[slot.column];
		int last = --this.counts[slot.column];
		Slot moved = slots[last];
		slots[slot.position] = moved;
		moved.position = slot.position;
		slots[last] = null;
	}

	/**
	 * @return the entities whose bounding boxes intersect this one, in the order of the section and with null after the
	 *         last one if the array is longer, or null if the area is so large that looking at all entities is better
	 */
	public Slot @Nullable [] find(final AABB box) {
		double reach = this.width + ROUNDING;
		int minX = column(box.minX - reach, this.originX);
		int minZ = column(box.minZ - reach, this.originZ);
		int maxX = column(box.maxX + ROUNDING, this.originX);
		int maxZ = column(box.maxZ + ROUNDING, this.originZ);
		if ((maxX - minX + 1) * (maxZ - minZ + 1) > COLUMNS / 2) {
			return null;
		}

		Found found = new Found();
		this.find(WIDE, box, found);
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				this.find(x << 4 | z, box, found);
			}
		}

		if (found.count > 1) {
			Arrays.sort(found.slots, 0, found.count, BY_ORDER);
		}

		return found.slots;
	}

	private void find(final int column, final AABB box, final Found found) {
		int count = this.counts[column];
		Slot[] slots = this.columns[column];
		for (int i = 0; i < count; i++) {
			Slot slot = slots[i];
			if (slot.box.intersects(box)) {
				found.add(slot);
			}
		}
	}

	private static final class Found {
		private Slot[] slots = NONE;
		private int count;

		private void add(final Slot slot) {
			if (this.count == this.slots.length) {
				this.slots = Arrays.copyOf(this.slots, Math.max(8, this.count * 2));
			}

			this.slots[this.count++] = slot;
		}
	}

	/** The place of one entity in the index. */
	public static final class Slot {
		private final SectionIndex index;
		private final EntityAccess entity;
		private final long order;
		private AABB box;
		private int column;
		private int position;

		private Slot(final SectionIndex index, final EntityAccess entity, final long order) {
			this.index = index;
			this.entity = entity;
			this.order = order;
		}

		public EntityAccess entity() {
			return this.entity;
		}

		/** To be called whenever the bounding box of the entity changes. */
		public void move(final AABB newBox) {
			this.index.move(this, newBox);
		}
	}
}