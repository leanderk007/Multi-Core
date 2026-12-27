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
import java.util.Set;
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
		// One bit of an int per target.
		boolean supported = targets.size() <= Integer.SIZE;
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
			if (height.minInclusive != Integer.MIN_VALUE) {
				heightLimits.add(height.minInclusive);
			}

			if (height.maxInclusive != Integer.MAX_VALUE) {
				heightLimits.add(height.maxInclusive + 1);
			}

			return true;
		} else if (type == NotRuleTest.class) {
			return dependsOnStateAndHeight(((NotRuleTest)rule).rule, heightLimits);
		} else if (type == AnyOfRuleTest.class) {
			return allDependOnStateAndHeight(((AnyOfRuleTest)rule).rules, heightLimits);
		} else {
			return type == AllOfRuleTest.class && allDependOnStateAndHeight(((AllOfRuleTest)rule).rules, heightLimits);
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
		final int yStart,
		final int zStart,
		final int sizeXZ,
		final int sizeY
	) {
		Vein vein = VEINS.get();
		vein.createSpheres(this.size, random, x0, x1, z0, z1, y0, y1);
		vein.open((WorldGenRegion)level, xStart, yStart, zStart, sizeXZ, sizeY);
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

	/** For each height range, one bit for each target that replaces this state. */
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
	private static @Nullable Set<TagKey<Block>> tags(final BlockState state) {
		return state.getBlock().builtInRegistryHolder().tags;
	}

	private int[] addMatches(final BlockState state, final RandomSource random) {
		// Read before the rules are asked: if the tags change in between, this result is not used again.
		Set<TagKey<Block>> tags = tags(state);
		int[] targets = new int[this.heightLimits.length + 1];
		for (int range = 0; range < targets.length; range++) {
			int y = range > 0 ? this.heightLimits[range - 1] : this.heightLimits.length > 0 ? this.heightLimits[0] - 1 : 0;
			BlockPos pos = new BlockPos(0, y, 0);
			for (int i = 0; i < this.rules.length; i++) {
				if (this.rules[i].test(state, pos, random)) {
					targets[range] |= 1 << i;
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

	private record Matches(BlockState state, @Nullable Set<TagKey<Block>> tags, int[] targets) {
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
		private double[] squaresY = new double[16];
		private double[] squaresZ = new double[16];
		private int xStart;
		private int yStart;
		private int zStart;
		private int strideY;
		private int strideZ;
		/** One bit per block that was already tried. */
		private long[] tested = new long[256];
		private @Nullable WorldGenRegion region;
		private int minBuildY;
		private int maxBuildY;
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

			double[] centerX = this.centerX;
			double[] centerY = this.centerY;
			double[] centerZ = this.centerZ;
			double[] radius = this.radius;
			for (int i = 0; i < size; i++) {
				float step = (float)i / size;
				centerX[i] = Mth.lerp(step, x0, x1);
				centerY[i] = Mth.lerp(step, y0, y1);
				centerZ[i] = Mth.lerp(step, z0, z1);
				double ss = random.nextDouble() * size / 16.0;
				radius[i] = ((Mth.sin((float)Math.PI * step) + 1.0F) * ss + 1.0) / 2.0;
			}

			for (int i1 = 0; i1 < size - 1; i1++) {
				if (radius[i1] <= 0.0) {
					continue;
				}

				for (int i2 = i1 + 1; i2 < size; i2++) {
					if (radius[i2] <= 0.0) {
						continue;
					}

					double dx = centerX[i1] - centerX[i2];
					double dy = centerY[i1] - centerY[i2];
					double dz = centerZ[i1] - centerZ[i2];
					double dr = radius[i1] - radius[i2];
					if (dr * dr > dx * dx + dy * dy + dz * dz) {
						if (dr > 0.0) {
							radius[i2] = -1.0;
						} else {
							radius[i1] = -1.0;
							// The original goes on, but with a radius of -1 it can only remove this sphere again.
							break;
						}
					}
				}
			}
		}

		private void open(final WorldGenRegion region, final int xStart, final int yStart, final int zStart, final int sizeXZ, final int sizeY) {
			this.xStart = xStart;
			this.yStart = yStart;
			this.zStart = zStart;
			// One too small in the original, so that some different blocks have the same bit. This must stay.
			this.strideY = sizeXZ;
			this.strideZ = sizeXZ * sizeY;
			int maxX = xStart;
			int maxY = yStart;
			int maxZ = zStart;
			for (int i = 0; i < this.size; i++) {
				double r = this.radius[i];
				if (!(r < 0.0)) {
					maxX = Math.max(maxX, Mth.floor(this.centerX[i] + r));
					maxY = Math.max(maxY, Mth.floor(this.centerY[i] + r));
					maxZ = Math.max(maxZ, Mth.floor(this.centerZ[i] + r));
				}
			}

			int testedWords = (maxX - xStart + (maxY - yStart) * this.strideY + (maxZ - zStart) * this.strideZ >> 6) + 1;
			if (this.tested.length < testedWords) {
				this.tested = new long[testedWords];
			} else {
				Arrays.fill(this.tested, 0, testedWords, 0L);
			}

			this.region = region;
			this.minBuildY = region.getMinY();
			this.maxBuildY = region.getMaxY();
			this.regionMinSectionY = region.getMinSectionY();
			this.regionSectionCount = region.getSectionsCount();
			// With one block more on each side for the air check.
			this.minSectionX = xStart - 1 >> 4;
			this.minSectionY = yStart - 1 >> 4;
			this.minSectionZ = zStart - 1 >> 4;
			this.sectionsX = (maxX + 1 >> 4) - this.minSectionX + 1;
			this.sectionsZ = (maxZ + 1 >> 4) - this.minSectionZ + 1;
			this.sectionCount = this.sectionsX * this.sectionsZ * ((maxY + 1 >> 4) - this.minSectionY + 1);
			if (this.sections.length < this.sectionCount) {
				this.sections = new LevelChunkSection[this.sectionCount];
			} else {
				Arrays.fill(this.sections, 0, this.sectionCount, null);
			}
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
			long[] tested = this.tested;
			LevelChunkSection section = null;
			int sectionX = 0;
			int sectionY = 0;
			int sectionZ = 0;
			BlockState lastState = null;
			int[] matches = null;
			for (int i = 0; i < this.size; i++) {
				double r = this.radius[i];
				if (r < 0.0) {
					continue;
				}

				double xx = this.centerX[i];
				double yy = this.centerY[i];
				double zz = this.centerZ[i];
				int xMin = Math.max(Mth.floor(xx - r), this.xStart);
				int yMin = Math.max(Mth.floor(yy - r), this.yStart);
				int zMin = Math.max(Mth.floor(zz - r), this.zStart);
				int xMax = Math.max(Mth.floor(xx + r), xMin);
				int yMax = Math.max(Mth.floor(yy + r), yMin);
				int zMax = Math.max(Mth.floor(zz + r), zMin);
				yMin = Math.max(yMin, this.minBuildY);
				yMax = Math.min(yMax, this.maxBuildY);
				double[] squaresY = this.squaresY = squares(this.squaresY, yMin, yMax, yy, r);
				double[] squaresZ = this.squaresZ = squares(this.squaresZ, zMin, zMax, zz, r);
				for (int x = xMin; x <= xMax; x++) {
					double xd = (x + 0.5 - xx) / r;
					double squareX = xd * xd;
					if (!(squareX < 1.0)) {
						continue;
					}

					for (int y = yMin; y <= yMax; y++) {
						double squareXY = squareX + squaresY[y - yMin];
						if (!(squareXY < 1.0)) {
							continue;
						}

						int heightRange = ore.heightRange(y);
						int rowIndex = x - this.xStart + (y - this.yStart) * this.strideY;
						for (int z = zMin; z <= zMax; z++) {
							if (!(squareXY + squaresZ[z - zMin] < 1.0)) {
								continue;
							}

							int index = rowIndex + (z - this.zStart) * this.strideZ;
							long bit = 1L << index;
							if ((tested[index >> 6] & bit) != 0L) {
								continue;
							}

							tested[index >> 6] |= bit;
							if (section == null || sectionZ != z >> 4 || sectionY != y >> 4 || sectionX != x >> 4) {
								// The answer is the same for the whole chunk. Refused blocks ask each time, because that is logged.
								if (!region.ensureCanWrite(this.pos.set(x, y, z))) {
									continue;
								}

								sectionX = x >> 4;
								sectionY = y >> 4;
								sectionZ = z >> 4;
								section = this.section(sectionX, sectionY, sectionZ);
								if (section == null) {
									continue;
								}
							}

							BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
							if (state != lastState) {
								matches = ore.matches(state, random);
								lastState = state;
							}

							// Targets in their order. If one fails the air check, the next one that matches gets its own try.
							for (int targets = matches[heightRange]; targets != 0; targets &= targets - 1) {
								if (skipAirCheck(random, ore.discardChance) || !this.isNextToAir(x, y, z)) {
									section.setBlockState(x & 15, y & 15, z & 15, ore.ores[Integer.numberOfTrailingZeros(targets)], false);
									placed = true;
									break;
								}
							}
						}
					}
				}
			}

			return placed;
		}

		/** The square of the distance from the center in one direction, relative to the radius. */
		private static double[] squares(final double[] reuse, final int min, final int max, final double center, final double radius) {
			double[] squares = reuse.length > max - min ? reuse : new double[max - min + 1];
			for (int i = min; i <= max; i++) {
				double distance = (i + 0.5 - center) / radius;
				squares[i - min] = distance * distance;
			}

			return squares;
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
