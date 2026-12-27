/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.client;

import com.mojang.serialization.Codec;
import io.github.leanderk007.multicore.CoreMode;
import io.github.leanderk007.multicore.CpuCores;
import io.github.leanderk007.multicore.MultiCore;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

public final class CpuCoresScreen extends OptionsSubScreen {
	private static final Component TITLE = Component.translatable("multi-core.options.title");
	private final OptionInstance<CoreMode> mode = new OptionInstance<>(
		"multi-core.options.mode",
		value -> Tooltip.create(Component.translatable("multi-core.options.mode." + value.id() + ".tooltip")),
		(_, value) -> Component.translatable("multi-core.options.mode." + value.id()),
		new OptionInstance.Enum<>(List.of(CoreMode.values()), Codec.STRING.xmap(CoreMode::valueOf, CoreMode::name)),
		MultiCore.config().mode(),
		value -> {
			MultiCore.config().setMode(value);
			CpuCores.apply(MultiCore.config());
			this.updateSliders();
		}
	);
	private final OptionInstance<Integer> cores = slider("multi-core.options.cores", MultiCore.config().cores(), MultiCore.config()::setCores);
	private final OptionInstance<Integer> autoMin = slider("multi-core.options.autoMin", MultiCore.config().autoMin(), value -> {
		MultiCore.config().setAutoMin(value);
		this.showAutoLimits();
	});
	private final OptionInstance<Integer> autoMax = slider("multi-core.options.autoMax", MultiCore.config().autoMax(), value -> {
		MultiCore.config().setAutoMax(value);
		this.showAutoLimits();
	});

	public CpuCoresScreen(final Screen lastScreen, final Options options) {
		super(lastScreen, options, TITLE);
	}

	private static OptionInstance<Integer> slider(final String key, final int initial, final IntConsumer save) {
		return new OptionInstance<>(
			key,
			OptionInstance.cachedConstantTooltip(Component.translatable(key + ".tooltip")),
			(caption, value) -> Options.genericValueLabel(
				caption,
				value == CpuCores.available()
					? Component.translatable("multi-core.options.cores.all", value)
					: Component.translatable("multi-core.options.cores.value", value, CpuCores.available())
			),
			// false: applied when the slider comes to rest, not at every step while dragging
			new OptionInstance.IntRange(1, CpuCores.available(), false),
			initial,
			value -> {
				save.accept(value);
				CpuCores.apply(MultiCore.config());
			}
		);
	}

	@Override
	protected void addOptions() {
		this.list.addBig(this.mode);
		this.list.addSmall(this.autoMin, this.autoMax);
		this.list.addBig(this.cores);
		this.updateSliders();
	}

	/** Only the sliders of the chosen mode can be moved. */
	private void updateSliders() {
		CoreMode mode = MultiCore.config().mode();
		this.setActive(this.autoMin, mode == CoreMode.AUTO);
		this.setActive(this.autoMax, mode == CoreMode.AUTO);
		this.setActive(this.cores, mode == CoreMode.MANUAL);
	}

	private void setActive(final OptionInstance<Integer> option, final boolean active) {
		AbstractWidget widget = this.list == null ? null : this.list.findOption(option);
		if (widget != null) {
			widget.active = active;
		}
	}

	/** One limit can move the other one along. */
	private void showAutoLimits() {
		if (this.autoMin.get() != MultiCore.config().autoMin()) {
			this.autoMin.set(MultiCore.config().autoMin());
			this.resetOption(this.autoMin);
		}

		if (this.autoMax.get() != MultiCore.config().autoMax()) {
			this.autoMax.set(MultiCore.config().autoMax());
			this.resetOption(this.autoMax);
		}
	}
}