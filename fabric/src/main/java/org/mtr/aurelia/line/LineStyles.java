package org.mtr.aurelia.line;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.PacketByteBuf;
import org.mtr.aurelia.announce.StationName;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The style chosen for each line. A line is every MTR route with the same name, so both directions follow one choice; the
 * key is its English name in lower case ({@link #key}). Kept in its own saved file ({@link LineStylesSync}), not in MTR's
 * route data, so old worlds and MTR itself never see it. A line with no choice follows the player's announcement wording.
 */
public final class LineStyles {

	/** What this client was last sent by the server. */
	private static volatile Map<String, LineStyle> client = Map.of();

	private final Map<String, LineStyle> styles = new HashMap<>();

	/**
	 * The key of the line a route with this MTR name belongs to: its English name in lower case ("Central Line|中央線||1"
	 * and "central line" are the same line). Empty for a route without a name.
	 */
	public static String key(String routeName) {
		final String name = StationName.routeName(routeName).trim();
		return name.isEmpty() ? "" : StationName.of(name).english().trim().toLowerCase(Locale.ROOT);
	}

	public LineStyle get(String line) {
		return styles.get(line);
	}

	/**
	 * @param style null to clear the line's choice
	 * @return whether anything changed
	 */
	public boolean set(String line, LineStyle style) {
		if (line.isEmpty()) {
			return false;
		}
		final LineStyle old = style == null ? styles.remove(line) : styles.put(line, style);
		return old != style;
	}

	public Map<String, LineStyle> all() {
		return Collections.unmodifiableMap(styles);
	}

	public NbtCompound toNbt(NbtCompound nbt) {
		final NbtList list = new NbtList();
		styles.forEach((line, style) -> {
			final NbtCompound entry = new NbtCompound();
			entry.putString("line", line);
			entry.putString("style", style.id);
			list.add(entry);
		});
		nbt.put("lines", list);
		return nbt;
	}

	public static LineStyles fromNbt(NbtCompound nbt) {
		final LineStyles read = new LineStyles();
		final NbtList list = nbt.getList("lines", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < list.size(); i++) {
			final NbtCompound entry = list.getCompound(i);
			final LineStyle style = LineStyle.byId(entry.getString("style"));
			if (style != null) {
				read.set(entry.getString("line"), style);
			}
		}
		return read;
	}

	public void write(PacketByteBuf buf) {
		buf.writeVarInt(styles.size());
		styles.forEach((line, style) -> {
			buf.writeString(line);
			buf.writeVarInt(style.ordinal());
		});
	}

	public static Map<String, LineStyle> read(PacketByteBuf buf) {
		final int count = buf.readVarInt();
		final Map<String, LineStyle> read = new HashMap<>();
		for (int i = 0; i < count; i++) {
			final String line = buf.readString();
			final int style = buf.readVarInt();
			if (style >= 0 && style < LineStyle.values().length) {
				read.put(line, LineStyle.values()[style]);
			}
		}
		return read;
	}

	public static void setClient(Map<String, LineStyle> value) {
		client = Map.copyOf(value);
	}

	/** The style chosen for the line of a route with this MTR name, or null when none is. */
	public static LineStyle client(String routeName) {
		return client.get(key(routeName));
	}
}
