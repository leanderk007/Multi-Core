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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.ReportedException;
import net.minecraft.util.ThreadingDetector;

/**
 * Finds two threads that use a container at the same time, like Minecraft's ThreadingDetector: both get the same error.
 * It needs one number in the container instead of five objects.
 */
public final class ContainerLock {
	private static final int FREE = 0;
	private static final int USED = 1;
	private static final int CONFLICT = 2;
	private static final Map<Key, Conflict> CONFLICTS = new ConcurrentHashMap<>();

	public interface Holder {
		boolean multicore$changeLock(int from, int to);

		int multicore$lock();

		void multicore$setLock(int value);
	}

	private record Key(Holder holder) {
		@Override
		public boolean equals(final Object other) {
			return other instanceof Key key && key.holder == this.holder;
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(this.holder);
		}
	}

	private static final class Conflict {
		private volatile Thread thread;
		private volatile ReportedException error;
	}

	private ContainerLock() {
	}

	public static void acquire(final Holder holder) {
		if (holder.multicore$changeLock(FREE, USED)) {
			return;
		}

		Key key = new Key(holder);
		Conflict conflict = CONFLICTS.computeIfAbsent(key, _ -> new Conflict());
		conflict.thread = Thread.currentThread();
		while (!holder.multicore$changeLock(USED, CONFLICT) && holder.multicore$lock() != CONFLICT) {
			// Released in the meantime.
			if (holder.multicore$changeLock(FREE, USED)) {
				CONFLICTS.remove(key, conflict);
				return;
			}
		}

		while (conflict.error == null) {
			LockSupport.parkNanos(100_000);
		}

		throw conflict.error;
	}

	public static void release(final Holder holder) {
		if (holder.multicore$changeLock(USED, FREE)) {
			return;
		}

		Key key = new Key(holder);
		Conflict conflict = CONFLICTS.get(key);
		if (holder.multicore$lock() == CONFLICT && conflict != null) {
			ReportedException error = ThreadingDetector.makeThreadingException("PalettedContainer", conflict.thread);
			conflict.error = error;
			CONFLICTS.remove(key, conflict);
			holder.multicore$setLock(FREE);
			throw error;
		}
	}
}