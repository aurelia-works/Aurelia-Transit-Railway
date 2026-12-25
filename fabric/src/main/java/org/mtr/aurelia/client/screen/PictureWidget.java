package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.KeyCodes;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.OptionList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A drawing with places in it to press: a siding with its train, a floor on a lift's panel. It names its places while it
 * draws, so what is seen and what can be pressed cannot come apart. The arrow keys walk the places, Enter presses one,
 * and a press lights the place for a moment.
 */
abstract class PictureWidget extends ClickableWidget {

	private static final long FLASH_MILLIS = 260;

	private record Place(Box box, @Nullable Text help, @Nullable Runnable press) {
	}

	private List<Place> places = new ArrayList<>();
	private List<Place> drawn = new ArrayList<>();
	private int cursor;
	private int flashed = -1;
	private long flashedAt;
	@Nullable
	private Text help;

	PictureWidget(int height, Text name) {
		super(0, 0, 0, height, name);
	}

	/** Puts the widget in a box of its own, for a screen that does not use an {@link OptionList}. */
	final PictureWidget at(Box box) {
		setX(box.x());
		setY(box.y());
		setWidth(box.w());
		height = box.h();
		return this;
	}

	/** What the place under the pointer or the keyboard says about itself. */
	@Nullable
	final Text help() {
		return help;
	}

	protected static TextRenderer font() {
		return AureliaFont.ui();
	}

	protected static String fitted(Text text, int room) {
		return OptionList.fitted(font(), text.getString(), room);
	}

	/** Draws the picture; every {@link #place} named here can be pressed until the next frame. */
	protected abstract void paint(DrawContext context, int mouseX, int mouseY);

	/** Names a place; true while the pointer is on it or the keyboard has it. */
	protected final boolean place(Box box, int mouseX, int mouseY, @Nullable Text says, @Nullable Runnable press) {
		final int index = drawn.size();
		drawn.add(new Place(box, says, press));
		final boolean over = active && box.contains(mouseX, mouseY);
		final boolean keyed = keyed() && index == cursor;
		if (over || keyed) {
			help = says;
		}
		return (over || keyed) && press != null;
	}

	private boolean keyed() {
		return isFocused() && AureliaUi.keyboardNavigation();
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		drawn = new ArrayList<>();
		help = null;
		paint(context, mouseX, mouseY);
		places = drawn;
		cursor = Math.max(0, Math.min(places.size() - 1, cursor));
		if (keyed() && !places.isEmpty()) {
			final Box box = places.get(cursor).box;
			AureliaChrome.focusRing(context, box.x(), box.y(), box.w(), box.h());
		}
		if (flashed >= 0 && flashed < places.size()) {
			final float left = 1 - AureliaMotion.easeOut(AureliaMotion.progress(flashedAt, FLASH_MILLIS));
			if (left <= 0) {
				flashed = -1;
			} else {
				final Box box = places.get(flashed).box;
				context.fill(box.x(), box.y(), box.right(), box.bottom(), AureliaChrome.fade(AureliaPalette.TEXT, 0.35F * left));
			}
		}
	}

	private void press(int index) {
		final Runnable press = places.get(index).press;
		if (press != null) {
			super.playDownSound(MinecraftClient.getInstance().getSoundManager());
			cursor = index;
			flashed = index;
			flashedAt = AureliaMotion.now();
			press.run();
		}
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		for (int i = places.size() - 1; i >= 0; i--) {
			if (places.get(i).press != null && places.get(i).box.contains(mouseX, mouseY)) {
				press(i);
				return;
			}
		}
	}

	/** Only a place that does something clicks. */
	@Override
	public void playDownSound(net.minecraft.client.sound.SoundManager soundManager) {
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (!active || places.isEmpty()) {
			return false;
		}
		if (KeyCodes.isToggle(keyCode)) {
			press(cursor);
			return true;
		}
		final int way = keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_DOWN ? 1 : keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_UP ? -1 : 0;
		for (int next = cursor + way; way != 0 && next >= 0 && next < places.size(); next += way) {
			if (places.get(next).press != null) {
				cursor = next;
				return true;
			}
		}
		return false;
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		builder.put(NarrationPart.TITLE, help == null ? getMessage() : help);
	}
}
