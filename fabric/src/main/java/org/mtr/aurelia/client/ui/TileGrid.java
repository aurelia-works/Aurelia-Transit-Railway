package org.mtr.aurelia.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.input.KeyCodes;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Pictures to press, laid left to right and scrolled. The one under the pointer or the arrow keys names itself. */
public final class TileGrid extends ClickableWidget {

	private static final int GAP = 2;
	private static final int HEADING = 15;

	/** Draws one tile's picture inside {@code box}. */
	public interface Painter {
		void draw(DrawContext context, Box box);
	}

	public record Tile(Text name, int width, Painter painter, BooleanSupplier chosen, Runnable press) {

		/** A line of text over the tiles that follow it. */
		public static Tile heading(Text name) {
			return new Tile(name, Integer.MAX_VALUE, (context, box) -> {
				final TextRenderer textRenderer = MinecraftClient.getInstance().textRenderer;
				context.drawText(textRenderer, name, box.x() + 3, box.y() + 4, AureliaPalette.TEXT, false);
				context.fill(box.x() + 8 + textRenderer.getWidth(name), box.y() + 8, box.right() - 2, box.y() + 9, AureliaPalette.LINE);
			}, () -> false, null);
		}

		private boolean isHeading() {
			return press == null;
		}
	}

	private final ScrollArea scroll = new ScrollArea();
	private final List<Tile> tiles = new ArrayList<>();
	private final List<Box> places = new ArrayList<>();
	private final int tileHeight;
	private final int accent;
	private int cursor = -1;
	@Nullable
	private Tile hovered;

	public TileGrid(Box box, int accent, int tileHeight) {
		super(box.x(), box.y(), box.w(), box.h(), Text.empty());
		this.accent = accent;
		this.tileHeight = tileHeight;
	}

	public TileGrid set(List<Tile> list) {
		tiles.clear();
		tiles.addAll(list);
		places.clear();
		final int room = width - ScrollArea.BAR - 2 - GAP;
		int x = GAP;
		int y = GAP;
		for (final Tile tile : tiles) {
			final int w = Math.min(room, tile.width());
			if (x > GAP && (tile.isHeading() || x + w > room + GAP)) {
				x = GAP;
				y += tileHeight + GAP;
			}
			places.add(new Box(x, y, w, tile.isHeading() ? HEADING : tileHeight));
			if (tile.isHeading()) {
				y += HEADING;
			} else {
				x += w + GAP;
			}
		}
		scroll.size(new Box(getX(), getY(), width, height), tiles.isEmpty() ? 0 : x > GAP ? y + tileHeight + GAP : y);
		return this;
	}

	/** The tile under the pointer or the arrow keys, so a screen can show more of it. */
	@Nullable
	public Tile pointed() {
		return hovered;
	}

	/** The name of the tile being looked at, for the screen's help place. */
	@Nullable
	public Text help() {
		return hovered == null ? null : hovered.name();
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(getX(), getY(), getX() + width, getY() + height, AureliaPalette.FIELD);
		final int offset = scroll.offset();
		hovered = null;
		context.enableScissor(getX(), getY(), getX() + width, getY() + height);
		for (int i = 0; i < tiles.size(); i++) {
			final Box place = places.get(i);
			final Box box = new Box(getX() + place.x(), getY() + place.y() - offset, place.w(), place.h());
			if (box.bottom() <= getY() || box.y() >= getY() + height) {
				continue;
			}
			final Tile tile = tiles.get(i);
			if (tile.isHeading()) {
				tile.painter().draw(context, box);
				continue;
			}
			final boolean over = isHovered() && box.contains(mouseX, mouseY);
			final boolean keyed = isFocused() && AureliaUi.keyboardNavigation() && i == cursor;
			context.fill(box.x(), box.y(), box.right(), box.bottom(), over ? AureliaPalette.RAISED : AureliaPalette.SURFACE);
			tile.painter().draw(context, box);
			context.draw();
			if (tile.chosen().getAsBoolean()) {
				AureliaChrome.frame(context, box.x(), box.y(), box.w(), box.h(), accent);
				AureliaChrome.frame(context, box.x() + 1, box.y() + 1, box.w() - 2, box.h() - 2, AureliaPalette.TEXT);
			} else if (over || keyed) {
				AureliaChrome.frame(context, box.x(), box.y(), box.w(), box.h(), keyed ? AureliaPalette.FOCUS : AureliaPalette.CONTROL_BORDER);
			}
			if (over || keyed) {
				hovered = tile;
			}
		}
		scroll.draw(context, AureliaPalette.FIELD);
		context.disableScissor();
		AureliaChrome.frame(context, getX(), getY(), width, height, AureliaPalette.LINE);
	}

	private void press(int index) {
		playDownSound(MinecraftClient.getInstance().getSoundManager());
		cursor = index;
		tiles.get(index).press().run();
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		final Box view = new Box(getX(), getY(), width, height);
		if (!active || !visible || button != 0 || !view.contains(mouseX, mouseY)) {
			return false;
		}
		if (scroll.press(mouseX, mouseY)) {
			return true;
		}
		final double x = mouseX - getX();
		final double y = mouseY - getY() + scroll.offset();
		for (int i = 0; i < places.size(); i++) {
			if (!tiles.get(i).isHeading() && places.get(i).contains(x, y)) {
				press(i);
				break;
			}
		}
		return true;
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		return scroll.drag(mouseY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		scroll.release();
		return false;
	}

	/** Minecraft 1.20.4's wheel turn; nothing calls it on 1.20.1. */
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		return mouseScrolled(mouseX, mouseY, verticalAmount);
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		scroll.by(-amount * (tileHeight + GAP));
		return true;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (tiles.isEmpty()) {
			return false;
		}
		if (cursor >= 0 && cursor < tiles.size() && KeyCodes.isToggle(keyCode)) {
			press(cursor);
			return true;
		}
		final int way = keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_DOWN ? 1 : keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_UP ? -1 : 0;
		if (way == 0) {
			return false;
		}
		int next = cursor + way;
		while (next >= 0 && next < tiles.size() && tiles.get(next).isHeading()) {
			next += way;
		}
		if (next < 0 || next >= tiles.size()) {
			return true;
		}
		cursor = next;
		final Box place = places.get(cursor);
		scroll.reveal(place.y() - GAP, place.bottom() + GAP);
		return true;
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		if (cursor >= 0 && cursor < tiles.size()) {
			builder.put(NarrationPart.TITLE, tiles.get(cursor).name());
		}
	}
}
