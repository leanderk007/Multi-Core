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
import net.minecraft.util.BitStorage;
import net.minecraft.util.ZeroBitStorage;
import org.jspecify.annotations.Nullable;

/**
 * Less memory for each chunk. In singleplayer the game has every chunk twice, for the server and for the client. Here both
 * use the same arrays for blocks, biomes and light, and whoever changes something first makes a copy for itself.
 */
public final class FastMemory {
	public static final int VANILLA_DISTANCE = 32;
	public static final int FAR_DISTANCE = 48;
	/** The levels of the queue for chunks have to be enough for {@link #FAR_DISTANCE}. */
	public static final int QUEUE_LEVELS = FAR_DISTANCE + 16;
	private static final long FAR_MEMORY = 3_500_000_000L;
	private static final int LIGHT_SIZE = 2048;
	private static final byte[][] FILLED = new byte[16][];
	private static final ZeroBitStorage BLOCKS = new ZeroBitStorage(4096);
	private static final ZeroBitStorage BIOMES = new ZeroBitStorage(64);
	private static volatile boolean enabled;
	private static volatile int maxDistance = VANILLA_DISTANCE;

	static {
		for (int value = 0; value < 16; value++) {
			FILLED[value] = new byte[LIGHT_SIZE];
			Arrays.fill(FILLED[value], (byte)(value | value << 4));
		}
	}

	/** An array that both sides may read. Before the owner writes, it has to replace it if it is shared. */
	public interface SharedLongs {
		/** Marks the array as shared. Only by the thread that also writes. */
		long[] multicore$share();

		/** Uses this array from now on if it has the same content. */
		void multicore$adopt(long[] other);

		/** An array that only the owner has. */
		long[] multicore$own();
	}

	public interface SharedLight {
		void multicore$markShared();

		/** An array that nobody changes any more. */
		byte[] multicore$share();
	}

	private FastMemory() {
	}

	public static void setEnabled(final boolean value) {
		enabled = value;
	}

	public static boolean isEnabled() {
		return enabled;
	}

	/** Used when the options and a world are opened. */
	public static void allowFar(final boolean allowed) {
		maxDistance = allowed && Runtime.getRuntime().maxMemory() >= FAR_MEMORY ? FAR_DISTANCE : VANILLA_DISTANCE;
	}

	public static int maxDistance() {
		return maxDistance;
	}

	/** It has no content, so one for each size is enough. */
	public static ZeroBitStorage zeros(final int size) {
		return size == 4096 ? BLOCKS : size == 64 ? BIOMES : new ZeroBitStorage(size);
	}

	public static byte[] filledLight(final int value) {
		return FILLED[value & 15];
	}

	/** Many sections have the same light everywhere, above all under the open sky. */
	public static byte[] withoutDuplicate(final byte[] light) {
		byte[] filled = FILLED[light[0] & 15];
		return light != filled && light.length == LIGHT_SIZE && Arrays.equals(light, filled) ? filled : light;
	}

	public static long @Nullable [] share(final BitStorage storage) {
		return storage instanceof SharedLongs shared ? shared.multicore$share() : null;
	}
}