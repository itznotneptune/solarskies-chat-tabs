// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.gui;

import dev.solarskies.chattabs.config.ConfigEdit;
import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.config.ConfigParser;
import dev.solarskies.chattabs.config.ExtendedConfig;
import dev.solarskies.chattabs.config.Labels;
import dev.solarskies.chattabs.config.LayoutTransfer;
import dev.solarskies.chattabs.filter.FilterSpec;
import dev.solarskies.chattabs.filter.PatternValidator;
import dev.solarskies.chattabs.filter.RegexSupport;
import dev.solarskies.chattabs.model.TabConfig;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

/**
 * One tab: name, enabled / hide-from-main-chat / restore-history / match-all, and its include and exclude filters
 * (Literal or Regex). Rules:
 * <ul>
 * <li>patterns are edited in vanilla {@link EditBox}es limited to 1,024 UTF-16 units (vanilla's own input filtering of
 * {@code §} and control characters applies to typing and pasting; no custom editor);</li>
 * <li>a stored pattern over the limit is never put into a truncating field: it's shown read-only with its error and an
 * explicit Replace action;</li>
 * <li>a stored regex or unknown-mode filter is shown as unsupported and never executed; "Switch to Literal" keeps the
 * pattern exactly and revalidates it;</li>
 * <li>Save validates only new or changed filters: an invalid one blocks the save with an inline error. Untouched invalid
 * filters are written back unchanged. Edits apply to future messages only.</li>
 * </ul>
 */
public final class TabScreen extends BaseScreen {
	/** Editing state of one filter row. {@code originalIndex} is -1 for a row added here. */
	public static final class FilterRow {
		public final String list;
		public final int originalIndex;
		final @Nullable FilterSpec original;
		@Nullable String mode;
		@Nullable String pattern;
		boolean caseSensitive;
		boolean replacing;
		boolean deleted;
		@Nullable String error;
		@Nullable EditBox box;

		FilterRow(String list, int originalIndex, @Nullable FilterSpec original) {
			this.list = list;
			this.originalIndex = originalIndex;
			this.original = original;
			this.mode = original == null ? FilterSpec.LITERAL : original.mode();
			this.pattern = original == null ? "" : original.pattern();
			this.caseSensitive = original != null && original.caseSensitive();
		}

		public boolean isNew() { return originalIndex < 0; }

		public boolean modified() {
			return isNew() || replacing || original == null || !java.util.Objects.equals(original.mode(), mode)
					|| !java.util.Objects.equals(original.pattern(), pattern) || original.caseSensitive() != caseSensitive;
		}

		FilterSpec spec() { return new FilterSpec(mode, pattern, caseSensitive); }

		boolean literal() { return mode == null || FilterSpec.LITERAL.equals(mode); }

		boolean regex() { return FilterSpec.REGEX.equals(mode); }

		/** Editable in a field: Literal or Regex with a stored value that fits, or being replaced. */
		public boolean editable() { return replacing || (literal() || regex()) && pattern != null && pattern.length() <= PatternValidator.MAX_LENGTH && !ConfigParser.MALFORMED_FILTER.equals(mode); }

		public @Nullable String mode() { return mode; }

		public @Nullable EditBox box() { return box; }
		public @Nullable String error() { return error; }
		public @Nullable String pattern() { return pattern; }
	}

	private final String tabId;
	private final List<FilterRow> rows = new ArrayList<>();
	private String name;
	private boolean enabled, hide, restore, matchAll;
	private @Nullable EditBox nameBox;

	public TabScreen(Screen parent, String tabId) {
		super(Component.translatable("solarchattabs.gui.tab", Labels.tab(ConfigManager.get().config(), tabId)), parent);
		this.tabId = tabId;
		TabConfig c = tabConfig();
		if (c != null) {
			name = c.name();
			enabled = c.enabled();
			hide = c.hideFromMainChat();
			restore = c.restoreHistory();
			matchAll = c.matchAll();
			for (int i = 0; i < c.include().size(); i++) rows.add(new FilterRow("include", i, c.include().get(i)));
			for (int i = 0; i < c.exclude().size(); i++) rows.add(new FilterRow("exclude", i, c.exclude().get(i)));
		}
	}

	private @Nullable TabConfig tabConfig() {
		for (ExtendedConfig.Window w : ConfigManager.get().config().windows()) for (ExtendedConfig.Tab t : w.tabs()) if (tabId.equals(t.id())) return t.config();
		return null;
	}

	@Override
	protected @Nullable String navWindow() {
		ExtendedConfig.Window w = ConfigManager.get().config().windowOfTab(tabId);
		return w == null ? null : w.id();
	}

	@Override
	protected String navTab() { return tabId; }

	/** Leaving through the sidebar asks before dropping unsaved changes. */
	@Override
	protected void leaveTo(Supplier<Screen> target) {
		TabConfig c = tabConfig();
		if (c == null || edits(c).isEmpty()) super.leaveTo(target);
		else confirm(Component.translatable("solarchattabs.gui.discard"), Component.translatable("solarchattabs.gui.discard.confirm"), () -> super.leaveTo(target));
	}

	@Override
	protected void build() {
		if (tabConfig() == null) {
			setStatus("This tab no longer exists", true);
			footer(button("gui.back", this::onClose));
			return;
		}
		section(getTitle());
		nameBox = field(130, Component.translatable("solarchattabs.gui.name"), 64, name, v -> name = v);
		card(Component.translatable("solarchattabs.gui.name"), Component.translatable("solarchattabs.gui.name.desc"), nameBox);
		option("enabled", enabled, () -> enabled = !enabled);
		option("hide_main", hide, () -> hide = !hide);
		option("match_all", matchAll, () -> matchAll = !matchAll);
		option("restore", restore, () -> restore = !restore);

		filters("include");
		filters("exclude");

		section(Component.translatable("solarchattabs.gui.manage"));
		// Exports the tab as saved (unsaved edits on this screen aren't included; the text says so).
		card(Component.translatable("solarchattabs.gui.transfer.export_tab.title"), Component.translatable("solarchattabs.gui.transfer.export_tab.tooltip"),
				button("solarchattabs.gui.transfer.export_tab", () -> show(new ExportScreen(this, Component.literal(name), "tab", name,
						() -> LayoutTransfer.exportTab(ConfigManager.get().config(), tabId)))));
		footer(button("gui.cancel", this::onClose), button("solarchattabs.gui.save", this::save).primary());
	}

	private void option(String key, boolean value, Runnable flip) {
		card(Component.translatable("solarchattabs.gui." + key + ".title"), Component.translatable("solarchattabs.gui." + key + ".desc"),
				toggle("solarchattabs.gui." + key, value, () -> { flip.run(); rebuildWidgets(); }));
	}

	/** One list of filters: a heading with its Add button, and a card per filter. */
	private void filters(String list) {
		section(Component.translatable("solarchattabs.gui." + list), button("solarchattabs.gui.add_" + list, () -> addFilter(list)));
		boolean none = true;
		for (FilterRow r : rows) {
			if (r.deleted || !r.list.equals(list)) continue;
			none = false;
			filterCard(r);
		}
		if (none) card(null, Draw.TEXT, Component.translatable("solarchattabs.gui." + list + ".none"), Draw.MUTED);
	}

	private void filterCard(FilterRow r) {
		// The label keeps its compact form; the tooltip (also narrated) says what it means and what a click does.
		SolarButton caseToggle = new SolarButton(Component.literal(r.caseSensitive ? "Aa" : "aa"), 22, b -> toggleCase(r))
				.tip(Component.translatable(r.caseSensitive ? "solarchattabs.gui.case.sensitive" : "solarchattabs.gui.case.insensitive"));
		SolarButton remove = new SolarButton(Component.literal("x"), 18, b -> delete(r)).danger().tip(Component.translatable("solarchattabs.gui.remove_filter"));
		r.box = null;
		if (r.editable()) {
			// Fits by construction: setValue truncates, so over-length values never get here.
			r.box = field(cardWidth() - 22 - 22 - 18 - 12, Component.translatable("solarchattabs.gui.pattern"), PatternValidator.MAX_LENGTH,
					r.pattern == null ? "" : r.pattern, v -> { r.pattern = v; r.error = null; });
			// Literal <-> Regex: the pattern text is kept exactly and revalidated on save.
			SolarButton mode = new SolarButton(Component.literal(r.regex() ? ".*" : "ab"), 22, b -> toggleMode(r))
					.tip(Component.translatable(r.regex() ? "solarchattabs.gui.mode.regex" : "solarchattabs.gui.mode.literal"));
			card(null, Draw.TEXT, r.error == null ? null : Component.literal(r.error), Draw.BAD, r.box, mode, caseToggle, remove);
			return;
		}
		String text;
		if (ConfigParser.MALFORMED_FILTER.equals(r.mode)) text = "Malformed entry (kept as stored)";
		else if (!r.literal() && !r.regex()) text = "Unknown mode \"" + r.mode + "\": " + preview(r.pattern);
		else if (r.pattern == null) text = "No pattern (kept as stored)";
		else text = "Too long (" + r.pattern.length() + " characters), shown read-only";
		SolarButton fix = button(r.literal() || r.regex() ? "solarchattabs.gui.replace" : "solarchattabs.gui.switch_literal", () -> {
			if (r.literal() || r.regex() || ConfigParser.MALFORMED_FILTER.equals(r.mode)) {
				r.replacing = true; // explicit Replace: an empty field; the stored value is only overwritten on a valid save
				if (!r.regex()) r.mode = FilterSpec.LITERAL; // a Regex row stays Regex
				r.pattern = "";
			} else {
				r.mode = FilterSpec.LITERAL; // keep the pattern text exactly, revalidate
			}
			rebuildWidgets();
		});
		card(Component.literal(text), Draw.GOLD, r.error == null ? null : Component.literal(r.error), Draw.BAD, fix, caseToggle, remove);
	}

	/** Validates new and changed filters, then applies every change atomically. Returns whether it saved. */
	public boolean save() {
		TabConfig c = tabConfig();
		if (c == null) return false;
		boolean blocked = false;
		for (FilterRow r : rows) {
			r.error = null;
			if (r.deleted || !r.modified()) continue;
			String err = PatternValidator.validate(r.spec());
			if (err != null) {
				r.error = switch (err) {
					case "empty" -> "Pattern is empty";
					case "too_long" -> "Pattern is longer than 1,024 characters";
					case RegexSupport.INVALID -> "Invalid regex: " + String.valueOf(PatternValidator.regexDetail(r.spec()));
					case RegexSupport.TOO_COMPLEX -> "Regex too complex (over " + RegexSupport.MAX_PROGRAM + " steps); use fewer or smaller {n} repeats";
					case RegexSupport.UNAVAILABLE -> "Regex filters are unavailable (see the log)";
					default -> "Unsupported filter mode";
				};
				blocked = true;
			}
		}
		if (blocked) {
			setStatus("Not saved: fix the filters with a red error", true);
			rebuildWidgets();
			return false;
		}
		List<ConfigEdit> edits = edits(c);
		if (edits.isEmpty()) {
			setStatus("Nothing changed", false);
			return true;
		}
		ConfigManager.EditOutcome o = ConfigManager.get().editAll(edits);
		if (!o.applied()) {
			setStatus(String.valueOf(o.edit().reason()), true);
			rebuildWidgets();
			return false;
		}
		if (parent instanceof BaseScreen b) b.setStatus(o.save() == ConfigManager.SaveOutcome.SAVED ? "Saved" : "Changed in game, not saved: " + o.save(), o.save() != ConfigManager.SaveOutcome.SAVED);
		show(parent);
		return true;
	}

	/** The changes made on this screen, as edits. */
	private List<ConfigEdit> edits(TabConfig c) {
		List<ConfigEdit> edits = new ArrayList<>();
		if (!name.equals(c.name())) edits.add(new ConfigEdit.RenameTab(tabId, name));
		if (enabled != c.enabled()) edits.add(new ConfigEdit.SetTabFlag(tabId, "enabled", enabled));
		if (hide != c.hideFromMainChat()) edits.add(new ConfigEdit.SetTabFlag(tabId, "hideFromMainChat", hide));
		if (restore != c.restoreHistory()) edits.add(new ConfigEdit.SetTabFlag(tabId, "restoreHistory", restore));
		if (matchAll != c.matchAll()) edits.add(new ConfigEdit.SetTabFlag(tabId, "matchAll", matchAll));
		for (FilterRow r : rows) if (!r.isNew() && !r.deleted && r.modified()) edits.add(new ConfigEdit.SetFilter(tabId, r.list, r.originalIndex, r.spec()));
		rows.stream().filter(r -> !r.isNew() && r.deleted).sorted(Comparator.comparingInt((FilterRow r) -> r.originalIndex).reversed())
				.forEach(r -> edits.add(new ConfigEdit.DeleteFilter(tabId, r.list, r.originalIndex)));
		for (FilterRow r : rows) if (r.isNew() && !r.deleted) edits.add(new ConfigEdit.AddFilter(tabId, r.list, r.spec()));
		return edits;
	}

	private static String preview(@Nullable String p) {
		if (p == null) return "";
		return p.length() > 24 ? p.substring(0, 24) + "..." : p;
	}

	public List<FilterRow> rows() { return rows; }
	public @Nullable EditBox nameBox() { return nameBox; }

	/** Automation hooks matching the row buttons. */
	public void replace(FilterRow r) {
		r.replacing = true;
		r.mode = FilterSpec.LITERAL;
		r.pattern = "";
		rebuildWidgets();
	}

	public void switchToLiteral(FilterRow r) {
		r.mode = FilterSpec.LITERAL;
		rebuildWidgets();
	}

	/** Literal <-> Regex, keeping the pattern text exactly. */
	public void toggleMode(FilterRow r) {
		r.mode = r.regex() ? FilterSpec.LITERAL : FilterSpec.REGEX;
		r.error = null;
		rebuildWidgets();
	}

	public void toggleCase(FilterRow r) {
		r.caseSensitive = !r.caseSensitive;
		rebuildWidgets();
	}

	public void delete(FilterRow r) {
		r.deleted = true;
		rebuildWidgets();
	}

	public FilterRow addFilter(String list) {
		FilterRow r = new FilterRow(list, -1, null);
		rows.add(r);
		rebuildWidgets();
		return r;
	}
}
