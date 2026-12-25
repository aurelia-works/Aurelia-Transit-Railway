package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.atr.compat.CompatScreen;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.mod.screen.DeleteConfirmationScreen;

import javax.annotation.Nullable;

/** MTR's "delete this?" question as a small sign: the name, what follows, and the two answers. */
public final class ConfirmDeleteScreen extends CompatScreen {

	private static final int WIDTH = 240;
	private static final int HEIGHT = 92;

	private final Runnable delete;
	private final Text question;
	@Nullable
	private final Screen parent;
	private Box box = new Box(0, 0, 0, 0);

	public ConfirmDeleteScreen(DeleteConfirmationScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.delete.title"));
		delete = mtrScreen.atr$deleteCallback();
		question = Text.translatable("gui.mtr.delete_confirmation", MtrBridge.displayName(mtrScreen.atr$name()));
		this.parent = parent;
	}

	@Override
	protected void init() {
		box = new Box((width - WIDTH) / 2, (height - HEIGHT) / 2, WIDTH, HEIGHT);
		final int w = (WIDTH - 24) / 2;
		setInitialFocus(addDrawableChild(new AureliaButton(new Box(box.x() + 8, box.bottom() - 26, w, 18), Text.translatable("gui.aurelia.edit.delete.keep"), false, this::close)));
		addDrawableChild(new AureliaButton(new Box(box.x() + 16 + w, box.bottom() - 26, w, 18), Text.translatable("gui.aurelia.edit.delete.yes").styled(style -> style.withColor(AureliaPalette.DANGER & 0xFFFFFF)), false, () -> {
			delete.run();
			close();
		}));
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		AureliaChrome.shadow(context, box.x(), box.y(), box.w(), box.h(), 1);
		context.fill(box.x(), box.y(), box.right(), box.bottom(), AureliaPalette.SURFACE);
		context.fill(box.x(), box.y(), box.right(), box.y() + 3, AureliaPalette.DANGER);
		AureliaChrome.frame(context, box.x(), box.y(), box.w(), box.h(), AureliaPalette.OUTLINE);
		final int y = box.y() + 14 + AureliaChrome.wrapped(context, textRenderer, question, box.x() + box.w() / 2, box.y() + 14, box.w() - 16, true, AureliaPalette.TEXT);
		AureliaChrome.wrapped(context, textRenderer, Text.translatable("gui.aurelia.edit.delete.forever"), box.x() + box.w() / 2, Math.min(y + 4, box.bottom() - 40), box.w() - 16, true, AureliaPalette.TEXT_DIM);
		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
