// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.gui;

import dev.solarskies.chattabs.compat.ChatPatchesAdapter;
import dev.solarskies.chattabs.config.ConfigEdit;
import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.config.ConfigStorage;
import dev.solarskies.chattabs.config.ExtendedConfig;
import dev.solarskies.chattabs.config.Labels;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Entry screen of the configuration GUI, opened by the keybind or Mod Menu. Runs the external-edit check
 * when it opens, shows the save state with the reconciliation actions for it, and lists the windows.
 * Every action goes through {@link ConfigManager}; none can bypass the orphan rules (refused while orphan restoration
 * isn't available) or overwrite a hand-edited file without explicit confirmation.
 */
public final class ConfigScreen extends BaseScreen {
	private boolean checked;
	private @Nullable String checkResult;

	public ConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("solarchattabs.gui.title"), parent);
	}

	@Override
	protected void build() {
		ConfigManager m = ConfigManager.get();
		if (!checked) {
			checked = true;
			ConfigManager.SaveOutcome o = m.checkForExternalChanges();
			if (o == ConfigManager.SaveOutcome.APPLIED_EXTERNAL_EDIT) setStatus("solarskies-chat-tabs.json was edited outside the game; the edit is now in use", false);
			else if (o == ConfigManager.SaveOutcome.BLOCKED_UNREADABLE) setStatus("solarskies-chat-tabs.json can't be read right now", true);
			checkResult = o.name();
		}
		switch (m.state()) {
			case DIVERGENCE -> card(Component.translatable("solarchattabs.gui.state.divergence"), Draw.BAD, Component.literal(m.stateDetail()), Draw.MUTED,
					button("solarchattabs.gui.apply_file", () -> confirm(Component.translatable("solarchattabs.gui.apply_file"),
							Component.translatable("solarchattabs.gui.apply_file.confirm"), this::applyFile)),
					button("solarchattabs.gui.overwrite_file", () -> confirm(Component.translatable("solarchattabs.gui.overwrite_file"),
							Component.translatable("solarchattabs.gui.overwrite_file.confirm"), this::overwriteFile)));
			case NO_SAVE -> {
				// The backup is validated before the button is offered; why it can't be used is shown on the button.
				ConfigStorage.BackupInfo bak = m.storage().inspectBackup();
				boolean valid = bak.state() == ConfigStorage.BackupState.VALID;
				card(Component.translatable("solarchattabs.gui.state.no_save"), Draw.GOLD, Component.literal(m.stateDetail()), Draw.MUTED,
						button("solarchattabs.gui.restore_backup", () -> confirm(Component.translatable("solarchattabs.gui.restore_backup"),
								restoreConfirmation(m, bak), this::restoreBackup)).enabled(valid).tip(valid
								? Component.translatable("solarchattabs.gui.restore_backup.tooltip", m.storage().backup().getFileName().toString(), when(bak))
								: Component.literal(m.backupUnusable(bak))),
						button("solarchattabs.gui.replace_file", () -> confirm(Component.translatable("solarchattabs.gui.replace_file"),
								Component.translatable("solarchattabs.gui.replace_file.confirm"), this::replaceFile)));
			}
			case NORMAL -> {}
		}

		// The actual hiding state: the global switch, and whether hiding is paused by a compatibility problem.
		boolean on = m.config().hidingEnabled();
		boolean paused = on && ChatPatchesAdapter.get().isDegraded();
		card(Component.translatable("solarchattabs.gui.hiding.title"),
				Component.translatable(paused ? "solarchattabs.gui.hiding.paused.tooltip" : "solarchattabs.gui.hiding.tooltip"),
				new SolarButton.Toggle(Component.translatable(!on ? "solarchattabs.gui.hiding.off" : paused ? "solarchattabs.gui.hiding.paused" : "solarchattabs.gui.hiding.on"),
						on, () -> apply(new ConfigEdit.SetHidingEnabled(!on))));

		List<ExtendedConfig.Window> windows = m.config().windows();
		section(Component.translatable("solarchattabs.gui.windows"), button("solarchattabs.gui.add_window", this::addWindow).primary());
		if (windows.isEmpty()) card(Component.translatable("solarchattabs.gui.empty.title"), Component.translatable("solarchattabs.gui.empty"));
		for (ExtendedConfig.Window w : windows) {
			String id = w.id();
			if (id == null || w.suspended()) {
				card(Component.literal(label(w)), Draw.BAD, null, Draw.MUTED);
				continue;
			}
			card(Component.literal(label(w)), Component.translatable(!w.enabled() ? "solarchattabs.gui.window.off" : w.hidden() ? "solarchattabs.gui.window.hidden" : "solarchattabs.gui.window.shown"),
					button("solarchattabs.gui.edit", () -> show(new WindowScreen(this, id))),
					button(w.hidden() ? "solarchattabs.gui.show" : "solarchattabs.gui.hide", () -> apply(new ConfigEdit.SetWindowHidden(id, !w.hidden())))
							.tip(Component.translatable("solarchattabs.gui.hide.tooltip")),
					toggle("solarchattabs.gui.enabled", w.enabled(), () -> apply(new ConfigEdit.SetWindowEnabled(id, !w.enabled()))));
		}
		footer(button("gui.done", this::onClose).primary());
	}

	/** "Window 1: Smoke, Everything" (M2: a derived label; the id is in the tooltip). */
	static String label(ExtendedConfig.Window w) {
		if (w.id() == null) return "(unreadable window entry, kept as stored)";
		return Labels.windowWithTabs(w) + (w.suspended() ? " - suspended: " + w.errors() : "");
	}

	private static Component when(ConfigStorage.BackupInfo b) {
		return Component.literal(b.modified() == null ? "unknown time"
				: DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(LocalDateTime.ofInstant(b.modified().toInstant(), ZoneId.systemDefault())));
	}

	private static Component restoreConfirmation(ConfigManager m, ConfigStorage.BackupInfo b) {
		Component kept = m.corruptCopy() != null
				? Component.translatable("solarchattabs.gui.restore_backup.corrupt_kept", m.corruptCopy().getFileName().toString())
				: Component.translatable("solarchattabs.gui.restore_backup.replaced");
		return Component.translatable("solarchattabs.gui.restore_backup.confirm", m.storage().backup().getFileName().toString(), when(b), kept);
	}

	private void addWindow() {
		ConfigManager m = ConfigManager.get();
		String id = m.unusedId("window");
		ConfigManager.EditOutcome o = m.edit(new ConfigEdit.AddWindow(id, 0.05, 0.10, ConfigEdit.DEFAULT_WIDTH, ConfigEdit.DEFAULT_HEIGHT));
		report(o);
		if (o.applied()) show(new WindowScreen(this, id));
		else rebuildWidgets();
	}

	void applyFile() {
		ConfigManager m = ConfigManager.get();
		ConfigManager.OrphanCheck c = m.checkApplyFile();
		if (!c.orphaning()) result(m.applyFile());
		else if (c.refused()) setStatus(c.refusal(), true);
		else confirmOrphans(c, () -> result(m.applyFileRestoringOrphans(c)));
	}
	void overwriteFile() { result(ConfigManager.get().overwriteFile(true)); }
	void restoreBackup() {
		ConfigManager m = ConfigManager.get();
		ConfigManager.OrphanCheck c = m.checkRestoreFromBackup();
		if (!c.orphaning()) result(m.restoreFromBackup(true));
		else if (c.refused()) setStatus(c.refusal(), true);
		else confirmOrphans(c, () -> result(m.restoreFromBackupRestoringOrphans(c)));
	}
	void replaceFile() { result(ConfigManager.get().replaceWithCurrentSettings(true)); }

	private void result(ConfigManager.ActionResult r) {
		setStatus(r.message(), !r.ok());
		rebuildWidgets();
	}

	/** Result of the external-edit check run when the screen opened (for diagnostics and tests). */
	public @Nullable String checkResult() { return checkResult; }
}
