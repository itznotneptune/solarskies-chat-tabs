// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.gui;

import dev.solarskies.chattabs.Updater;
import dev.solarskies.chattabs.config.ConfigEdit;
import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.config.ExtendedConfig;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Updates, and how chat windows look. */
public final class SettingsScreen extends BaseScreen {
	private Component shownStatus = Updater.status();

	public SettingsScreen(@Nullable Screen parent) {
		super(Component.translatable("solarchattabs.gui.settings"), parent);
	}

	@Override
	protected void build() {
		ExtendedConfig c = ConfigManager.get().config();
		shownStatus = Updater.status();
		section(Component.translatable("solarchattabs.gui.updates"));
		card(Component.translatable("solarchattabs.gui.auto_update.title"), Component.translatable("solarchattabs.gui.auto_update.desc"),
				toggle("solarchattabs.gui.auto_update", c.autoUpdate(), () -> apply(new ConfigEdit.SetAutoUpdate(!c.autoUpdate()))));
		card(Component.translatable("solarchattabs.gui.version", Updater.version()), shownStatus,
				button("solarchattabs.gui.check_now", () -> { Updater.check(); rebuildWidgets(); }).enabled(!Updater.busy()));

		Options o = minecraft.options;
		ExtendedConfig.Appearance a = c.appearance();
		section(Component.translatable("solarchattabs.gui.appearance"));
		percent("backgroundOpacity", a.backgroundOpacity(), o.textBackgroundOpacity().get(), 0, 1);
		percent("textOpacity", a.textOpacity(), o.chatOpacity().get() * 0.9 + 0.1, 0.1, 1);
		percent("scale", a.scale(), o.chatScale().get(), 0.3, 2);
		percent("lineSpacing", a.lineSpacing(), o.chatLineSpacing().get(), 0, 1);
		footer(button("gui.back", this::onClose));
	}

	/** One appearance value; null follows Minecraft's own chat setting. */
	private void percent(String key, @Nullable Double own, double vanilla, double min, double max) {
		double now = own != null ? own : vanilla;
		card(Component.translatable("solarchattabs.gui.appearance." + key, Math.round(now * 100) + "%"),
				own == null ? Component.translatable("solarchattabs.gui.appearance.vanilla")
						: Component.translatable("solarchattabs.gui.appearance.own", Math.round(vanilla * 100) + "%"),
				button("solarchattabs.gui.less", () -> step(key, Math.max(min, now - 0.1))).enabled(now > min + 0.001),
				button("solarchattabs.gui.more", () -> step(key, Math.min(max, now + 0.1))).enabled(now < max - 0.001),
				button("solarchattabs.gui.reset", () -> apply(new ConfigEdit.SetAppearance(key, null))).enabled(own != null));
	}

	private void step(String key, double value) {
		apply(new ConfigEdit.SetAppearance(key, Math.round(value * 100) / 100.0));
	}

	/** Shows the update check's result as soon as it's there. */
	@Override
	public void tick() {
		if (shownStatus != Updater.status()) rebuildWidgets();
	}
}
