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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.DoubleSupplier;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.AbovePreliminarySurfaceCondition;
import net.minecraft.world.level.levelgen.material.condition.BiomeCondition;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.condition.NoiseThresholdCondition;
import net.minecraft.world.level.levelgen.material.condition.NotCondition;
import net.minecraft.world.level.levelgen.material.condition.StoneDepthCondition;
import net.minecraft.world.level.levelgen.material.condition.VerticalGradientCondition;
import net.minecraft.world.level.levelgen.material.condition.WaterCondition;
import net.minecraft.world.level.levelgen.material.condition.YCondition;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import net.minecraft.world.level.levelgen.placement.CaveSurface;
import org.jspecify.annotations.Nullable;

/**
 * The surface rules for one chunk. Minecraft asks every rule about every stone block. Most rules can be decided for
 * a whole range of heights at once: deep below the surface only few are left, often none. So the rules are
 * shortened for each range of heights, once for blocks above the preliminary surface and once for those below it.
 */
final class SurfaceRules {
	private static final int UNKNOWN = -1;
	private static final int FALSE = 0;
	private static final int TRUE = 1;
	private static final Rule NOT_SIMPLIFIED = new Fixed(null);

	private final MaterialRuleContext context;
	private final @Nullable Set<Holder<Biome>> possibleBiomes;
	private final TreeSet<Integer> rangeStarts = new TreeSet<>();
	private final Rule all;
	private boolean usesPreliminarySurface;
	private int veins;
	private final int minY;
	private final int maxY;
	/** First height of each range. */
	private final int[] starts;
	private final byte[] rangeOfY;
	private final Rule[] above;
	private final Rule[] below;

	SurfaceRules(final MaterialRule rule, final MaterialRuleContext context, final @Nullable Set<Holder<Biome>> possibleBiomes, final int minY, final int maxY) {
		this.context = context;
		this.possibleBiomes = possibleBiomes;
		this.minY = minY;
		this.maxY = maxY;
		this.all = this.compile(rule);
		this.rangeStarts.add(minY);
		this.starts = this.rangeStarts.stream().filter(y -> y >= minY && y <= maxY).limit(Byte.MAX_VALUE).mapToInt(y -> y).toArray();
		this.rangeOfY = new byte[maxY - minY + 1];
		for (int range = 0; range < this.starts.length; range++) {
			Arrays.fill(this.rangeOfY, this.starts[range] - minY, this.rangeOfY.length, (byte)range);
		}

		this.above = new Rule[this.starts.length];
		this.below = new Rule[this.starts.length];
		Arrays.fill(this.above, NOT_SIMPLIFIED);
		Arrays.fill(this.below, NOT_SIMPLIFIED);
	}

	boolean usesPreliminarySurface() {
		return this.usesPreliminarySurface;
	}

	/** The rules that are left at this height. Null: none, the block stays as it is. */
	@Nullable Rule at(final int y, final boolean abovePreliminarySurface) {
		int range = this.rangeOfY[y - this.minY];
		Rule[] rules = abovePreliminarySurface ? this.above : this.below;
		Rule rule = rules[range];
		if (rule == NOT_SIMPLIFIED) {
			int end = range + 1 < this.starts.length ? this.starts[range + 1] - 1 : this.maxY;
			rule = this.all.simplify(new Range(this.starts[range], end, abovePreliminarySurface));
			rules[range] = rule;
		}

		return rule;
	}

	/** The lowest height with the same rules as this one. */
	int rangeStart(final int y) {
		return this.starts[this.rangeOfY[y - this.minY]];
	}

	private record Range(int minY, int maxY, boolean abovePreliminarySurface) {
	}

	private Rule compile(final MaterialRule rule) {
		return switch (rule) {
			case MaterialRule.HolderHolder holder -> this.compile(holder.holder().value());
			case BlockRule block -> new Fixed(block.resultState());
			case SequenceRule sequence -> new Sequence(sequence.sequence().stream().map(this::compile).toArray(Rule[]::new));
			case ConditionRule condition -> new If(this.compile(condition.ifTrue()), this.compile(condition.thenRun()));
			case OreVeinRule vein when !SharedConstants.DEBUG_DISABLE_ORE_VEINS && !SharedConstants.DEBUG_ORE_VEINS -> new Vein(vein);
			default -> new Original(rule.compile(this.context));
		};
	}

	private Condition compile(final MaterialCondition condition) {
		return switch (condition) {
			case MaterialCondition.HolderHolder holder -> this.compile(holder.holder().value());
			case NotCondition not -> new Not(this.compile(not.target()));
			case BiomeCondition biome -> new InBiome(biome.biomes());
			case YCondition y -> new AboveY(y);
			case VerticalGradientCondition gradient -> new Gradient(gradient);
			case StoneDepthCondition depth -> new StoneDepth(depth);
			case WaterCondition water -> new Water(water);
			case NoiseThresholdCondition noise -> new NoiseRange(noise);
			case AbovePreliminarySurfaceCondition _ -> {
				this.usesPreliminarySurface = true;
				yield new AbovePreliminarySurface();
			}
			default -> new OriginalCondition(condition.compile(this.context));
		};
	}

	abstract static class Rule {
		/** Null: this rule does not apply to the current block. */
		abstract @Nullable BlockState apply();

		/** Null: this rule never applies in this range. */
		abstract @Nullable Rule simplify(Range range);

		boolean alwaysApplies() {
			return false;
		}
	}

	static final class Fixed extends Rule {
		final @Nullable BlockState state;
		private int id = -1;

		Fixed(final @Nullable BlockState state) {
			this.state = state;
		}

		/** Rules and chunk states both last for one chunk, so the id stays the same. */
		char id(final ChunkStates chunkStates) {
			if (this.id == -1) {
				this.id = chunkStates.id(this.state);
			}

			return (char)this.id;
		}

		@Override
		@Nullable BlockState apply() {
			return this.state;
		}

		@Override
		Rule simplify(final Range range) {
			return this;
		}

		@Override
		boolean alwaysApplies() {
			return true;
		}
	}

	private static final class Sequence extends Rule {
		private final Rule[] rules;

		Sequence(final Rule[] rules) {
			this.rules = rules;
		}

		@Override
		@Nullable BlockState apply() {
			for (Rule rule : this.rules) {
				BlockState state = rule.apply();
				if (state != null) {
					return state;
				}
			}

			return null;
		}

		@Override
		@Nullable Rule simplify(final Range range) {
			List<Rule> left = new ArrayList<>(this.rules.length);
			for (Rule rule : this.rules) {
				Rule simplified = rule.simplify(range);
				if (simplified instanceof Sequence sequence) {
					left.addAll(Arrays.asList(sequence.rules));
				} else if (simplified != null) {
					left.add(simplified);
				}

				if (simplified != null && simplified.alwaysApplies()) {
					break;
				}
			}

			return left.isEmpty() ? null : left.size() == 1 ? left.getFirst() : new Sequence(left.toArray(Rule[]::new));
		}

		@Override
		boolean alwaysApplies() {
			return this.rules[this.rules.length - 1].alwaysApplies();
		}
	}

	private static final class If extends Rule {
		private final Condition condition;
		private final Rule rule;

		If(final Condition condition, final Rule rule) {
			this.condition = condition;
			this.rule = rule;
		}

		@Override
		@Nullable BlockState apply() {
			return this.condition.test() ? this.rule.apply() : null;
		}

		@Override
		@Nullable Rule simplify(final Range range) {
			int known = this.condition.known(range);
			if (known == FALSE) {
				return null;
			}

			Rule simplified = this.rule.simplify(range);
			if (simplified == null || known == TRUE) {
				return simplified;
			}

			return simplified == this.rule ? this : new If(this.condition, simplified);
		}
	}

	private final class Original extends Rule {
		private final RuleEvaluator rule;

		Original(final RuleEvaluator rule) {
			this.rule = rule;
		}

		@Override
		@Nullable BlockState apply() {
			MaterialRuleContext context = SurfaceRules.this.context;
			return this.rule.tryApply(context.blockX(), context.blockY(), context.blockZ());
		}

		@Override
		Rule simplify(final Range range) {
			return this;
		}
	}

	private final class Vein extends Rule {
		private final OreVeinRule vein;
		private final DensityVolume volume;
		private final DensitySampler.Bound densitySampler;
		private final DensityBuffer density;
		private final PositionalRandomFactory randomFactory;
		private @Nullable DensityBuffer richness;
		private DensitySampler.@Nullable Bound richnessSampler;
		private DensitySampler.@Nullable Bound gapSampler;
		private final int slot;
		/** Lowest and highest block of the volume where the vein has a positive density. */
		private int minVeinY = Integer.MAX_VALUE;
		private int maxVeinY = Integer.MIN_VALUE;

		Vein(final OreVeinRule vein) {
			this.vein = vein;
			this.volume = SurfaceRules.this.context.expectedVolume;
			this.slot = SurfaceRules.this.veins++;
			this.densitySampler = SurfaceRules.this.context.densitySamplers.get(vein.density());
			this.density = VeinBuffers.get(this.slot * 2, this.volume.size());
			this.densitySampler.sampleVolume(this.density, this.volume);
			this.randomFactory = SurfaceRules.this.context.getOrCreateRandomFactory(Identifier.withDefaultNamespace("ore"));
			this.findHeights();
			if (this.minVeinY <= this.maxVeinY) {
				SurfaceRules.this.rangeStarts.add(this.minVeinY);
				SurfaceRules.this.rangeStarts.add(this.maxVeinY + 1);
			}

			SurfaceRules.this.rangeStarts.add(this.volume.minBlockY());
			SurfaceRules.this.rangeStarts.add(this.volume.maxBlockY() + 1);
		}

		private void findHeights() {
			float[] values = this.density.values;
			int sizeY = this.volume.sizeY();
			int low = sizeY;
			int high = -1;
			for (int column = this.volume.sizeX() * this.volume.sizeZ() - 1; column >= 0; column--) {
				int start = column * sizeY;
				for (int y = 0; y < low; y++) {
					if (!(values[start + y] <= 0.0F)) {
						low = y;
					}
				}

				for (int y = sizeY - 1; y > high; y--) {
					if (!(values[start + y] <= 0.0F)) {
						high = y;
					}
				}
			}

			if (high >= 0) {
				this.minVeinY = this.volume.blockY(low);
				this.maxVeinY = this.volume.blockY(high);
			}
		}

		@Override
		@Nullable Rule simplify(final Range range) {
			boolean inVolume = range.minY >= this.volume.minBlockY() && range.maxY <= this.volume.maxBlockY();
			return inVolume && (range.maxY < this.minVeinY || range.minY > this.maxVeinY) ? null : this;
		}

		@Override
		@Nullable BlockState apply() {
			int blockX = SurfaceRules.this.context.blockX();
			int blockY = SurfaceRules.this.context.blockY();
			int blockZ = SurfaceRules.this.context.blockZ();
			int index = this.volume.indexOfBlock(blockX, blockY, blockZ);
			float density = index == -1 ? this.densitySampler.sampleValue(blockX, blockY, blockZ) : this.density.get(index);
			if (density <= 0.0F) {
				return null;
			}

			RandomSource random = this.randomFactory.at(blockX, blockY, blockZ);
			if (random.nextFloat() > density) {
				return null;
			}

			if (random.nextFloat() < this.richness(index, blockX, blockY, blockZ) && this.gap(blockX, blockY, blockZ) < 0.0F) {
				return random.nextFloat() < this.vein.rawOreChance() ? this.vein.rawOreBlock() : this.vein.oreBlock();
			}

			return this.vein.fillerBlock();
		}

		private float richness(final int index, final int blockX, final int blockY, final int blockZ) {
			if (this.richnessSampler == null) {
				this.richnessSampler = SurfaceRules.this.context.densitySamplers.get(this.vein.richness());
			}

			if (index == -1) {
				return this.richnessSampler.sampleValue(blockX, blockY, blockZ);
			}

			if (this.richness == null) {
				this.richness = VeinBuffers.get(this.slot * 2 + 1, this.volume.size());
				this.richnessSampler.sampleVolume(this.richness, this.volume);
			}

			return this.richness.get(index);
		}

		private float gap(final int blockX, final int blockY, final int blockZ) {
			if (this.gapSampler == null) {
				this.gapSampler = SurfaceRules.this.context.densitySamplers.get(this.vein.fillerGap());
			}

			return this.gapSampler.sampleValue(blockX, blockY, blockZ);
		}
	}

	/** Large arrays that a thread uses again for its next chunk. */
	private static final class VeinBuffers {
		private static final ThreadLocal<List<DensityBuffer>> BUFFERS = ThreadLocal.withInitial(ArrayList::new);

		static DensityBuffer get(final int slot, final int size) {
			List<DensityBuffer> buffers = BUFFERS.get();
			while (buffers.size() <= slot) {
				buffers.add(DensityBuffer.createUnpooled(0));
			}

			DensityBuffer buffer = buffers.get(slot);
			if (buffer.capacity() < size) {
				buffer = DensityBuffer.createUnpooled(size);
				buffers.set(slot, buffer);
			}

			buffer.size = size;
			return buffer;
		}
	}

	private abstract static class Condition {
		abstract boolean test();

		/** Whether the condition is TRUE or FALSE for every block in this range, or UNKNOWN. */
		int known(final Range range) {
			return UNKNOWN;
		}
	}

	private static final class OriginalCondition extends Condition {
		private final ConditionEvaluator condition;

		OriginalCondition(final ConditionEvaluator condition) {
			this.condition = condition;
		}

		@Override
		boolean test() {
			return this.condition.test();
		}
	}

	private static final class Not extends Condition {
		private final Condition condition;

		Not(final Condition condition) {
			this.condition = condition;
		}

		@Override
		boolean test() {
			return !this.condition.test();
		}

		@Override
		int known(final Range range) {
			int known = this.condition.known(range);
			return known == UNKNOWN ? UNKNOWN : 1 - known;
		}
	}

	private final class InBiome extends Condition {
		private final HolderSet<Biome> biomes;
		private final int known;
		private @Nullable Holder<Biome> lastBiome;
		private boolean lastResult;

		InBiome(final HolderSet<Biome> biomes) {
			this.biomes = biomes;
			this.known = SurfaceRules.this.possibleBiomes == null ? UNKNOWN : this.compare(SurfaceRules.this.possibleBiomes);
		}

		private int compare(final Set<Holder<Biome>> possibleBiomes) {
			int matches = 0;
			for (Holder<Biome> biome : possibleBiomes) {
				if (this.biomes.contains(biome)) {
					matches++;
				}
			}

			return matches == 0 ? FALSE : matches == possibleBiomes.size() ? TRUE : UNKNOWN;
		}

		@Override
		boolean test() {
			if (this.known != UNKNOWN) {
				return this.known == TRUE;
			}

			Holder<Biome> biome = SurfaceRules.this.context.getBiome();
			if (biome != this.lastBiome) {
				this.lastResult = this.biomes.contains(biome);
				this.lastBiome = biome;
			}

			return this.lastResult;
		}

		@Override
		int known(final Range range) {
			return this.known;
		}
	}

	private final class AboveY extends Condition {
		private final int anchor;
		private final int surfaceDepthMultiplier;
		private final boolean addStoneDepth;

		AboveY(final YCondition condition) {
			this.anchor = SurfaceRules.this.context.resolveAnchorY(condition.anchor());
			this.surfaceDepthMultiplier = condition.surfaceDepthMultiplier();
			this.addStoneDepth = condition.addStoneDepth();
			if (this.surfaceDepthMultiplier == 0) {
				SurfaceRules.this.rangeStarts.add(this.anchor);
			}
		}

		@Override
		boolean test() {
			MaterialRuleContext context = SurfaceRules.this.context;
			return context.blockY() + (this.addStoneDepth ? context.stoneDepthAbove() : 0) >= this.anchor + context.surfaceDepth() * this.surfaceDepthMultiplier;
		}

		@Override
		int known(final Range range) {
			if (this.surfaceDepthMultiplier != 0) {
				return UNKNOWN;
			}

			return range.minY >= this.anchor ? TRUE : !this.addStoneDepth && range.maxY < this.anchor ? FALSE : UNKNOWN;
		}
	}

	private final class Gradient extends Condition {
		private final int trueAtAndBelow;
		private final int falseAtAndAbove;
		private final PositionalRandomFactory randomFactory;

		Gradient(final VerticalGradientCondition condition) {
			this.trueAtAndBelow = SurfaceRules.this.context.resolveAnchorY(condition.trueAtAndBelow());
			this.falseAtAndAbove = SurfaceRules.this.context.resolveAnchorY(condition.falseAtAndAbove());
			this.randomFactory = SurfaceRules.this.context.getOrCreateRandomFactory(condition.randomName());
			SurfaceRules.this.rangeStarts.add(this.trueAtAndBelow + 1);
			SurfaceRules.this.rangeStarts.add(this.falseAtAndAbove);
		}

		@Override
		boolean test() {
			MaterialRuleContext context = SurfaceRules.this.context;
			int blockY = context.blockY();
			if (blockY <= this.trueAtAndBelow) {
				return true;
			}

			if (blockY >= this.falseAtAndAbove) {
				return false;
			}

			double probability = Mth.map(blockY, this.trueAtAndBelow, this.falseAtAndAbove, 1.0, 0.0);
			return this.randomFactory.at(context.blockX(), blockY, context.blockZ()).nextFloat() < probability;
		}

		@Override
		int known(final Range range) {
			return range.maxY <= this.trueAtAndBelow ? TRUE : range.minY > this.trueAtAndBelow && range.minY >= this.falseAtAndAbove ? FALSE : UNKNOWN;
		}
	}

	private final class StoneDepth extends Condition {
		private final boolean ceiling;
		private final int offset;
		private final boolean addSurfaceDepth;
		private final int secondaryDepthRange;

		StoneDepth(final StoneDepthCondition condition) {
			this.ceiling = condition.surfaceType() == CaveSurface.CEILING;
			this.offset = condition.offset();
			this.addSurfaceDepth = condition.addSurfaceDepth();
			this.secondaryDepthRange = condition.secondaryDepthRange();
		}

		@Override
		boolean test() {
			MaterialRuleContext context = SurfaceRules.this.context;
			int stoneDepth = this.ceiling ? context.stoneDepthBelow() : context.stoneDepthAbove();
			int surfaceDepth = this.addSurfaceDepth ? context.surfaceDepth() : 0;
			int secondary = this.secondaryDepthRange == 0 ? 0 : (int)Mth.map(context.getSurfaceSecondary(), -1.0, 1.0, 0.0, this.secondaryDepthRange);
			return stoneDepth <= 1 + this.offset + surfaceDepth + secondary;
		}
	}

	private final class Water extends Condition {
		private final int offset;
		private final int surfaceDepthMultiplier;
		private final boolean addStoneDepth;

		Water(final WaterCondition condition) {
			this.offset = condition.offset();
			this.surfaceDepthMultiplier = condition.surfaceDepthMultiplier();
			this.addStoneDepth = condition.addStoneDepth();
		}

		@Override
		boolean test() {
			MaterialRuleContext context = SurfaceRules.this.context;
			int waterHeight = context.waterHeight();
			return waterHeight == Integer.MIN_VALUE
				|| context.blockY() + (this.addStoneDepth ? context.stoneDepthAbove() : 0)
					>= waterHeight + this.offset + context.surfaceDepth() * this.surfaceDepthMultiplier;
		}
	}

	private final class NoiseRange extends Condition {
		private final DoubleSupplier noise;
		private final double min;
		private final double max;

		NoiseRange(final NoiseThresholdCondition condition) {
			this.noise = SurfaceRules.this.context.getNoiseSampler(condition.noise(), condition.is3d());
			this.min = condition.minThreshold();
			this.max = condition.maxThreshold();
		}

		@Override
		boolean test() {
			double value = this.noise.getAsDouble();
			return value >= this.min && value <= this.max;
		}
	}

	private final class AbovePreliminarySurface extends Condition {
		@Override
		boolean test() {
			return SurfaceRules.this.context.blockY() >= SurfaceRules.this.context.getMinSurfaceLevel();
		}

		@Override
		int known(final Range range) {
			return range.abovePreliminarySurface ? TRUE : FALSE;
		}
	}
}
