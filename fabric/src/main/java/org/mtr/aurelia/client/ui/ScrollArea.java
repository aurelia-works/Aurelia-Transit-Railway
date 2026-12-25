package org.mtr.aurelia.client.ui;

import net.minecraft.client.gui.DrawContext;

/** The scrolling every Aurelia list shares: an eased offset, a bar that can be dragged, and a fade where there is more. */
final class ScrollArea {

	static final int BAR = 4;
	private static final int FADE = 10;
	private static final double SETTLE_MILLIS = 55;

	private int content;
	private Box view = new Box(0, 0, 0, 0);
	private double target;
	private double shown;
	private long last;
	private boolean barHeld;

	void size(Box view, int content) {
		this.view = view;
		this.content = content;
		target = clamp(target);
		shown = clamp(shown);
	}

	boolean scrolls() {
		return content > view.h();
	}

	private double clamp(double value) {
		return Math.max(0, Math.min(Math.max(0, content - view.h()), value));
	}

	void by(double pixels) {
		target = clamp(target + pixels);
	}

	void toTop() {
		target = 0;
		shown = 0;
	}

	/** Moves just far enough that the content from {@code top} to {@code bottom} shows. */
	void reveal(int top, int bottom) {
		if (top < target) {
			target = clamp(top);
		} else if (bottom > target + view.h()) {
			target = clamp(bottom - view.h());
		}
	}

	/** The offset to draw at now. */
	int offset() {
		final long now = AureliaMotion.now();
		final long passed = Math.min(100, now - last);
		last = now;
		shown += (target - shown) * (1 - Math.exp(-passed / SETTLE_MILLIS));
		if (Math.abs(target - shown) < 0.5) {
			shown = target;
		}
		return (int) Math.round(shown);
	}

	boolean press(double mouseX, double mouseY) {
		barHeld = scrolls() && view.contains(mouseX, mouseY) && mouseX >= view.right() - BAR - 2;
		if (barHeld) {
			drag(mouseY);
		}
		return barHeld;
	}

	boolean drag(double mouseY) {
		if (barHeld) {
			final int bar = barHeight();
			target = clamp((mouseY - view.y() - bar / 2D) / Math.max(1, view.h() - bar) * (content - view.h()));
			shown = target;
		}
		return barHeld;
	}

	void release() {
		barHeld = false;
	}

	private int barHeight() {
		return Math.max(12, view.h() * view.h() / Math.max(1, content));
	}

	/** The bar, and a fade over the edge that has more behind it. {@code face} is the colour under the list. */
	void draw(DrawContext context, int face) {
		if (!scrolls()) {
			return;
		}
		final int right = view.right() - BAR - 2;
		if (shown > 1) {
			context.fillGradient(view.x(), view.y(), right, view.y() + FADE, face, AureliaChrome.fade(face, 0));
		}
		if (shown < content - view.h() - 1) {
			context.fillGradient(view.x(), view.bottom() - FADE, right, view.bottom(), AureliaChrome.fade(face, 0), face);
		}
		final int bar = barHeight();
		final int y = view.y() + (int) ((view.h() - bar) * (shown / Math.max(1, content - view.h())));
		context.fill(view.right() - BAR, view.y(), view.right(), view.bottom(), AureliaPalette.FIELD);
		context.fill(view.right() - BAR, y, view.right(), y + bar, barHeld ? AureliaPalette.TEXT : AureliaPalette.CONTROL_BORDER);
	}
}
