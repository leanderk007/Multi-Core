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
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jspecify.annotations.Nullable;

/**
 * Also in singleplayer, a chunk is written into bytes and read again. The arrays of the server are remembered here until
 * the client has read the chunk. It only takes those that have exactly the content that it read.
 */
public final class ChunkHandover {
	private static final int LAYERS = LightLayer.values().length;
	private static final int LIMIT = 4096;
	private static final Map<Long, ChunkHandover> WAITING = new LinkedHashMap<>() {
		@Override
		protected boolean removeEldestEntry(final Map.Entry<Long, ChunkHandover> eldest) {
			return this.size() > LIMIT;
		}
	};
	private final long[][] arrays;
	private final byte[][] light;

	private ChunkHandover(final long[][] arrays, final byte[][] light) {
		this.arrays = arrays;
		this.light = light;
	}

	/** By the thread of the server, which is the only one that changes the blocks of its chunks. */
	public static void offer(final ServerLevel level, final LevelChunk chunk) {
		LevelChunkSection[] sections = chunk.getSections();
		long[][] arrays = new long[sections.length * 2][];
		for (int i = 0; i < sections.length; i++) {
			arrays[i * 2] = FastMemory.share(sections[i].getStates().data.storage());
			if (sections[i].getBiomes() instanceof PalettedContainer<Holder<Biome>> biomes) {
				arrays[i * 2 + 1] = FastMemory.share(biomes.data.storage());
			}
		}

		LevelLightEngine engine = level.getLightEngine();
		ChunkPos pos = chunk.getPos();
		byte[][] light = new byte[engine.getLightSectionCount() * LAYERS][];
		for (LightLayer layer : LightLayer.values()) {
			if (!(engine.getLayerListener(layer) instanceof FinishedLight finished)) {
				continue;
			}

			for (int i = 0; i < engine.getLightSectionCount(); i++) {
				DataLayer data = finished.multicore$finished(SectionPos.asLong(pos.x(), engine.getMinLightSection() + i, pos.z()));
				if (data != null) {
					light[i * LAYERS + layer.ordinal()] = ((FastMemory.SharedLight)data).multicore$share();
				}
			}
		}

		synchronized (WAITING) {
			WAITING.put(pos.pack(), new ChunkHandover(arrays, light));
		}
	}

	private static @Nullable ChunkHandover get(final int x, final int z) {
		synchronized (WAITING) {
			return WAITING.get(ChunkPos.pack(x, z));
		}
	}

	public static void adoptBlocks(final int x, final int z, final LevelChunk chunk) {
		ChunkHandover handover = get(x, z);
		LevelChunkSection[] sections = chunk.getSections();
		if (handover == null || handover.arrays.length != sections.length * 2) {
			return;
		}

		for (int i = 0; i < sections.length; i++) {
			adopt(sections[i].getStates(), handover.arrays[i * 2]);
			if (sections[i].getBiomes() instanceof PalettedContainer<Holder<Biome>> biomes) {
				adopt(biomes, handover.arrays[i * 2 + 1]);
			}
		}
	}

	private static void adopt(final PalettedContainer<?> container, final long @Nullable [] array) {
		if (array != null && container.data.storage() instanceof FastMemory.SharedLongs storage) {
			storage.multicore$adopt(array);
		}
	}

	/** The array of the server if it has the same content, otherwise the one that was read. */
	public static byte[] light(final int x, final int z, final LightLayer layer, final int section, final byte[] read) {
		byte[] filled = FastMemory.withoutDuplicate(read);
		if (filled != read) {
			return filled;
		}

		ChunkHandover handover = get(x, z);
		int index = section * LAYERS + layer.ordinal();
		byte[] offered = handover == null || index < 0 || index >= handover.light.length ? null : handover.light[index];
		return offered != null && Arrays.equals(offered, read) ? offered : read;
	}

	public static void done(final int x, final int z) {
		synchronized (WAITING) {
			WAITING.remove(ChunkPos.pack(x, z));
		}
	}

	public static void clear() {
		synchronized (WAITING) {
			WAITING.clear();
		}
	}
}