package org.mtr.aurelia.render;

import org.mtr.core.servlet.MessageQueue;

import java.util.ArrayDeque;

/**
 * One dynamic texture cache's handoff. Only the worker calls offer; frame and retire run on the render thread.
 * A generated native image must either reach the texture manager or be closed, including during a disconnect.
 */
public final class TextureUploads {

	private final MessageQueue<Runnable> incoming;
	private final ArrayDeque<Runnable> ready = new ArrayDeque<>();
	private volatile boolean retired;

	public TextureUploads(MessageQueue<Runnable> incoming) {
		this.incoming = incoming;
	}

	public boolean isRetired() {
		return retired;
	}

	public void offer(Runnable registration, Runnable discard) {
		synchronized (this) {
			if (!retired) {
				incoming.put(new Upload(registration, discard));
				return;
			}
		}
		if (discard != null) {
			discard.run();
		}
	}

	public void frame(FramePacer pacer) {
		incoming.process(ready::addLast);
		pacer.upload(ready);
	}

	public void retire() {
		// Closing the gate and publishing an image are mutually exclusive. A producer already generating
		// an image when this happens will discard it itself instead of appending behind the final drain.
		synchronized (this) {
			retired = true;
		}
		incoming.process(ready::addLast);
		while (!ready.isEmpty()) {
			if (ready.removeFirst() instanceof Upload upload && upload.discard != null) {
				upload.discard.run();
			}
		}
	}

	private record Upload(Runnable registration, Runnable discard) implements Runnable {
		@Override
		public void run() {
			registration.run();
		}
	}
}
