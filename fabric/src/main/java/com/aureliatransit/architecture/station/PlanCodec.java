package com.aureliatransit.architecture.station;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * A plan's blocks as few bytes, for the preview a player is sent: a station is mostly long rows of one block, so each kind of block
 * is written once and then its rows along the platforms, each from where the last one began. What a block says (its text) is left out.
 */
public final class PlanCodec {

	/** More than any station has; a bigger count is a broken or hostile packet. */
	private static final int MAX_BLOCKS = 2_000_000;
	private static final int MAX_KINDS = 1 << 16;
	private static final int MAX_TEXT = 512;
	/** Further out than any station goes, and as far as the join lookup packs. */
	private static final int MAX_AWAY = 4096;

	private PlanCodec() {
	}

	/** Takes the blocks one by one as they are read. */
	@FunctionalInterface
	public interface Reader {
		/** @param marked whether {@link #encode}'s predicate held for the block */
		void block(PlannedBlock block, boolean marked);
	}

	private record Kind(Role role, String blockId, LocalDir front, String state) {
	}

	private record Entry(PlannedBlock block, boolean marked) {
	}

	/** The blocks in as few bytes as rows allow; {@code marks} is asked once for every block. */
	public static byte[] encode(List<PlannedBlock> blocks, Predicate<PlannedBlock> marks) {
		final Map<Kind, List<Entry>> kinds = new LinkedHashMap<>();
		for (final PlannedBlock block : blocks) {
			kinds.computeIfAbsent(new Kind(block.role(), block.blockId(), block.front(), block.state()), k -> new ArrayList<>()).add(new Entry(block, marks.test(block)));
		}
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		number(out, blocks.size());
		number(out, kinds.size());
		kinds.forEach((kind, entries) -> {
			number(out, kind.role().ordinal());
			number(out, kind.front().ordinal());
			text(out, kind.blockId());
			text(out, kind.state());
			number(out, entries.size());
			entries.sort(Comparator.comparingInt((Entry e) -> e.block().y()).thenComparingInt(e -> e.block().u()).thenComparingInt(e -> e.block().v()));
			int u = 0;
			int y = 0;
			int v = 0;
			for (int from = 0; from < entries.size(); ) {
				final Entry first = entries.get(from);
				int to = from + 1;
				while (to < entries.size() && follows(first, entries.get(to), to - from)) {
					to++;
				}
				number(out, (to - from) << 1 | (first.marked() ? 1 : 0));
				signed(out, first.block().y() - y);
				signed(out, first.block().u() - u);
				signed(out, first.block().v() - v);
				u = first.block().u();
				y = first.block().y();
				v = first.block().v();
				from = to;
			}
		});
		return out.toByteArray();
	}

	private static boolean follows(Entry first, Entry next, int n) {
		return next.block().y() == first.block().y() && next.block().u() == first.block().u() && next.block().v() == first.block().v() + n && next.marked() == first.marked();
	}

	/** Reads what {@link #encode} wrote; throws {@link IllegalArgumentException} for bytes it never would have written. */
	public static void decode(byte[] bytes, Reader reader) {
		final Input in = new Input(bytes);
		final int blocks = in.number(MAX_BLOCKS);
		final int kinds = in.number(MAX_KINDS);
		int seen = 0;
		for (int kind = 0; kind < kinds; kind++) {
			final Role role = Role.values()[in.number(Role.values().length - 1)];
			final LocalDir front = LocalDir.values()[in.number(LocalDir.values().length - 1)];
			final String id = in.text();
			final String state = in.text();
			int left = in.number(blocks - seen);
			seen += left;
			int u = 0;
			int y = 0;
			int v = 0;
			while (left > 0) {
				final int run = in.number(left << 1 | 1);
				final int length = run >> 1;
				if (length < 1) {
					throw new IllegalArgumentException("an empty row");
				}
				y += in.signed();
				u += in.signed();
				v += in.signed();
				if (Math.abs(u) >= MAX_AWAY || Math.abs(y) >= MAX_AWAY || Math.abs(v) >= MAX_AWAY || v + length > MAX_AWAY) {
					throw new IllegalArgumentException("a block too far away");
				}
				for (int n = 0; n < length; n++) {
					reader.block(new PlannedBlock(u, y, v + n, role, id, front, "", state), (run & 1) != 0);
				}
				left -= length;
			}
		}
		if (seen != blocks || in.at != bytes.length) {
			throw new IllegalArgumentException("not a plan");
		}
	}

	private static void number(ByteArrayOutputStream out, int value) {
		int left = value;
		while ((left & ~127) != 0) {
			out.write(left & 127 | 128);
			left >>>= 7;
		}
		out.write(left);
	}

	private static void signed(ByteArrayOutputStream out, int value) {
		number(out, value << 1 ^ value >> 31);
	}

	private static void text(ByteArrayOutputStream out, String text) {
		final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		if (bytes.length > MAX_TEXT) {
			throw new IllegalArgumentException("too long: " + text);
		}
		number(out, bytes.length);
		out.writeBytes(bytes);
	}

	private static final class Input {

		private final byte[] bytes;
		private int at;

		private Input(byte[] bytes) {
			this.bytes = bytes;
		}

		private int raw() {
			int value = 0;
			for (int shift = 0; shift < 35; shift += 7) {
				if (at >= bytes.length) {
					throw new IllegalArgumentException("cut short");
				}
				final byte part = bytes[at++];
				value |= (part & 127) << shift;
				if (part >= 0) {
					return value;
				}
			}
			throw new IllegalArgumentException("not a number");
		}

		private int number(int max) {
			final int value = raw();
			if (value < 0 || value > max) {
				throw new IllegalArgumentException(value + " is over " + max);
			}
			return value;
		}

		private int signed() {
			final int value = raw();
			return value >>> 1 ^ -(value & 1);
		}

		private String text() {
			final int length = number(MAX_TEXT);
			if (at + length > bytes.length) {
				throw new IllegalArgumentException("cut short");
			}
			at += length;
			return new String(bytes, at - length, length, StandardCharsets.UTF_8);
		}
	}
}
