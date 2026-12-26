// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.gui;

import dev.solarskies.chattabs.config.ConfigEdit;
import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.config.ExtendedConfig;
import dev.solarskies.chattabs.config.Labels;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Deleting a nonempty window: for each tab the player chooses to move it to another window (Q21/Q25, never
 * orphans) or delete it. Moves and the window's deletion are one change; tabs deleted while holding hidden messages go
 * through the orphan-restoration confirmation as part of that same atomic operation.
 */
public final class DeleteWindowScreen extends BaseScreen {
	private final WindowScreen owner;
	private final String windowId;
	/** Tab id -> destination window id, or null for "delete". */
	private final Map<String, String> choice = new HashMap<>();

	public DeleteWindowScreen(WindowScreen owner, String windowId) {
		super(Component.translatable("solarchattabs.gui.delete_window.choose", Labels.window(windowId)), owner);
		this.owner = owner;
		this.windowId = windowId;
	}

	private List<String> destinations() {
		List<String> out = new ArrayList<>();
		for (ExtendedConfig.Window w : ConfigManager.get().config().windows()) if (w.id() != null && !w.suspended() && !w.id().equals(windowId)) out.add(w.id());
		return out;
	}

	private List<ExtendedConfig.Tab> tabs() {
		ExtendedConfig.Window w = ConfigManager.get().config().window(windowId);
		return w == null ? List.of() : w.tabs().stream().filter(t -> t.id() != null).toList();
	}

	@Override
	protected String navWindow() { return windowId; }

	@Override
	protected void build() {
		List<String> dest = destinations();
		section(getTitle());
		for (ExtendedConfig.Tab t : tabs()) {
			String id = t.id(), current = choice.get(id);
			Component label = current == null ? Component.translatable("solarchattabs.gui.delete") : Component.translatable("solarchattabs.gui.move_to", Labels.window(current));
			List<Choice> choices = new ArrayList<>();
			choices.add(new Choice(Component.translatable("solarchattabs.gui.delete"), current == null, () -> choose(id, null)));
			for (String d : dest) choices.add(new Choice(Component.translatable("solarchattabs.gui.move_to", WindowScreen.title(d)), d.equals(current), () -> choose(id, d)));
			SolarButton pick = dropdown(label, choices);
			card(Component.literal(WindowScreen.label(t)), Component.translatable(current == null ? "solarchattabs.gui.delete_window.deletes" : "solarchattabs.gui.delete_window.moves"),
					current == null ? pick.danger() : pick);
		}
		footer(button("gui.cancel", this::onClose), button("solarchattabs.gui.delete_window", this::deleteNow).danger());
	}

	/** Builds the single change: moves first, then the window's deletion (its remaining tabs with it). */
	List<ConfigEdit> edits() {
		List<ConfigEdit> edits = new ArrayList<>();
		for (ExtendedConfig.Tab t : tabs()) {
			String d = choice.get(t.id());
			if (d != null) edits.add(new ConfigEdit.MoveTab(t.id(), d));
		}
		edits.add(new ConfigEdit.DeleteWindow(windowId));
		return edits;
	}

	private void deleteNow() {
		runEdits(edits(), owner::afterWindowDeletion);
	}

	/** Chooses a destination (or null to delete) for one tab. */
	public void choose(String tabId, String destination) {
		choice.put(tabId, destination);
		rebuildWidgets();
	}
}
