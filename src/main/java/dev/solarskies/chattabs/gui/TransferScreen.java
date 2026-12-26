// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.gui;

import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.config.LayoutFiles;
import dev.solarskies.chattabs.config.LayoutTransfer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

/**
 * Import / Export, from the main settings screen: export everything, or import from the clipboard or a saved file.
 * Importing only adds windows and tabs (fresh ids); nothing existing is changed, so hidden messages are never affected.
 * The player confirms a summary first.
 */
public final class TransferScreen extends BaseScreen {
	private LayoutTransfer.@Nullable Plan lastPlan;

	public TransferScreen(@Nullable Screen parent) {
		super(Component.translatable("solarchattabs.gui.transfer.title"), parent);
	}

	@Override
	protected void build() {
		card(Component.translatable("solarchattabs.gui.transfer.export_all.title"), Component.translatable("solarchattabs.gui.transfer.export_all.desc"),
				button("solarchattabs.gui.transfer.export_all", () -> show(new ExportScreen(this, Component.translatable("solarchattabs.gui.transfer.everything"),
						"layout", "all", () -> LayoutTransfer.exportLayout(ConfigManager.get().config())))));
		card(Component.translatable("solarchattabs.gui.transfer.preset.title"), Component.translatable("solarchattabs.gui.transfer.preset.desc"),
				button("solarchattabs.gui.transfer.preset", () -> importText(LayoutFiles.staffPreset(), "the staff preset")));
		card(Component.translatable("solarchattabs.gui.transfer.import"), Component.translatable("solarchattabs.gui.transfer.import.tooltip"),
				button("solarchattabs.gui.transfer.paste", () -> importText(minecraft.keyboardHandler.getClipboard(), "the clipboard")).primary());
		section(Component.translatable("solarchattabs.gui.transfer.files"), button("solarchattabs.gui.transfer.open_folder", () -> ExportScreen.openFolder(this)));
		List<Path> files = LayoutFiles.list();
		if (files.isEmpty()) card(null, Draw.TEXT, Component.translatable("solarchattabs.gui.transfer.no_files", LayoutFiles.FOLDER), Draw.MUTED);
		for (Path p : files) {
			String name = p.getFileName().toString();
			card(Component.literal(name), null, button("solarchattabs.gui.transfer.import_file", () -> importText(LayoutFiles.read(p), name))
					.tip(Component.translatable("solarchattabs.gui.transfer.file.tooltip", name)));
		}
		footer(button("gui.back", this::onClose));
	}

	/**
	 * Validates an export and, if it's valid, asks for confirmation before adding it. Returns the parse result
	 * (also for automation); nothing changes until the player confirms.
	 */
	public LayoutTransfer.Parsed importText(@Nullable String text, String from) {
		LayoutTransfer.Parsed parsed = LayoutTransfer.parse(text, ConfigManager.get().config());
		lastPlan = parsed.plan();
		if (parsed.error() != null) {
			setStatus("Can't import from " + from + ": " + parsed.error(), true);
			return parsed;
		}
		LayoutTransfer.Plan plan = parsed.plan();
		confirm(Component.translatable("solarchattabs.gui.transfer.confirm.title"), Component.literal(confirmation(plan, from)), () -> apply(plan));
		return parsed;
	}

	static String confirmation(LayoutTransfer.Plan plan, String from) {
		StringBuilder sb = new StringBuilder("Add ").append(what(plan)).append(" from ").append(from).append("? ");
		sb.append("They're added as new; nothing you have now is changed.");
		if (plan.hidingTabs() > 0) {
			sb.append(' ').append(plan.hidingTabs()).append(plan.hidingTabs() == 1 ? " imported tab hides" : " imported tabs hide")
					.append(" matching messages from the main chat.");
		}
		return sb.toString();
	}

	static String what(LayoutTransfer.Plan plan) {
		return plan.windowCount() + (plan.windowCount() == 1 ? " window" : " windows") + " with " + plan.tabCount() + (plan.tabCount() == 1 ? " tab" : " tabs");
	}

	/** Adds the plan's windows and tabs (one atomic change). */
	public void apply(LayoutTransfer.Plan plan) {
		runEdits(List.of(plan.edit()), o -> {
			if (!o.applied()) setStatus("Not imported: " + o.edit().reason(), true);
			else if (o.save() != ConfigManager.SaveOutcome.SAVED) setStatus("Imported " + what(plan) + "; changed in game, not saved: " + o.save(), true);
			else setStatus("Imported " + what(plan), false);
			rebuildWidgets();
		});
	}

	public LayoutTransfer.@Nullable Plan lastPlan() { return lastPlan; }
}
