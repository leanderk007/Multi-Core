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

import net.minecraft.world.level.biome.Climate;
import org.jspecify.annotations.Nullable;

/** Climate.RTree.search with all parameters in flat arrays: finds the biome whose climate is closest. */
public final class FastBiomeSearch<T> {
	private static final int DIMENSIONS = 7;
	private final Node<T> root;
	private final ThreadLocal<Search<T>> searches = ThreadLocal.withInitial(Search::new);

	public FastBiomeSearch(final Climate.RTree<T> tree) {
		this.root = new Node<>(tree.root);
	}

	public T find(final Climate.TargetPoint target) {
		Search<T> search = this.searches.get();
		search.temperature = target.temperature();
		search.humidity = target.humidity();
		search.continentalness = target.continentalness();
		search.erosion = target.erosion();
		search.depth = target.depth();
		search.weirdness = target.weirdness();
		// Like the original, starts with the last result of this thread: most neighbours have the same biome.
		if (this.root.children == null) {
			search.closest = this.root;
		} else {
			search.minDistance = search.closest == null ? Long.MAX_VALUE : search.distance(search.closest.bounds, 0, Long.MAX_VALUE);
			search.visit(this.root);
		}

		return search.closest.value;
	}

	private static final class Node<T> {
		/** The first and the last value inside of each dimension. */
		private final long[] bounds = new long[DIMENSIONS * 2];
		private final @Nullable T value;
		private final Node<T> @Nullable [] children;
		/** The bounds of all children in one array. */
		private final long @Nullable [] childBounds;

		@SuppressWarnings("unchecked")
		private Node(final Climate.RTree.Node<T> original) {
			for (int i = 0; i < DIMENSIONS; i++) {
				this.bounds[i * 2] = original.parameterSpace[i].min();
				this.bounds[i * 2 + 1] = original.parameterSpace[i].max() - 1L;
			}

			if (original instanceof Climate.RTree.SubTree<T> tree) {
				this.value = null;
				this.children = new Node[tree.children.length];
				this.childBounds = new long[tree.children.length * DIMENSIONS * 2];
				for (int i = 0; i < this.children.length; i++) {
					this.children[i] = new Node<>(tree.children[i]);
					System.arraycopy(this.children[i].bounds, 0, this.childBounds, i * DIMENSIONS * 2, DIMENSIONS * 2);
				}
			} else {
				this.value = ((Climate.RTree.Leaf<T>)original).value;
				this.children = null;
				this.childBounds = null;
			}
		}
	}

	private static final class Search<T> {
		private long temperature;
		private long humidity;
		private long continentalness;
		private long erosion;
		private long depth;
		private long weirdness;
		private long minDistance;
		private @Nullable Node<T> closest;

		private void visit(final Node<T> tree) {
			Node<T>[] children = tree.children;
			long[] bounds = tree.childBounds;
			for (int i = 0; i < children.length; i++) {
				long distance = this.distance(bounds, i * DIMENSIONS * 2, this.minDistance);
				if (distance < this.minDistance) {
					Node<T> child = children[i];
					if (child.children == null) {
						this.minDistance = distance;
						this.closest = child;
					} else {
						this.visit(child);
					}
				}
			}
		}

		/** Stops early, with some value that is not less than the limit, once the distance reaches the limit. */
		private long distance(final long[] bounds, final int start, final long limit) {
			long distance = square(bounds, start, this.temperature)
				+ square(bounds, start + 2, this.humidity)
				+ square(bounds, start + 4, this.continentalness);
			if (distance >= limit) {
				return distance;
			}

			return distance
				+ square(bounds, start + 6, this.erosion)
				+ square(bounds, start + 8, this.depth)
				+ square(bounds, start + 10, this.weirdness)
				+ square(bounds, start + 12, 0L);
		}

		private static long square(final long[] bounds, final int index, final long target) {
			long outside = Math.max(Math.max(target - bounds[index + 1], bounds[index] - target), 0L);
			return outside * outside;
		}
	}
}