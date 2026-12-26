// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.gui;

import dev.solarskies.chattabs.config.ConfigEdit;
import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.config.ExtendedConfig;
import dev.solarskies.chattabs.config.Labels;
import dev.solarskies.chattabs.config.LayoutTransfer;
import dev.solarskies.chattabs.core.Router;
import dev.solarskies.chattabs.core.SessionMirror;
import dev.solarskies.chattabs.core.TabState;
import dev.solarskies.chattabs.model.RoutingConfig;
import dev.solarskies.chattabs.model.TabConfig;
import dev.solarskies.chattabs.ui.TabMoves;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One window: enabled state, the selected tab, its tabs (open, move to another window, delete) and deleting the window.
 * Moves made here are config-screen moves: the destination's visibility is judged as if chat were closed.
 * Deletions that would orphan hidden messages are refused by the configuration manager.
 */
public final class WindowScreen extends BaseScreen {
	private final String windowId;
	/** Chosen destination per tab for the Move action. */
	private final Map<String, String> moveTargets = new HashMap<>();

	public WindowScreen(Screen parent, String windowId) {
		super(Component.literal(title(windowId)), parent);
		this.windowId = windowId;
	}

	/** "Window 1: Smoke, Everything"; the internal id only when the window can't be found. */
	static String title(String windowId) {
		ExtendedConfig.Window w = ConfigManager.get().config().window(windowId);
		return w == null ? Labels.window(windowId) : Labels.windowWithTabs(w);
	}

	ExtendedConfig.Window window() {
		return ConfigManager.get().config().window(windowId);
	}

	@Override
	protected String navWindow() { return windowId; }

	@Override
	protected void build() {
		ExtendedConfig.Window w = window();
		footer(button("gui.back", this::onClose));
		if (w == null) {
			setStatus("This window no longer exists", true);
			return;
		}
		section(getTitle());
		card(Component.translatable("solarchattabs.gui.enabled.title"), Component.translatable("solarchattabs.gui.enabled.desc"),
				toggle("solarchattabs.gui.enabled", w.enabled(), () -> apply(new ConfigEdit.SetWindowEnabled(windowId, !w.enabled()))));
		card(Component.translatable("solarchattabs.gui.visible.title"), Component.translatable("solarchattabs.gui.hide.tooltip"),
				new SolarButton.Toggle(Component.translatable("solarchattabs.gui.visible", Component.translatable(w.hidden() ? "gui.no" : "gui.yes")), !w.hidden(),
						() -> apply(new ConfigEdit.SetWindowHidden(windowId, !w.hidden()))));
		ExtendedConfig.Tab shown = w.shownTab();
		if (w.tabs().size() > 1) {
			card(Component.translatable("solarchattabs.gui.selected_tab.title"), Component.translatable("solarchattabs.gui.selected_tab.desc"),
					new SolarButton(Component.literal(shown == null ? "-" : name(shown)), 100, b -> cycleSelected()));
		}

		section(Component.translatable("solarchattabs.gui.tabs"), button("solarchattabs.gui.add_tab", this::addTab).primary());
		if (w.tabs().isEmpty()) card(Component.translatable("solarchattabs.gui.no_tabs.title"), Component.translatable("solarchattabs.gui.no_tabs"));
		List<String> others = new ArrayList<>();
		for (ExtendedConfig.Window o : ConfigManager.get().config().windows()) if (o.id() != null && !o.suspended() && !o.id().equals(windowId)) others.add(o.id());
		for (ExtendedConfig.Tab t : w.tabs()) tabCard(t, others);

		section(Component.translatable("solarchattabs.gui.manage"));
		card(Component.translatable("solarchattabs.gui.transfer.export_window.title"), Component.translatable("solarchattabs.gui.transfer.export_window.desc"),
				button("solarchattabs.gui.transfer.export_window", () -> show(new ExportScreen(this, Component.literal(Labels.window(windowId)), "window",
						Labels.window(windowId), () -> LayoutTransfer.exportWindow(ConfigManager.get().config(), windowId)))));
		card(Component.translatable("solarchattabs.gui.delete_window.title"), Component.translatable("solarchattabs.gui.delete_window.desc"),
				button("solarchattabs.gui.delete_window", () -> {
					// An empty window is deleted directly (after confirmation); a nonempty one needs a move-or-delete choice per tab.
					if (window().tabs().isEmpty()) confirm(Component.translatable("solarchattabs.gui.delete_window"),
							Component.translatable("solarchattabs.gui.delete_window.confirm", Labels.window(windowId)), this::deleteWindow);
					else show(new DeleteWindowScreen(this, windowId));
				}).danger());
	}

	private void tabCard(ExtendedConfig.Tab t, List<String> others) {
		String tabId = t.id();
		if (tabId == null) {
			card(Component.literal(label(t)), Draw.BAD, null, Draw.MUTED);
			return;
		}
		List<AbstractWidget> controls = new ArrayList<>();
		controls.add(button("solarchattabs.gui.edit", () -> show(new TabScreen(this, tabId))).enabled(t.config() != null));
		if (!others.isEmpty()) {
			String target = moveTargets.getOrDefault(tabId, others.get(0));
			controls.add(new SolarButton(Component.literal("-> " + Labels.window(target)), b -> {
				moveTargets.put(tabId, others.get((others.indexOf(target) + 1) % others.size()));
				rebuildWidgets();
			}).enabled(others.size() > 1).tip(Component.translatable("solarchattabs.gui.move_target.tooltip", title(target))));
			controls.add(button("solarchattabs.gui.move", () -> moveTab(tabId, target)));
		}
		controls.add(button("solarchattabs.gui.delete", () -> confirm(
				Component.translatable("solarchattabs.gui.delete_tab"), Component.translatable("solarchattabs.gui.delete_tab.confirm", label(t)),
				() -> runEdits(List.of(new ConfigEdit.DeleteTab(tabId)), o -> { report(o); rebuildWidgets(); }))).danger());
		TabConfig c = t.config();
		boolean bad = isSuspended(t, SessionMirror.get().tab(tabId));
		Component about = c == null || bad ? Component.translatable("solarchattabs.gui.tab.suspended")
				: Component.translatable(c.hideFromMainChat() ? "solarchattabs.gui.tab.summary_hides" : "solarchattabs.gui.tab.summary", c.include().size(), c.exclude().size());
		card(Component.literal(label(t)), bad ? Draw.BAD : Draw.TEXT, about, Draw.MUTED, controls.toArray(AbstractWidget[]::new));
	}

	static String name(ExtendedConfig.Tab t) {
		return t.config() != null ? t.config().name() : String.valueOf(t.id());
	}

	/** Name, id, unread count and error marker; error codes only, never message text. */
	static String label(ExtendedConfig.Tab t) {
		if (t.id() == null) return "(unreadable tab entry)";
		TabState st = SessionMirror.get().tab(t.id());
		StringBuilder sb = new StringBuilder(name(t));
		if (st != null && st.unreadCount() > 0) sb.append(" (").append(st.unreadCount()).append(")");
		if (isSuspended(t, st)) sb.append(" !");
		return sb.toString();
	}

	static boolean isSuspended(ExtendedConfig.Tab t, TabState st) {
		if (t.config() == null) return true;
		for (RoutingConfig.CompiledTab ct : Router.get().config().tabs()) if (ct.id().equals(t.id()) && ct.suspended()) return true;
		return st != null && st.isRuntimeSuspended();
	}

	private void cycleSelected() {
		ExtendedConfig.Window w = window();
		List<ExtendedConfig.Tab> tabs = w.tabs().stream().filter(t -> t.id() != null).toList();
		ExtendedConfig.Tab shown = w.shownTab();
		int k = Math.max(0, tabs.indexOf(shown));
		apply(new ConfigEdit.SelectTab(windowId, tabs.get((k + 1) % tabs.size()).id()));
	}

	private void addTab() {
		ConfigManager m = ConfigManager.get();
		String id = m.unusedId("tab");
		ConfigManager.EditOutcome o = m.edit(new ConfigEdit.AddTab(windowId, id, "New tab"));
		report(o);
		if (o.applied()) show(new TabScreen(this, id));
		else rebuildWidgets();
	}

	private void deleteWindow() {
		runEdits(List.of(new ConfigEdit.DeleteWindow(windowId)), this::afterWindowDeletion);
	}

	/** After the window's deletion was attempted (here or from the per-tab choice screen). */
	void afterWindowDeletion(ConfigManager.EditOutcome o) {
		report(o);
		if (o.applied()) {
			if (parent instanceof BaseScreen b) b.setStatus(Labels.window(windowId) + " deleted", false);
			show(parent);
		} else {
			show(this);
		}
	}

	public String windowId() { return windowId; }

	/** Moves one tab to another window. */
	public ConfigManager.EditOutcome moveTab(String tabId, String destination) {
		ConfigManager.EditOutcome o = TabMoves.moveToWindow(tabId, destination);
		report(o);
		rebuildWidgets();
		return o;
	}
}
