package org.mtr.aurelia.client.map;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaFrame;

import javax.annotation.Nullable;

/** Asks the name of a new landmark, then goes back to the map it was opened from. */
public final class PinNameScreen extends AureliaFrame {

	private final TextFieldWidget name = field(Text.translatable("gui.aurelia.map.pin.name_title"), MapPins.MAX_NAME);
	private final int worldX;
	private final int worldZ;
	private AureliaButton add;

	public PinNameScreen(@Nullable Screen parent, int worldX, int worldZ) {
		super(Text.translatable("gui.aurelia.map.pin.name_title"), parent);
		this.worldX = worldX;
		this.worldZ = worldZ;
		// a landmark needs a name: Add stays off while the field is blank
		name.setChangedListener(text -> add.active = !text.isBlank());
	}

	@Override
	protected int maxWidth() {
		return 260;
	}

	@Override
	protected int maxHeight() {
		return 104;
	}

	@Override
	protected Text closeText() {
		return ScreenTexts.CANCEL;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.map.pin.at", worldX, worldZ);
	}

	@Override
	protected void build() {
		name.setX(body.x() + 1);
		name.setY(body.y() + (body.h() - 16) / 2);
		name.setWidth(body.w() - 2);
		addDrawableChild(name);
		setInitialFocus(name);
		add = foot(Text.translatable("gui.aurelia.map.pin.add"), true, this::done);
		add.active = !name.getText().isBlank();
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			done();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	private void done() {
		if (name.getText().isBlank()) {
			return;
		}
		MapPins.addLandmark(name.getText(), worldX, worldZ);
		close();
	}
}
