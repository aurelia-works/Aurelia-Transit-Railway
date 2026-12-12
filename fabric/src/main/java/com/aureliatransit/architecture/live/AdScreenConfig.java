package com.aureliatransit.architecture.live;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.network.PacketByteBuf;

/**
 * What an ad screen shows: its slides in order, the picture size in blocks, seconds per slide and whether it glows.
 * A slide is either {@code upload:<sha256>} (a picture uploaded into the world) or an http(s) link.
 * Everything read from a packet or NBT goes through {@link #sanitized()}.
 */
public record AdScreenConfig(List<String> slides, int width, int height, int seconds, boolean glow) {

	public static final int MAX_SLIDES = 16;
	public static final int MAX_SIZE = 16;
	public static final int MAX_LINK = 512;
	public static final String UPLOAD = "upload:";
	public static final AdScreenConfig DEFAULT = new AdScreenConfig(List.of(), 2, 1, 8, true);

	public AdScreenConfig {
		slides = List.copyOf(slides);
	}

	public AdScreenConfig sanitized() {
		final List<String> kept = new ArrayList<>();
		for (final String slide : slides) {
			if (kept.size() < MAX_SLIDES && validSlide(slide)) {
				kept.add(slide);
			}
		}
		return new AdScreenConfig(kept, clamp(width, 1, MAX_SIZE), clamp(height, 1, MAX_SIZE), clamp(seconds, 2, 300), glow);
	}

	public static boolean validSlide(String slide) {
		if (slide == null) {
			return false;
		}
		if (slide.startsWith(UPLOAD)) {
			return validHash(slide.substring(UPLOAD.length()));
		}
		final String lower = slide.toLowerCase(Locale.ROOT);
		return slide.length() <= MAX_LINK && (lower.startsWith("https://") || lower.startsWith("http://")) && slide.chars().noneMatch(c -> c <= ' ');
	}

	public static boolean validHash(String hash) {
		return hash.length() == 64 && hash.chars().allMatch(c -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'));
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	public void write(PacketByteBuf buf) {
		buf.writeVarInt(slides.size());
		for (final String slide : slides) {
			buf.writeString(slide, MAX_LINK);
		}
		buf.writeVarInt(width);
		buf.writeVarInt(height);
		buf.writeVarInt(seconds);
		buf.writeBoolean(glow);
	}

	public static AdScreenConfig read(PacketByteBuf buf) {
		final int count = Math.min(buf.readVarInt(), MAX_SLIDES);
		final List<String> slides = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			slides.add(buf.readString(MAX_LINK));
		}
		return new AdScreenConfig(slides, buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()).sanitized();
	}

	public void writeNbt(NbtCompound nbt) {
		final NbtList list = new NbtList();
		for (final String slide : slides) {
			list.add(NbtString.of(slide));
		}
		nbt.put("Slides", list);
		nbt.putInt("Width", width);
		nbt.putInt("Height", height);
		nbt.putInt("Seconds", seconds);
		nbt.putBoolean("Glow", glow);
	}

	public static AdScreenConfig readNbt(NbtCompound nbt) {
		if (!nbt.contains("Slides")) {
			return DEFAULT;
		}
		final List<String> slides = new ArrayList<>();
		final NbtList list = nbt.getList("Slides", NbtElement.STRING_TYPE);
		for (int i = 0; i < list.size(); i++) {
			slides.add(list.getString(i));
		}
		return new AdScreenConfig(slides, nbt.getInt("Width"), nbt.getInt("Height"), nbt.getInt("Seconds"), nbt.getBoolean("Glow")).sanitized();
	}
}
