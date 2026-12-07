package org.mtr.aurelia.client.map;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * The small menu a right-click opens on a map view: set home here, add a landmark here (asks its name), or remove the
 * pin under the cursor. A landmark also offers teleporting to it (operators and the single-player host). Each view keeps
 * one; it closes on any click.
 */
public final class PinMenu {

	private static final int ROW = 12;
	private static final int PAD = 4;
	private static final int BACKGROUND = 0xF0101418;
	private static final int BORDER = 0xFF3A4048;
	private static final int HOVER = 0xFF2A3440;
	private static final int SET_HOME = 0;
	private static final int ADD_LANDMARK = 1;
	private static final int REMOVE = 2;
	private static final int TELEPORT = 3;
	private static final Text SET_HOME_TEXT = Text.translatable("gui.aurelia.map.pin.set_home");
	private static final Text ADD_LANDMARK_TEXT = Text.translatable("gui.aurelia.map.pin.add_landmark");

	private final int[] actions = new int[4];
	private final Text[] labels = new Text[4];
	private int count;
	private boolean open;
	private int menuX;
	private int menuY;
	private int menuWidth;
	private int screenWidth;
	private int screenHeight;
	private int bottomInset;
	private int worldX;
	private int worldZ;
	private int pin;

	public boolean isOpen() {
		return open;
	}

	/** Opens at a screen point over the block {@code (worldX, worldZ)}; {@code pin} is what {@link MapPinLayer#hit} found there. */
	public void open(int screenX, int screenY, int worldX, int worldZ, int pin) {
		this.worldX = worldX;
		this.worldZ = worldZ;
		this.pin = pin;
		count = 0;
		add(SET_HOME, SET_HOME_TEXT);
		add(ADD_LANDMARK, ADD_LANDMARK_TEXT);
		final Text pinName = pin == MapPinLayer.HOME ? MapPinLayer.HOME_LABEL
				: pin >= 0 && pin < MapPins.landmarks().size() ? Text.literal(MapPins.landmarks().get(pin).name()) : null;
		if (pinName != null) {
			if (pin != MapPinLayer.HOME && MapPins.canTeleport()) {
				add(TELEPORT, Text.translatable("gui.aurelia.map.pin.teleport", pinName));
			}
			add(REMOVE, Text.translatable("gui.aurelia.map.pin.remove", pinName));
		}
		final TextRenderer text = MinecraftClient.getInstance().textRenderer;
		menuWidth = 0;
		for (int i = 0; i < count; i++) {
			menuWidth = Math.max(menuWidth, text.getWidth(labels[i]) + PAD * 2);
		}
		menuX = screenX;
		menuY = screenY;
		open = true;
	}

	public void close() {
		open = false;
	}

	/** Top of the menu so the rows stay inside the screen and above {@code bottomInset}. */
	public static int clampedTop(int requestedY, int rowCount, int screenHeight, int bottomInset) {
		final int menuHeight = Math.max(0, rowCount) * ROW + 2;
		final int limit = Math.max(0, screenHeight - Math.max(0, bottomInset));
		return Math.max(0, Math.min(requestedY, limit - menuHeight));
	}

	/** Draws the menu inside a screen of this size, moved in from the edges. */
	public void render(DrawContext context, int mouseX, int mouseY, int screenWidth, int screenHeight) {
		render(context, mouseX, mouseY, screenWidth, screenHeight, 0);
	}

	/** {@code bottomInset} is the strip at the bottom the menu must not cover. */
	public void render(DrawContext context, int mouseX, int mouseY, int screenWidth, int screenHeight, int bottomInset) {
		if (!open) {
			return;
		}
		this.screenWidth = screenWidth;
		this.screenHeight = screenHeight;
		this.bottomInset = Math.max(0, bottomInset);
		menuX = Math.max(0, Math.min(menuX, screenWidth - menuWidth));
		menuY = clampedTop(menuY, count, screenHeight, this.bottomInset);
		final TextRenderer text = MinecraftClient.getInstance().textRenderer;
		context.getMatrices().push();
		context.getMatrices().translate(0, 0, 400);
		context.fill(menuX - 1, menuY - 1, menuX + menuWidth + 1, menuY + count * ROW + 1, BORDER);
		context.fill(menuX, menuY, menuX + menuWidth, menuY + count * ROW, BACKGROUND);
		for (int i = 0; i < count; i++) {
			final int rowY = menuY + i * ROW;
			if (mouseX >= menuX && mouseX < menuX + menuWidth && mouseY >= rowY && mouseY < rowY + ROW) {
				context.fill(menuX, rowY, menuX + menuWidth, rowY + ROW, HOVER);
			}
			context.drawTextWithShadow(text, labels[i], menuX + PAD, rowY + 2, 0xFFFFFFFF);
		}
		context.getMatrices().pop();
	}

	/** Handles a click while the menu is open: runs the row under it, then closes. Returns false when the menu was closed already. */
	public boolean click(double mouseX, double mouseY) {
		if (!open) {
			return false;
		}
		if (screenHeight > 0) {
			menuX = Math.max(0, Math.min(menuX, screenWidth - menuWidth));
			menuY = clampedTop(menuY, count, screenHeight, bottomInset);
		}
		open = false;
		if (mouseX < menuX || mouseX >= menuX + menuWidth || mouseY < menuY || mouseY >= menuY + count * ROW) {
			return true;
		}
		switch (actions[(int) (mouseY - menuY) / ROW]) {
			case SET_HOME -> MapPins.setHome(worldX, worldZ);
			case ADD_LANDMARK -> {
				final MinecraftClient client = MinecraftClient.getInstance();
				client.setScreen(new PinNameScreen(client.currentScreen, worldX, worldZ));
			}
			case TELEPORT -> {
				if (pin >= 0 && pin < MapPins.landmarks().size()) {
					MapPins.teleport(MapPins.landmarks().get(pin));
				}
			}
			case REMOVE -> {
				if (pin == MapPinLayer.HOME) {
					MapPins.removeHome();
				} else {
					MapPins.removeLandmark(pin);
				}
			}
			default -> {
			}
		}
		return true;
	}

	private void add(int action, Text label) {
		actions[count] = action;
		labels[count] = label;
		count++;
	}
}
