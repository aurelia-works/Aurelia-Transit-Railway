package org.mtr.aurelia.client.ui;

/** A rectangle in GUI pixels. */
public record Box(int x, int y, int w, int h) {

	public int right() {
		return x + w;
	}

	public int bottom() {
		return y + h;
	}

	public boolean contains(double px, double py) {
		return px >= x && px < x + w && py >= y && py < y + h;
	}

	public Box inset(int by) {
		return new Box(x + by, y + by, Math.max(0, w - 2 * by), Math.max(0, h - 2 * by));
	}

	/** The left {@code width} pixels. */
	public Box left(int width) {
		return new Box(x, y, Math.min(w, width), h);
	}

	/** What is left after the left {@code width} pixels. */
	public Box afterLeft(int width) {
		return new Box(x + Math.min(w, width), y, Math.max(0, w - width), h);
	}

	public Box top(int height) {
		return new Box(x, y, w, Math.min(h, height));
	}

	public Box afterTop(int height) {
		return new Box(x, y + Math.min(h, height), w, Math.max(0, h - height));
	}
}
