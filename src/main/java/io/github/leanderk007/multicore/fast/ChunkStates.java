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
import java.util.List;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.Configuration;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/**
 * All blocks of one chunk as small numbers, column by column. Much faster than chunk sections, whose blocks are
 * spread over memory. Reused by the thread for its next chunk.
 */
final class ChunkStates {
	static final char AIR = 0;
	static final byte KIND_AIR = 0;
	static final byte KIND_FLUID = 1;
	static final byte KIND_STONE = 2;
	private static final ThreadLocal<ChunkStates> CURRENT = ThreadLocal.withInitial(ChunkStates::new);
	private static final int BLOCKS = 4096;
	private static final int BITS = 4;
	private static final int MAX_STATES = 1 << BITS;

	/** The number of each block: its index in {@link #states} and {@link #kinds}. */
	char[] ids = new char[0];
	BlockState[] states = new BlockState[32];
	/** What the surface rules make of a state: air, fluid, or stone for everything else. */
	byte[] kinds = new byte[32];
	int height;
	private int stateCount;
	private @Nullable BlockState lastState;
	private char lastId;
	private @Nullable ChunkAccess chunk;
	/** Sections with changes that the chunk does not have yet. */
	private boolean[] changed = new boolean[0];
	// For the section that is being written.
	private byte[] localIds = new byte[32];
	private final char[] palette = new char[MAX_STATES];
	private final int[] counts = new int[MAX_STATES];

	static ChunkStates current() {
		return CURRENT.get();
	}

	/** Starts a chunk that has no blocks yet. */
	void startEmpty(final ChunkAccess chunk) {
		this.start(chunk);
		Arrays.fill(this.ids, 0, this.height * 256, AIR);
	}

	/** The blocks of this chunk: still here if this thread has just filled it, otherwise read from the chunk. */
	void load(final ChunkAccess chunk) {
		if (this.chunk != chunk) {
			this.start(chunk);
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					this.loadColumn(chunk, x, z);
				}
			}
		}
	}

	/** Reads one column from the chunk, which must have all changes of this column. */
	void loadColumn(final ChunkAccess chunk, final int x, final int z) {
		int index = this.column(x, z);
		for (int sectionIndex = 0; sectionIndex < chunk.getSectionsCount(); sectionIndex++) {
			LevelChunkSection section = chunk.getSection(sectionIndex);
			boolean empty = section.hasOnlyAir();
			for (int y = 0; y < 16; y++) {
				this.ids[index++] = empty ? AIR : this.id(section.getBlockState(x, y, z));
			}
		}
	}

	/** The array holds this chunk's blocks until {@link #forget}. */
	void remember(final ChunkAccess chunk) {
		this.chunk = chunk;
	}

	void forget() {
		this.chunk = null;
	}

	int column(final int x, final int z) {
		return (z * 16 + x) * this.height;
	}

	char id(final BlockState state) {
		return state == this.lastState ? this.lastId : this.findId(state);
	}

	private char findId(final BlockState state) {
		int id = 0;
		while (id < this.stateCount && this.states[id] != state) {
			id++;
		}

		if (id == this.stateCount) {
			this.add(state);
		}

		this.lastState = state;
		this.lastId = (char)id;
		return (char)id;
	}

	private void add(final BlockState state) {
		if (this.stateCount == this.states.length) {
			this.states = Arrays.copyOf(this.states, this.stateCount * 2);
			this.kinds = Arrays.copyOf(this.kinds, this.stateCount * 2);
			this.localIds = Arrays.copyOf(this.localIds, this.stateCount * 2);
		}

		this.states[this.stateCount] = state;
		this.kinds[this.stateCount++] = state.isAir() ? KIND_AIR : state.getFluidState().isEmpty() ? KIND_STONE : KIND_FLUID;
	}

	private void start(final ChunkAccess chunk) {
		this.chunk = null;
		this.height = chunk.getSectionsCount() * 16;
		if (this.ids.length < this.height * 256) {
			this.ids = new char[this.height * 256];
		}

		if (this.changed.length < chunk.getSectionsCount()) {
			this.changed = new boolean[chunk.getSectionsCount()];
		}

		Arrays.fill(this.changed, false);
		this.stateCount = 0;
		this.lastState = null;
		this.add(Blocks.AIR.defaultBlockState());
	}

	void markChanged(final int sectionIndex) {
		this.changed[sectionIndex] = true;
	}

	/** Writes one column to the chunk now. */
	void writeColumn(final ChunkAccess chunk, final int x, final int z) {
		int index = this.column(x, z);
		for (int sectionIndex = 0; sectionIndex < chunk.getSectionsCount(); sectionIndex++, index += 16) {
			if (this.changed[sectionIndex]) {
				LevelChunkSection section = chunk.getSection(sectionIndex);
				for (int y = 0; y < 16; y++) {
					this.writeBlock(section, x, y, z, this.ids[index + y]);
				}
			}
		}
	}

	private void writeBlock(final LevelChunkSection section, final int x, final int y, final int z, final char id) {
		BlockState state = this.states[id];
		if (section.getBlockState(x, y, z) != state) {
			section.setBlockState(x, y, z, state, false);
		}
	}

	/** Writes all blocks to the chunk, whose sections must all be empty. */
	void writeAll(final ChunkAccess chunk) {
		for (int sectionIndex = 0; sectionIndex < chunk.getSectionsCount(); sectionIndex++) {
			this.writeSection(chunk.getSection(sectionIndex), sectionIndex * 16);
		}
	}

	void writeChanged(final ChunkAccess chunk) {
		for (int sectionIndex = 0; sectionIndex < chunk.getSectionsCount(); sectionIndex++) {
			if (this.changed[sectionIndex]) {
				this.changed[sectionIndex] = false;
				this.writeSection(chunk.getSection(sectionIndex), sectionIndex * 16);
			}
		}
	}

	private void writeSection(final LevelChunkSection section, final int minY) {
		long[] data = null;
		char[] ids = this.ids;
		Arrays.fill(this.localIds, 0, this.stateCount, (byte)-1);
		Arrays.fill(this.counts, 0);
		this.palette[0] = AIR;
		this.localIds[AIR] = 0;
		int size = 1;
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				int start = this.column(x, z) + minY;
				int y = 0;
				while (y < 16) {
					char id = ids[start + y];
					int runStart = y;
					do {
						y++;
					} while (y < 16 && ids[start + y] == id);

					int localId = this.localIds[id];
					if (localId < 0) {
						if (size == MAX_STATES) {
							this.writeSlowly(section, minY);
							return;
						}

						localId = size++;
						this.palette[localId] = id;
						this.localIds[id] = (byte)localId;
					}

					this.counts[localId] += y - runStart;
					if (localId != 0) {
						if (data == null) {
							data = new long[BLOCKS / 16];
						}

						// 16 blocks of 4 bits per long: one long is one row along x.
						long bits = (long)localId << x * BITS;
						for (int rowY = runStart; rowY < y; rowY++) {
							data[rowY << 4 | z] |= bits;
						}
					}
				}
			}
		}

		if (size == 1) {
			if (!section.hasOnlyAir()) {
				this.writeSlowly(section, minY);
			}

			return;
		}

		BlockState[] sectionStates = new BlockState[size];
		int blocks = 0;
		int tickingBlocks = 0;
		int fluids = 0;
		int tickingFluids = 0;
		for (int id = 0; id < size; id++) {
			BlockState state = this.states[this.palette[id]];
			sectionStates[id] = state;
			int count = this.counts[id];
			if (!state.isAir()) {
				blocks += count;
				if (state.isRandomlyTicking()) {
					tickingBlocks += count;
				}

				FluidState fluid = state.getFluidState();
				if (!fluid.isEmpty()) {
					fluids += count;
					if (fluid.isRandomlyTicking()) {
						tickingFluids += count;
					}
				}
			}
		}

		PalettedContainer<BlockState> container = section.getStates();
		Strategy<BlockState> strategy = container.strategy;
		if (size == 2 && this.counts[0] == 0) {
			Configuration configuration = strategy.getConfigurationForBitCount(0);
			container.data = new PalettedContainer.Data<>(
				configuration, new ZeroBitStorage(BLOCKS), configuration.createPalette(strategy, List.of(sectionStates[1]))
			);
		} else {
			Configuration configuration = strategy.getConfigurationForBitCount(BITS);
			container.data = new PalettedContainer.Data<>(
				configuration, new SimpleBitStorage(BITS, BLOCKS, data), configuration.createPalette(strategy, Arrays.asList(sectionStates))
			);
		}

		section.nonEmptyBlockCount = (short)blocks;
		section.tickingBlockCount = (short)tickingBlocks;
		section.fluidCount = (short)fluids;
		section.tickingFluidCount = (short)tickingFluids;
	}

	private void writeSlowly(final LevelChunkSection section, final int minY) {
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				int start = this.column(x, z) + minY;
				for (int y = 0; y < 16; y++) {
					this.writeBlock(section, x, y, z, this.ids[start + y]);
				}
			}
		}
	}
}