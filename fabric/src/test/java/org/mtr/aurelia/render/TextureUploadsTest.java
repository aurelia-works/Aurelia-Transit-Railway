package org.mtr.aurelia.render;

import org.junit.jupiter.api.Test;
import org.mtr.core.servlet.MessageQueue;

import static org.junit.jupiter.api.Assertions.*;

class TextureUploadsTest {

	@Test
	void disconnectDisposesDeferredIncomingAndLateImagesWithoutRegisteringThem() {
		final TextureUploads uploads = new TextureUploads(new MessageQueue<>());
		final FramePacer pacer = new FramePacer(8, () -> 0);
		final int[] registered = new int[10];
		final int[] closed = new int[10];
		for (int i = 0; i < 8; i++) {
			final int image = i;
			uploads.offer(() -> registered[image]++, () -> closed[image]++);
		}
		pacer.frame(0, 60, 0, true);
		uploads.frame(pacer); // Four registered and four now waiting on the render thread.
		uploads.offer(() -> registered[8]++, () -> closed[8]++); // Worker finished before disconnect.
		uploads.retire();
		uploads.offer(() -> registered[9]++, () -> closed[9]++); // Worker finished after disconnect.
		uploads.retire(); // Join replaces the disconnected cache.
		uploads.frame(pacer);

		assertTrue(uploads.isRetired());
		assertArrayEquals(new int[]{1, 1, 1, 1, 0, 0, 0, 0, 0, 0}, registered);
		assertArrayEquals(new int[]{0, 0, 0, 0, 1, 1, 1, 1, 1, 1}, closed);
	}
}
