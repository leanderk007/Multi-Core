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

import it.unimi.dsi.fastutil.objects.ReferenceSet;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.AllOfRuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.AlwaysTrueTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.AnyOfRuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.HeightMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.NotRuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import org.jspecify.annotations.Nullable;

/**
 * OreFeature.doPlace for one ore. The rules that decide which blocks become ore are asked once per block state and
 * height range, and the results are kept. Only for rules that always give the same answer for these two.
 */
public final class FastOre {
	private static final ThreadLocal<Vein> VEINS = ThreadLocal.withInitial(Vein::new);
	private final boolean supported;
	private final int size;
	private final float discardChance;
	private final RuleTest[] rules;
	private final BlockState[] ores;
	/** The heights where the answer of a rule can change, ascending: each one is the first height of a new range. */
	private final int[] heightLimits;
	/**
	 * Hash table of the known results, shared by all threads. Never changed, only replaced by a larger copy. If two
	 * threads replace it at the same time, one result is lost and computed again later.
	 */
	private volatile @Nullable Matches[] matches = new Matches[32];

	public FastOre(final OreFeature feature) {
		List<BlockReplacement> targets = feature.targetStates();
		this.size = feature.size();
		this.discardChance = feature.discardChanceOnAirExposure();
		this.rules = new RuleTest[targets.size()];
		this.ores = new BlockState[targets.size()];
		TreeSet<Integer> limits = new TreeSet<>();
		boolean supported = true;
		for (int i = 0; i < this.rules.length; i++) {
			this.rules[i] = targets.get(i).target();
			this.ores[i] = targets.get(i).state();
			supported = supported && dependsOnStateAndHeight(this.rules[i], limits);
		}

		this.supported = supported;
		this.heightLimits = limits.stream().mapToInt(Integer::intValue).toArray();
	}

	/** Exact classes only: a subclass from another mod can do anything, and the random rules must use the random source. */
	private static boolean dependsOnStateAndHeight(final RuleTest rule, final TreeSet<Integer> heightLimits) {
		Class<?> type = rule.getClass();
		if (type == TagMatchTest.class || type == BlockMatchTest.class || type == BlockStateMatchTest.class || type == AlwaysTrueTest.class) {
			return true;
		} else if (type == HeightMatchTest.class) {
			HeightMatchTest height = (HeightMatchTest)rule;
			// No height is below the smallest int or above the largest one.
			if (height.minInclusive() != Integer.MIN_VALUE) {
				heightLimits.add(height.minInclusive());
			}

			if (height.maxInclusive() != Integer.MAX_VALUE) {
				heightLimits.add(height.maxInclusive() + 1);
			}

			return true;
		} else if (type == NotRuleTest.class) {
			return dependsOnStateAndHeight(((NotRuleTest)rule).rule(), heightLimits);
		} else if (type == AnyOfRuleTest.class) {
			return allDependOnStateAndHeight(((AnyOfRuleTest)rule).rules(), heightLimits);
		} else {
			return type == AllOfRuleTest.class && allDependOnStateAndHeight(((AllOfRuleTest)rule).rules(), heightLimits);
		}
	}

	private static boolean allDependOnStateAndHeight(final List<RuleTest> rules, final TreeSet<Integer> heightLimits) {
		for (RuleTest rule : rules) {
			if (!dependsOnStateAndHeight(rule, heightLimits)) {
				return false;
			}
		}

		return true;
	}

	/** Chunks that get new blocks below their old bottom (upgraded worlds) have a write check for each height. */
	public boolean supports(final WorldGenLevel level) {
		return this.supported && level.getClass() == WorldGenRegion.class && !((WorldGenRegion)level).center.isUpgrading();
	}

	/** Only if {@link #supports}. */
	public boolean place(
		final WorldGenLevel level,
		final RandomSource random,
		final double x0,
		final double x1,
		final double z0,
		final double z1,
		final double y0,
		final double y1,
		final int xStart,
		final int zStart,
		final int sizeXZ
	) {
		Vein vein = VEINS.get();
		vein.createSpheres(this.size, random, x0, x1, z0, z1, y0, y1);
		if (!vein.createColumns((WorldGenRegion)level, xStart, zStart, sizeXZ)) {
			return false;
		}

		try (vein) {
			return vein.place(this, random);
		}
	}

	private int heightRange(final int y) {
		int range = 0;
		while (range < this.heightLimits.length && y >= this.heightLimits[range]) {
			range++;
		}

		return range;
	}

	/** For each height range, the first target that replaces this state, or -1. */
	private int[] matches(final BlockState state, final RandomSource random) {
		@Nullable Matches[] table = this.matches;
		int slot = System.identityHashCode(state) & table.length - 1;
		while (true) {
			Matches found = table[slot];
			if (found == null || found.state == state && found.tags != tags(state)) {
				return this.addMatches(state, random);
			}

			if (found.state == state) {
				return found.targets;
			}

			slot = slot + 1 & table.length - 1;
		}
	}

	/** Reloading data packs gives each block a new set, so the same set means that the tags have not changed. */
	@SuppressWarnings("deprecation")
	private static @Nullable ReferenceSet<TagKey<Block>> tags(final BlockState state) {
		return state.getBlock().builtInRegistryHolder().tags;
	}

	private int[] addMatches(final BlockState state, final RandomSource random) {
		// Read before the rules are asked: if the tags change in between, this result is not used again.
		ReferenceSet<TagKey<Block>> tags = tags(state);
		int[] targets = new int[this.heightLimits.length + 1];
		for (int range = 0; range < targets.length; range++) {
			int y = range > 0 ? this.heightLimits[range - 1] : this.heightLimits.length > 0 ? this.heightLimits[0] - 1 : 0;
			BlockPos pos = new BlockPos(0, y, 0);
			targets[range] = -1;
			for (int i = 0; i < this.rules.length; i++) {
				if (this.rules[i].test(state, pos, random)) {
					targets[range] = i;
					break;
				}
			}
		}

		@Nullable Matches[] old = this.matches;
		int count = 1;
		for (Matches entry : old) {
			if (entry != null) {
				count++;
			}
		}

		@Nullable Matches[] table = new Matches[count * 2 > old.length ? old.length * 2 : old.length];
		insert(table, new Matches(state, tags, targets));
		for (Matches entry : old) {
			if (entry != null && entry.state != state) {
				insert(table, entry);
			}
		}

		this.matches = table;
		return targets;
	}

	private static void insert(final @Nullable Matches[] table, final Matches entry) {
		int slot = System.identityHashCode(entry.state) & table.length - 1;
		while (table[slot] != null) {
			slot = slot + 1 & table.length - 1;
		}

		table[slot] = entry;
	}

	private record Matches(BlockState state, @Nullable ReferenceSet<TagKey<Block>> tags, int[] targets) {
	}

	/** One vein: a row of spheres. Reused by the thread for its next vein. */
	private static final class Vein implements AutoCloseable {
		private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		private int size;
		private double[] centerX = new double[64];
		private double[] centerY = new double[64];
		private double[] centerZ = new double[64];
		/** Negative for spheres inside of another one. */
		private double[] radius = new double[64];
		private int xStart;
		private int zStart;
		private int sizeXZ;
		/** For each column of blocks, the lowest and the highest one that any sphere touches. */
		private int[] columnMinY = new int[1024];
		private int[] columnMaxY = new int[1024];
		private int minX;
		private int maxX;
		private int minZ;
		private int maxZ;
		private @Nullable WorldGenRegion region;
		private int regionMinSectionY;
		private int regionSectionCount;
		/** The sections around the vein that were used so far, like BulkSectionAccess. */
		private @Nullable LevelChunkSection[] sections = new LevelChunkSection[32];
		private int sectionCount;
		private int minSectionX;
		private int minSectionY;
		private int minSectionZ;
		private int sectionsX;
		private int sectionsZ;

		private void createSpheres(
			final int size, final RandomSource random, final double x0, final double x1, final double z0, final double z1, final double y0, final double y1
		) {
			this.size = size;
			if (this.radius.length < size) {
				this.centerX = new double[size];
				this.centerY = new double[size];
				this.centerZ = new double[size];
				this.radius = new double[size];
			}

			double[] radius = this.radius;
			double maxRadius = 0.0;
			for (int i = 0; i < size; i++) {
				float step = (float)i / size;
				this.centerX[i] = Mth.lerp(step, x0, x1);
				this.centerY[i] = Mth.lerp(step, y0, y1);
				this.centerZ[i] = Mth.lerp(step, z0, z1);
				double ss = random.nextDouble() * size / 16.0;
				radius[i] = ((Mth.sin((float)Math.PI * step) + 1.0F) * ss + 1.0) / 2.0;
				maxRadius = Math.max(maxRadius, radius[i]);
			}

			double stepDistance = Mth.length(x1 - x0, y1 - y0, z1 - z0) / size;
			for (int i1 = 0; i1 < size - 1; i1++) {
				if (radius[i1] <= 0.0) {
					continue;
				}

				for (int i2 = i1 + 1; i2 < size; i2++) {
					if (radius[i2] <= 0.0) {
						continue;
					}

					double distance = (i2 - i1) * stepDistance;
					double dr = radius[i1] - radius[i2];
					if (dr * dr > distance * distance) {
						if (!(dr > 0.0)) {
							radius[i1] = -1.0;
							break;
						}

						radius[i2] = -1.0;
					}

					if (distance > maxRadius) {
						break;
					}
				}
			}
		}

		/** False if the vein touches no block of the world. */
		private boolean createColumns(final WorldGenRegion region, final int xStart, final int zStart, final int sizeXZ) {
			int columns = sizeXZ * sizeXZ;
			if (this.columnMinY.length < columns) {
				this.columnMinY = new int[columns];
				this.columnMaxY = new int[columns];
			}

			int[] columnMinY = this.columnMinY;
			int[] columnMaxY = this.columnMaxY;
			Arrays.fill(columnMinY, 0, columns, Integer.MAX_VALUE);
			Arrays.fill(columnMaxY, 0, columns, Integer.MIN_VALUE);
			int gridMaxX = xStart + sizeXZ - 1;
			int gridMaxZ = zStart + sizeXZ - 1;
			int minBuildY = region.getMinY();
			int maxBuildY = region.getMaxY();
			int minX = Integer.MAX_VALUE;
			int maxX = Integer.MIN_VALUE;
			int minY = Integer.MAX_VALUE;
			int maxY = Integer.MIN_VALUE;
			int minZ = Integer.MAX_VALUE;
			int maxZ = Integer.MIN_VALUE;
			for (int i = 0; i < this.size; i++) {
				double r = this.radius[i];
				if (r < 0.0) {
					continue;
				}

				double square = r * r;
				double xx = this.centerX[i];
				double middleY = this.centerY[i] - 0.5;
				double zz = this.centerZ[i];
				int sphereMinX = Math.max(Mth.floor(xx - r), xStart);
				int sphereMinZ = Math.max(Mth.floor(zz - r), zStart);
				int sphereMaxX = Math.clamp(Mth.floor(xx + r), sphereMinX, gridMaxX);
				int sphereMaxZ = Math.clamp(Mth.floor(zz + r), sphereMinZ, gridMaxZ);
				for (int x = sphereMinX; x <= sphereMaxX; x++) {
					double dx = x + 0.5 - xx;
					double remainingX = square - dx * dx;
					if (remainingX <= 0.0) {
						continue;
					}

					int row = (x - xStart) * sizeXZ - zStart;
					for (int z = sphereMinZ; z <= sphereMaxZ; z++) {
						double dz = z + 0.5 - zz;
						double remaining = remainingX - dz * dz;
						if (remaining <= 0.0) {
							continue;
						}

						double halfSpan = Math.sqrt(remaining);
						int low = Math.max(Mth.floor(middleY - halfSpan) + 1, minBuildY);
						int high = Math.min(Mth.ceil(middleY + halfSpan) - 1, maxBuildY);
						if (low <= high) {
							int index = row + z;
							columnMinY[index] = Math.min(columnMinY[index], low);
							columnMaxY[index] = Math.max(columnMaxY[index], high);
							minX = Math.min(minX, x);
							maxX = Math.max(maxX, x);
							minY = Math.min(minY, low);
							maxY = Math.max(maxY, high);
							minZ = Math.min(minZ, z);
							maxZ = Math.max(maxZ, z);
						}
					}
				}
			}

			if (minY > maxY) {
				return false;
			}

			this.xStart = xStart;
			this.zStart = zStart;
			this.sizeXZ = sizeXZ;
			this.minX = minX;
			this.maxX = maxX;
			this.minZ = minZ;
			this.maxZ = maxZ;
			this.region = region;
			this.regionMinSectionY = region.getMinSectionY();
			this.regionSectionCount = region.getSectionsCount();
			// With one block more on each side for the air check.
			this.minSectionX = minX - 1 >> 4;
			this.minSectionY = minY - 1 >> 4;
			this.minSectionZ = minZ - 1 >> 4;
			this.sectionsX = (maxX + 1 >> 4) - this.minSectionX + 1;
			this.sectionsZ = (maxZ + 1 >> 4) - this.minSectionZ + 1;
			this.sectionCount = this.sectionsX * this.sectionsZ * ((maxY + 1 >> 4) - this.minSectionY + 1);
			// Always empty here: close() removes the sections.
			if (this.sections.length < this.sectionCount) {
				this.sections = new LevelChunkSection[this.sectionCount];
			}

			return true;
		}

		@Override
		public void close() {
			this.region = null;
			for (int i = 0; i < this.sectionCount; i++) {
				LevelChunkSection section = this.sections[i];
				if (section != null) {
					this.sections[i] = null;
					section.release();
				}
			}
		}

		private boolean place(final FastOre ore, final RandomSource random) {
			boolean placed = false;
			WorldGenRegion region = this.region;
			BlockState lastState = null;
			int[] matches = null;
			for (int x = this.minX; x <= this.maxX; x++) {
				int row = (x - this.xStart) * this.sizeXZ - this.zStart;
				for (int z = this.minZ; z <= this.maxZ; z++) {
					int minY = this.columnMinY[row + z];
					// The answer is the same for all heights, see supports().
					if (minY == Integer.MAX_VALUE || !region.ensureCanWrite(this.pos.set(x, minY, z))) {
						continue;
					}

					int maxY = this.columnMaxY[row + z];
					LevelChunkSection section = this.section(x >> 4, minY >> 4, z >> 4);
					for (int y = minY; y <= maxY; y++) {
						if ((y & 15) == 0) {
							section = this.section(x >> 4, y >> 4, z >> 4);
						}

						BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
						if (state != lastState) {
							matches = ore.matches(state, random);
							lastState = state;
						}

						int target = matches[ore.heightRange(y)];
						if (target >= 0 && (skipAirCheck(random, ore.discardChance) || !this.isNextToAir(x, y, z))) {
							section.setBlockState(x & 15, y & 15, z & 15, ore.ores[target], false);
							placed = true;
						}
					}
				}
			}

			return placed;
		}
		private static boolean skipAirCheck(final RandomSource random, final float discardChance) {
			if (discardChance <= 0.0F) {
				return true;
			} else {
				return discardChance >= 1.0F ? false : random.nextFloat() >= discardChance;
			}
		}

		/** In the order of Direction.values(), because the first air ends the search and the others are not loaded. */
		private boolean isNextToAir(final int x, final int y, final int z) {
			return this.isAir(x, y - 1, z)
				|| this.isAir(x, y + 1, z)
				|| this.isAir(x, y, z - 1)
				|| this.isAir(x, y, z + 1)
				|| this.isAir(x - 1, y, z)
				|| this.isAir(x + 1, y, z);
		}

		private boolean isAir(final int x, final int y, final int z) {
			LevelChunkSection section = this.section(x >> 4, y >> 4, z >> 4);
			return section == null || section.getBlockState(x & 15, y & 15, z & 15).isAir();
		}

		/** Null above and below the world. */
		private @Nullable LevelChunkSection section(final int x, final int y, final int z) {
			int index = ((y - this.minSectionY) * this.sectionsZ + z - this.minSectionZ) * this.sectionsX + x - this.minSectionX;
			LevelChunkSection section = this.sections[index];
			return section != null ? section : this.acquireSection(index, x, y, z);
		}

		private @Nullable LevelChunkSection acquireSection(final int index, final int x, final int y, final int z) {
			int sectionIndex = y - this.regionMinSectionY;
			if (sectionIndex < 0 || sectionIndex >= this.regionSectionCount) {
				return null;
			}

			LevelChunkSection section = this.region.getChunk(x, z).getSection(sectionIndex);
			section.acquire();
			this.sections[index] = section;
			return section;
		}
	}
}
