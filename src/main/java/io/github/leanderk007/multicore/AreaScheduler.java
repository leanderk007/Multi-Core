/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Runs tasks that each need a square of chunks for themselves. Tasks whose squares do not overlap run at
 * the same time; the others wait. No thread ever blocks: a waiting task is started by the one it waited for.
 *
 * <p>A waiting task can be overtaken by later ones. That cannot go on for ever here, because world
 * generation runs each step only once per chunk, so only a few tasks can ever overlap a given one.
 */
public final class AreaScheduler {
	private final Executor executor;
	private final Set<Long> claimed = new HashSet<>();
	private final Set<Task<?>> waiting = new LinkedHashSet<>();

	public AreaScheduler(final Executor executor) {
		this.executor = executor;
	}

	/**
	 * @param radius how many chunks around the centre the task touches, 0 for the centre only
	 * @param work   its synchronous part runs with the square claimed; the future that it returns may finish later
	 */
	public <T> CompletableFuture<T> submit(final int x, final int z, final int radius, final Supplier<CompletableFuture<T>> work) {
		Task<T> task = new Task<>(cells(x, z, radius), work, new CompletableFuture<>());
		synchronized (this) {
			if (!this.tryClaim(task)) {
				this.waiting.add(task);
				return task.result;
			}
		}

		this.start(task);
		return task.result;
	}

	private boolean tryClaim(final Task<?> task) {
		for (long cell : task.cells) {
			if (this.claimed.contains(cell)) {
				return false;
			}
		}

		for (long cell : task.cells) {
			this.claimed.add(cell);
		}

		return true;
	}

	private void start(final Task<?> task) {
		try {
			this.executor.execute(() -> this.run(task));
		} catch (Throwable t) {
			// The pool is shutting down.
			this.release(task);
			task.result.completeExceptionally(t);
		}
	}

	private <T> void run(final Task<T> task) {
		CompletableFuture<T> inner;
		try {
			inner = task.work.get();
		} catch (Throwable t) {
			inner = CompletableFuture.failedFuture(t);
		} finally {
			this.release(task);
		}

		inner.whenComplete((value, error) -> {
			if (error != null) {
				task.result.completeExceptionally(error);
			} else {
				task.result.complete(value);
			}
		});
	}

	private void release(final Task<?> task) {
		List<Task<?>> ready = new ArrayList<>();
		synchronized (this) {
			for (long cell : task.cells) {
				this.claimed.remove(cell);
			}

			for (Iterator<Task<?>> it = this.waiting.iterator(); it.hasNext();) {
				Task<?> next = it.next();
				if (this.tryClaim(next)) {
					it.remove();
					ready.add(next);
				}
			}
		}

		ready.forEach(this::start);
	}

	private static long[] cells(final int x, final int z, final int radius) {
		int size = radius * 2 + 1;
		long[] cells = new long[size * size];
		int i = 0;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				cells[i++] = (long)(x + dx) << 32 | (z + dz) & 0xFFFFFFFFL;
			}
		}

		return cells;
	}

	/** A class and not a record: tasks are compared by identity. */
	private static final class Task<T> {
		private final long[] cells;
		private final Supplier<CompletableFuture<T>> work;
		private final CompletableFuture<T> result;

		private Task(final long[] cells, final Supplier<CompletableFuture<T>> work, final CompletableFuture<T> result) {
			this.cells = cells;
			this.work = work;
			this.result = result;
		}
	}
}
