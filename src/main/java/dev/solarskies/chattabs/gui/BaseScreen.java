// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.solarskies.chattabs.SolarChatTabs;
import dev.solarskies.chattabs.config.ConfigEdit;
import dev.solarskies.chattabs.config.ConfigManager;
import dev.solarskies.chattabs.config.ExtendedConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The settings menu's frame, in the style of Solar Slayers: logo and save state on top, windows and tabs in the sidebar,
 * scrolling option cards on the right, and the last action's result with the screen's main buttons at the bottom.
 * Subclasses add their cards in {@link #build()}.
 */
abstract class BaseScreen extends Screen {
	private static final Identifier LOGO = Identifier.fromNamespaceAndPath(SolarChatTabs.MOD_ID, "textures/gui/logo.png");
	private static final int LOGO_W = 59, LOGO_H = 24;
	private static final int HEADER = 32, FOOTER = 28, GAP = 4, PAD = 10, FIELD_PAD = 4;
	private static final String VERSION = "v" + FabricLoader.getInstance().getModContainer(SolarChatTabs.MOD_ID)
			.map(m -> m.getMetadata().getVersion().getFriendlyString().replaceFirst("\\+.*", "")).orElse("?");

	/** A scrolling column: its viewport on screen and its widgets with their positions inside the column. */
	private static final class Pane {
		int x, y, w, h, length;
		double scroll;
		final Map<AbstractWidget, Integer> widgets = new LinkedHashMap<>();

		void bounds(int x, int y, int w, int h) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			length = 0;
			widgets.clear();
		}

		void place() {
			scroll = Math.max(0, Math.min(scroll, length - h));
			widgets.forEach((widget, top) -> widget.setY(y + top - (int) scroll));
		}

		boolean contains(double mx, double my) { return mx >= x && my >= y && mx < x + w && my < y + h; }
	}

	private record Text(FormattedCharSequence line, int x, int y, int color) {}
	private record Box(int y, int h) {}

	/** One entry of a dropdown. */
	protected record Choice(Component label, boolean current, Runnable pick) {}

	protected final @Nullable Screen parent;
	protected Component status = Component.empty();
	private final Pane content = new Pane(), nav = new Pane(), menu = new Pane();
	/** While a dropdown is open, it alone takes input. */
	private boolean menuOpen;
	private final List<Box> cards = new ArrayList<>();
	private final List<Text> texts = new ArrayList<>();
	private int px, py, pw, ph, statusW;

	BaseScreen(Component title, @Nullable Screen parent) {
		super(title);
		this.parent = parent;
	}

	/** Adds this screen's cards and footer. */
	protected abstract void build();

	@Override
	protected final void init() {
		pw = Math.min(560, width - 16);
		ph = Math.min(340, height - 16);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		int side = pw < 400 ? 88 : pw < 500 ? 124 : 148;
		int inner = ph - HEADER - FOOTER;
		nav.bounds(px + 1, py + HEADER + 1, side, inner - 2);
		content.bounds(px + side + 8, py + HEADER + 6, pw - side - 16, inner - 12);
		statusW = pw - 24;
		menuOpen = false;
		menu.widgets.clear();
		cards.clear();
		texts.clear();
		build(); // before the sidebar, so the Tab key reaches the settings first
		buildNav();
		content.place();
		nav.place();
	}

	// ---------------------------------------------------------------- sidebar

	private void buildNav() {
		nav.length = 6;
		navEntry(Component.translatable("solarchattabs.gui.general"), 0, this instanceof ConfigScreen, null, this::root);
		navEntry(Component.translatable("solarchattabs.gui.settings"), 0, this instanceof SettingsScreen, null, () -> new SettingsScreen(root()));
		navEntry(Component.translatable("solarchattabs.gui.transfer"), 0, this instanceof TransferScreen, null, () -> new TransferScreen(root()));
		for (ExtendedConfig.Window w : ConfigManager.get().config().windows()) {
			String id = w.id();
			if (id == null || w.suspended()) continue;
			String label = ConfigScreen.label(w) + (w.hidden() ? " (hidden)" : "");
			navEntry(Component.literal(label), 0, this instanceof WindowScreen && id.equals(navWindow()),
					Component.literal(label + "\nInternal id: " + id), () -> new WindowScreen(root(), id));
			if (!id.equals(navWindow())) continue;
			for (ExtendedConfig.Tab t : w.tabs()) {
				if (t.id() == null || t.config() == null) continue;
				navEntry(Component.literal(WindowScreen.label(t)), 8, t.id().equals(navTab()), null, () -> new TabScreen(new WindowScreen(root(), id), t.id()));
			}
		}
	}

	private void navEntry(Component label, int indent, boolean selected, @Nullable Component tooltip, Supplier<Screen> target) {
		SolarButton.Nav b = new SolarButton.Nav(label, nav.w - 8, indent, selected, () -> { if (!selected) leaveTo(target); });
		if (tooltip != null) b.setTooltip(Tooltip.create(tooltip));
		b.setX(nav.x + 4);
		nav.widgets.put(b, nav.length);
		nav.length += b.getHeight() + 2;
		addWidget(b);
	}

	/** The window (and tab) this screen belongs to, highlighted in the sidebar. */
	protected @Nullable String navWindow() { return null; }
	protected @Nullable String navTab() { return null; }

	/** A sidebar click. */
	protected void leaveTo(Supplier<Screen> target) { show(target.get()); }

	/** The main settings screen this one was opened from. */
	private ConfigScreen root() {
		Screen s = this;
		while (s instanceof BaseScreen b) {
			if (s instanceof ConfigScreen c) return c;
			s = b.parent;
		}
		return new ConfigScreen(null);
	}

	// ---------------------------------------------------------------- content

	/** Usable width inside a card. */
	protected int cardWidth() { return content.w - 2 * PAD; }

	/** A gold heading, with buttons on the right. */
	protected void section(Component heading, AbstractWidget... controls) {
		int right = content.x + content.w;
		int x = right;
		for (int i = controls.length - 1; i >= 0; i--) {
			x -= slot(controls[i]);
			add(controls[i], x, content.length + 1);
			x -= GAP;
		}
		int y = content.length + 5;
		for (FormattedCharSequence line : font.split(heading, x - content.x - 4)) {
			texts.add(new Text(line, content.x + 2, y, Draw.GOLD));
			y += 10;
		}
		content.length = Math.max(content.length + 20, y + 3);
	}

	protected void card(Component title, @Nullable Component text, AbstractWidget... controls) {
		card(title, Draw.TEXT, text, Draw.MUTED, controls);
	}

	/**
	 * An option card: title and description on the left and the controls on the right, or below the text when they don't
	 * fit beside it. Without a title, the controls come first and the text below them.
	 */
	protected void card(@Nullable Component title, int titleColor, @Nullable Component text, int textColor, AbstractWidget... controls) {
		int top = content.length, x = content.x + PAD, y = top + 7;
		int controlsW = -GAP;
		for (AbstractWidget w : controls) controlsW += slot(w) + GAP;
		boolean beside = title != null && controls.length > 0 && cardWidth() - controlsW - PAD >= Math.max(90, cardWidth() * 2 / 5);
		int textW = beside ? cardWidth() - controlsW - PAD : cardWidth();
		if (title == null) y = flow(x, y, controls);
		else {
			for (FormattedCharSequence line : font.split(title, textW)) {
				texts.add(new Text(line, x, y, titleColor));
				y += 10;
			}
			y += 2;
		}
		if (text != null) {
			for (FormattedCharSequence line : font.split(text, textW)) {
				texts.add(new Text(line, x, y, textColor));
				y += 10;
			}
			y += 2;
		}
		if (title != null && !beside && controls.length > 0) y = flow(x, y, controls);
		int h = Math.max(beside ? 28 : 0, y + 4 - top);
		if (beside) {
			int cx = content.x + content.w - PAD - controlsW;
			for (AbstractWidget w : controls) {
				add(w, cx, top + (h - w.getHeight()) / 2);
				cx += slot(w) + GAP;
			}
		}
		cards.add(new Box(top, h));
		content.length = top + h + GAP;
	}

	/** Places controls left to right, wrapping; returns the y below them. */
	private int flow(int left, int y, AbstractWidget... controls) {
		int x = left;
		for (AbstractWidget w : controls) {
			if (x > left && x + slot(w) > left + cardWidth()) {
				x = left;
				y += SolarButton.H + GAP;
			}
			add(w, x, y + (SolarButton.H - w.getHeight()) / 2);
			x += slot(w) + GAP;
		}
		return y + SolarButton.H + 3;
	}

	private static int slot(AbstractWidget w) {
		return w.getWidth() + (w instanceof EditBox ? 2 * FIELD_PAD : 0);
	}

	private void add(AbstractWidget w, int x, int y) {
		w.setX(w instanceof EditBox ? x + FIELD_PAD : x);
		content.widgets.put(w, y);
		addWidget(w);
	}

	/** The fixed buttons at the bottom right. */
	protected void footer(AbstractWidget... buttons) {
		int x = px + pw - 8;
		for (int i = buttons.length - 1; i >= 0; i--) {
			x -= buttons[i].getWidth();
			buttons[i].setPosition(x, py + ph - FOOTER + 6);
			x -= GAP;
		}
		for (AbstractWidget b : buttons) addRenderableWidget(b);
		statusW = x - px - 14;
	}

	protected static SolarButton button(String key, Runnable press) {
		return new SolarButton(Component.translatable(key), b -> press.run());
	}

	/** A switch whose message is "{@code key}: On/Off". */
	protected static SolarButton toggle(String key, boolean on, Runnable flip) {
		return new SolarButton.Toggle(Component.translatable(key, Component.translatable(on ? "solarchattabs.gui.on" : "solarchattabs.gui.off")), on, flip);
	}

	/** A button that opens a list of choices below it. */
	protected SolarButton dropdown(Component label, List<Choice> choices) {
		return new SolarButton(Component.empty().append(label).append(" \u25BC"), b -> openMenu(b, choices));
	}

	private void openMenu(AbstractWidget anchor, List<Choice> choices) {
		closeMenu();
		int w = anchor.getWidth();
		for (Choice c : choices) w = Math.max(w, font.width(c.label()) + 14);
		w = Math.min(w, Math.min(240, pw - 16));
		int length = 2;
		Map<AbstractWidget, Integer> items = new LinkedHashMap<>();
		for (Choice c : choices) {
			SolarButton.Nav item = new SolarButton.Nav(c.label(), w - 4, 0, c.current(), () -> {
				if (!menuOpen) return; // still focused after it was picked
				closeMenu();
				c.pick().run();
			});
			items.put(item, length);
			length += item.getHeight() + 1;
		}
		length++;
		// Below the button, or above it when there's more room; scrolls if it fits neither way.
		int below = py + ph - 4 - anchor.getBottom(), above = anchor.getY() - py - 4;
		boolean down = length <= below || below >= above;
		int h = Math.min(length, down ? below : above);
		int x = Math.max(px + 4, Math.min(anchor.getX(), px + pw - 8 - w));
		menu.bounds(x, down ? anchor.getBottom() + 1 : anchor.getY() - 1 - h, w, h);
		menu.length = length;
		menu.scroll = 0;
		menu.widgets.putAll(items);
		for (AbstractWidget item : items.keySet()) {
			item.setX(x + 2);
			addWidget(item);
		}
		menu.place();
		menuOpen = true;
		setFocused(items.keySet().iterator().next());
	}

	private void closeMenu() {
		if (!menuOpen) return;
		menuOpen = false;
		setFocused(null);
		menu.widgets.keySet().forEach(this::removeWidget);
		menu.widgets.clear();
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return menuOpen ? List.copyOf(menu.widgets.keySet()) : super.children();
	}

	/** A click outside an open dropdown only closes it. */
	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (menuOpen && !menu.contains(e.x(), e.y())) {
			closeMenu();
			return true;
		}
		return super.mouseClicked(e, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (menuOpen && e.key() == InputConstants.KEY_ESCAPE) {
			closeMenu();
			return true;
		}
		return super.keyPressed(e);
	}

	/** A text field; {@code width} includes the panel drawn around it. */
	protected EditBox field(int width, Component narration, int maxLength, String value, Consumer<String> onChange) {
		EditBox box = new EditBox(font, 0, 0, width - 2 * FIELD_PAD, 10, narration);
		box.setBordered(false);
		box.setTextColor(Draw.TEXT);
		box.setMaxLength(maxLength);
		box.setValue(value);
		box.setResponder(onChange);
		return box;
	}

	/** Scrolls until the widget is in view. */
	public void reveal(AbstractWidget w) {
		for (Pane p : List.of(content, nav, menu)) {
			Integer top = p.widgets.get(w);
			if (top == null) continue;
			if (top - p.scroll < 4) p.scroll = top - 4;
			else if (top + w.getHeight() + 4 - p.scroll > p.h) p.scroll = top + w.getHeight() + 4 - p.h;
			p.place();
		}
	}

	private boolean clippedAt(GuiEventListener w, double mx, double my) {
		return content.widgets.containsKey(w) && !content.contains(mx, my) || nav.widgets.containsKey(w) && !nav.contains(mx, my)
				|| menu.widgets.containsKey(w) && !menu.contains(mx, my);
	}

	/** Scrolled-out widgets can't be clicked. */
	@Override
	public Optional<GuiEventListener> getChildAt(double mx, double my) {
		for (GuiEventListener w : children()) if (w.isMouseOver(mx, my) && !clippedAt(w, mx, my)) return Optional.of(w);
		return Optional.empty();
	}

	@Override
	public void setFocused(@Nullable GuiEventListener w) {
		super.setFocused(w);
		if (w instanceof AbstractWidget a) reveal(a);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		for (Pane p : menuOpen ? List.of(menu) : List.of(content, nav)) {
			if (!p.contains(mx, my)) continue;
			p.scroll -= sy * 18;
			p.place();
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	// ---------------------------------------------------------------- actions

	protected void confirm(Component title, Component message, Runnable onYes) {
		show(new SolarConfirm(yes -> {
			show(this); // first, so onYes may open a further confirmation
			if (yes) onYes.run();
		}, title, message));
	}

	/**
	 * Applies {@code edits}; if they would orphan hidden messages, first shows what the restoration does and applies only
	 * on Yes, as one atomic operation. A refusal is shown as is; "No" changes nothing. A confirmation never overrides a
	 * refusal.
	 */
	protected void runEdits(List<ConfigEdit> edits, Consumer<ConfigManager.EditOutcome> after) {
		ConfigManager m = ConfigManager.get();
		ConfigManager.OrphanCheck c = m.checkEdits(edits);
		if (!c.orphaning()) {
			after.accept(m.editAll(edits));
			return;
		}
		if (c.refused()) {
			setStatus(c.refusal(), true);
			return;
		}
		confirmOrphans(c, () -> after.accept(m.editAllRestoringOrphans(edits, c)));
	}

	/** Restored and pruned counts; "No" changes nothing. */
	protected void confirmOrphans(ConfigManager.OrphanCheck c, Runnable onYes) {
		show(new SolarConfirm(yes -> {
			show(this);
			if (yes) onYes.run();
			else setStatus("Nothing was changed", false);
		}, Component.translatable("solarchattabs.gui.orphans.title"),
				Component.translatable(c.pruned() > 0 ? "solarchattabs.gui.orphans.message_pruned" : "solarchattabs.gui.orphans.message",
						c.restored(), c.tabNames(), c.pruned())));
	}

	/** Applies one change and shows the result. */
	protected void apply(ConfigEdit e) {
		report(ConfigManager.get().edit(e));
		rebuildWidgets();
	}

	protected void report(ConfigManager.EditOutcome o) {
		if (!o.applied()) setStatus(String.valueOf(o.edit().reason()), true);
		else if (o.save() == null || o.save() == ConfigManager.SaveOutcome.SAVED || o.save() == ConfigManager.SaveOutcome.NOTHING_TO_SAVE) setStatus("Saved", false);
		else setStatus("Changed in game, not saved: " + o.save(), true);
	}

	/** Opens another screen (the one place that knows how this Minecraft version switches screens). */
	protected void show(@Nullable Screen next) {
		minecraft.gui.setScreen(next);
	}

	protected void setStatus(String text, boolean error) {
		status = Component.literal(text).withColor(error ? Draw.BAD : Draw.GOOD);
	}

	public Component status() { return status; }

	@Override
	public void onClose() {
		show(parent);
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		int mx = menuOpen ? -1 : mouseX, my = menuOpen ? -1 : mouseY; // nothing under an open dropdown reacts to the mouse
		int right = px + pw, bottom = py + ph;
		Draw.panel(g, px, py, right, bottom, Draw.PANEL, Draw.BORDER);
		g.fill(px + 1, py + HEADER, nav.x + nav.w, bottom - FOOTER, Draw.SIDEBAR);
		g.fill(nav.x + nav.w, py + HEADER, nav.x + nav.w + 1, bottom - FOOTER, Draw.BORDER);
		g.fill(px + 1, py + HEADER - 1, right - 1, py + HEADER, Draw.ACCENT_DIM);
		g.fill(px + 1, bottom - FOOTER, right - 1, bottom - FOOTER + 1, Draw.BORDER);

		header(g, mx, my);
		pane(g, nav, mx, my, delta);

		g.enableScissor(content.x, content.y, content.x + content.w, content.y + content.h);
		int dy = content.y - (int) content.scroll;
		for (Box c : cards) {
			boolean hover = content.contains(mx, my) && my >= dy + c.y() && my < dy + c.y() + c.h();
			Draw.round(g, content.x, dy + c.y(), content.x + content.w, dy + c.y() + c.h(), hover ? Draw.CARD_HOVER : Draw.CARD);
		}
		for (Text t : texts) g.text(font, t.line(), t.x(), dy + t.y(), t.color(), false);
		g.disableScissor();
		pane(g, content, mx, my, delta);

		footerStatus(g, mx, my);
		super.extractRenderState(g, mx, my, delta); // the footer buttons
		if (!menuOpen) return;
		g.nextStratum();
		Draw.panel(g, menu.x - 1, menu.y - 1, menu.x + menu.w + 1, menu.y + menu.h + 1, Draw.PANEL | 0xFF000000, Draw.ACCENT_DIM);
		pane(g, menu, mouseX, mouseY, delta);
	}

	private void header(GuiGraphicsExtractor g, int mx, int my) {
		g.blit(RenderPipelines.GUI_TEXTURED, LOGO, px + 8, py + 4, 0, 0, LOGO_W, LOGO_H, 256, 104, 256, 104);
		String name = Component.translatable("solarchattabs.gui.name_short").getString();
		int x = px + 8 + LOGO_W + 7;
		g.text(font, name, x, py + 12, Draw.GOLD, true);
		x += font.width(name) + 6;

		ConfigManager.State s = ConfigManager.get().state();
		String key = s == ConfigManager.State.NORMAL ? "normal" : s == ConfigManager.State.NO_SAVE ? "no_save" : "divergence";
		String state = Component.translatable("solarchattabs.gui.state." + (s == ConfigManager.State.NORMAL ? "ok" : "off")).getString();
		int color = s == ConfigManager.State.NORMAL ? Draw.GOOD : s == ConfigManager.State.NO_SAVE ? Draw.GOLD : Draw.BAD;
		int sx = px + pw - 10 - font.width(state);
		g.text(font, state, sx, py + 12, Draw.MUTED, false);
		Draw.round(g, sx - 9, py + 13, sx - 4, py + 18, color);
		if (x + font.width(VERSION) < sx - 14) g.text(font, VERSION, x, py + 12, Draw.FAINT, false);
		if (mx >= sx - 9 && mx < px + pw && my >= py && my < py + HEADER) {
			g.setTooltipForNextFrame(font, Component.translatable("solarchattabs.gui.state." + key), mx, my);
		}
	}

	private void pane(GuiGraphicsExtractor g, Pane p, int mx, int my, float delta) {
		g.enableScissor(p.x, p.y, p.x + p.w, p.y + p.h);
		for (AbstractWidget w : p.widgets.keySet()) {
			if (w.getBottom() < p.y || w.getY() > p.y + p.h) continue;
			if (w instanceof EditBox) Draw.panel(g, w.getX() - FIELD_PAD, w.getY() - 4, w.getRight() + FIELD_PAD, w.getBottom() + 2, Draw.FIELD, w.isFocused() ? Draw.ACCENT : Draw.BORDER);
			w.extractRenderState(g, mx, my, delta);
		}
		g.disableScissor();
		if (p.length <= p.h) return;
		int x = p.x + p.w + (p == content ? 3 : -2);
		int thumb = Math.max(12, p.h * p.h / p.length);
		int y = p.y + (int) ((p.h - thumb) * (p.scroll / (p.length - p.h)));
		Draw.round(g, x, p.y, x + 2, p.y + p.h, Draw.CARD);
		Draw.round(g, x, y, x + 2, y + thumb, Draw.ACCENT_DIM);
	}

	/** The last result, on up to two lines; hovering shows all of a longer one. */
	private void footerStatus(GuiGraphicsExtractor g, int mx, int my) {
		int x = px + 10, top = py + ph - FOOTER;
		List<FormattedCharSequence> lines = font.split(status, Math.max(40, statusW));
		int n = Math.min(2, lines.size());
		for (int i = 0; i < n; i++) g.text(font, lines.get(i), x, top + (n == 1 ? 11 : 6 + i * 10), Draw.TEXT, false);
		if (lines.size() > n && mx >= x && mx < x + statusW && my >= top && my < py + ph) {
			g.setTooltipForNextFrame(font, font.split(status, Math.min(300, width - 40)), mx, my);
		}
	}
}
