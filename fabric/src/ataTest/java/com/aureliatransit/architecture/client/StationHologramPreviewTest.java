package com.aureliatransit.architecture.client;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.LocalDir;
import com.aureliatransit.architecture.station.PlanCodec;
import com.aureliatransit.architecture.station.PlannedBlock;
import com.aureliatransit.architecture.station.Role;
import com.aureliatransit.architecture.station.world.StationHologram;
import com.aureliatransit.architecture.network.ModPackets;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.C2SPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.fabricmc.fabric.api.resource.ResourceReloadListenerKeys;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.fabric.impl.resource.loader.ResourceManagerHelperImpl;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.resource.ResourceReloader;
import net.minecraft.resource.ResourceType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Client-side hologram packet reassembly and resource-reload rebuilds (F3+T). */
final class StationHologramPreviewTest {

	@AfterEach
	void reset() {
		StationHologramRenderer.clear();
	}

	private static byte[] sampleRaw(int ox, int oy, int oz) {
		final List<PlannedBlock> blocks = new ArrayList<>();
		for (int i = 0; i < 40; i++) {
			blocks.add(new PlannedBlock(i, i % 4, i * 2, Role.WALL, "minecraft:stone", LocalDir.PLUS_V, "", ""));
		}
		final PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
		try {
			buf.writeVarInt(StationHologram.PROTOCOL);
			buf.writeString("minecraft:overworld", 256);
			buf.writeInt(ox);
			buf.writeInt(oy);
			buf.writeInt(oz);
			buf.writeVarInt(Heading.EAST.ordinal());
			buf.writeByteArray(PlanCodec.encode(blocks, block -> false));
			final byte[] bytes = new byte[buf.readableBytes()];
			buf.readBytes(bytes);
			return bytes;
		} finally {
			buf.release();
		}
	}

	private static byte[] deflate(byte[] raw) {
		final Deflater deflater = new Deflater();
		try {
			deflater.setInput(raw);
			deflater.finish();
			final ByteArrayOutputStream out = new ByteArrayOutputStream();
			final byte[] buffer = new byte[1024];
			while (!deflater.finished()) {
				out.write(buffer, 0, deflater.deflate(buffer));
			}
			return out.toByteArray();
		} finally {
			deflater.end();
		}
	}

	@Test
	void splitPlanPacketsReassembleIntoFullHologram() {
		final byte[] raw = sampleRaw(12, 64, -30);
		final byte[] compressed = deflate(raw);
		final int chunk = Math.max(8, compressed.length / 3);
		final List<PacketByteBuf> packets = StationHologram.pack(raw.length, compressed, chunk);
		assertTrue(packets.size() >= 3, "expected plan to split into at least 3 parts, got " + packets.size());

		StationHologramRenderer.Update decoded = null;
		for (int i = 0; i < packets.size(); i++) {
			final PacketByteBuf buf = packets.get(i);
			try {
				decoded = StationHologramRenderer.read(buf);
				if (i < packets.size() - 1) {
					assertNull(decoded, "intermediate part must not emit or clear the hologram");
				}
			} finally {
				buf.release();
			}
		}

		assertNotNull(decoded);
		assertNotNull(decoded.hologram());
		assertEquals("minecraft:overworld", decoded.hologram().dimension());
		assertEquals(12, decoded.hologram().ox());
		assertEquals(64, decoded.hologram().oy());
		assertEquals(-30, decoded.hologram().oz());
		assertEquals(Heading.EAST, decoded.hologram().forward());
		assertEquals(0, decoded.hologram().minY());
		assertEquals(3, decoded.hologram().maxY());
	}

	@Test
	void interruptedTransferIsReplacedCleanlyByNextTransfer() {
		final byte[] raw1 = sampleRaw(1, 2, 3);
		final byte[] comp1 = deflate(raw1);
		final List<PacketByteBuf> first = StationHologram.pack(raw1.length, comp1, Math.max(8, comp1.length / 3));
		try {
			assertNull(StationHologramRenderer.read(first.get(0)));
		} finally {
			first.forEach(PacketByteBuf::release);
		}

		final byte[] raw2 = sampleRaw(99, 70, 42);
		final byte[] comp2 = deflate(raw2);
		final List<PacketByteBuf> second = StationHologram.pack(raw2.length, comp2, Math.max(8, comp2.length / 2));
		StationHologramRenderer.Update decoded = null;
		for (final PacketByteBuf buf : second) {
			try {
				decoded = StationHologramRenderer.read(buf);
			} finally {
				buf.release();
			}
		}

		assertNotNull(decoded);
		assertNotNull(decoded.hologram());
		assertEquals(99, decoded.hologram().ox());
		assertEquals(70, decoded.hologram().oy());
		assertEquals(42, decoded.hologram().oz());
	}

	@Test
	void resourceReloadListenerIsRegisteredByInitAndRebuildsActiveHologram() {
		StationHologramRenderer.init();
		final List<ResourceReloader> reloaders = new ArrayList<>();
		// Seed the vanilla MODELS reloader so ResourceManagerHelperImpl.sort resolves our MODELS dependency and orders us after it.
		reloaders.add(new SimpleSynchronousResourceReloadListener() {
			@Override
			public net.minecraft.util.Identifier getFabricId() {
				return ResourceReloadListenerKeys.MODELS;
			}

			@Override
			public void reload(net.minecraft.resource.ResourceManager manager) {
			}
		});
		final List<ResourceReloader> sorted = ResourceManagerHelperImpl.sort(ResourceType.CLIENT_RESOURCES, reloaders);
		final SimpleSynchronousResourceReloadListener listener = sorted.stream()
				.filter(SimpleSynchronousResourceReloadListener.class::isInstance)
				.map(SimpleSynchronousResourceReloadListener.class::cast)
				.filter(r -> AureliaTransitArchitecture.id("station_hologram").equals(((IdentifiableResourceReloadListener) r).getFabricId()))
				.findFirst()
				.orElse(null);
		assertNotNull(listener, "StationHologramRenderer.init() must register its client resource reload listener");
		assertTrue(sorted.indexOf(listener) > 0, "station_hologram listener must sort after MODELS");
		assertTrue(listener.getFabricDependencies().contains(ResourceReloadListenerKeys.MODELS),
				"reload listener must run after models and the block atlas finish reloading");

		final byte[] raw = sampleRaw(0, 64, 0);
		final byte[] compressed = deflate(raw);
		final List<PacketByteBuf> packets = StationHologram.pack(raw.length, compressed, compressed.length);
		final StationHologramRenderer.Update update;
		try {
			update = StationHologramRenderer.read(packets.get(0));
		} finally {
			packets.forEach(PacketByteBuf::release);
		}
		assertNotNull(update);
		StationHologramRenderer.apply(update);
		assertTrue(StationHologramRenderer.showing());

		final int beforeReload = StationHologramRenderer.generation();
		listener.reload(null);
		assertTrue(StationHologramRenderer.generation() > beforeReload, "resource reload must trigger a mesh rebuild while a hologram is shown");

		StationHologramRenderer.clear();
		assertFalse(StationHologramRenderer.showing());
		final int afterClear = StationHologramRenderer.generation();
		listener.reload(null);
		assertEquals(afterClear, StationHologramRenderer.generation(), "resource reload should do nothing when no hologram is shown");
	}

	@Test
	void particleChoiceIsSentAgainToEveryServerThatTakesIt() throws ReflectiveOperationException {
		StationHologramRenderer.init();
		final List<Object> sentTo = new ArrayList<>();
		final PacketSender sender = (PacketSender) Proxy.newProxyInstance(PacketSender.class.getClassLoader(), new Class<?>[]{PacketSender.class}, (proxy, method, args) -> {
			if (method.getName().equals("sendPacket")) {
				sentTo.add(args[0]);
				assertTrue(ModPackets.STATION_HOLOGRAM_SETTINGS.equals(args[0]) && ((PacketByteBuf) args[1]).readBoolean(), "must say particles on");
			}
			return null;
		});
		final boolean before = HologramSettings.particles();
		try {
			chooseParticles(true);
			C2SPlayChannelEvents.REGISTER.invoker().onChannelRegister(null, sender, null, List.of(AureliaTransitArchitecture.id("something_else")));
			assertTrue(sentTo.isEmpty(), "a server without the mod must get nothing");
			chooseParticles(false);
			C2SPlayChannelEvents.REGISTER.invoker().onChannelRegister(null, sender, null, List.of(ModPackets.STATION_HOLOGRAM_SETTINGS));
			assertTrue(sentTo.isEmpty(), "the server's own default needs no packet");
			chooseParticles(true);
			C2SPlayChannelEvents.REGISTER.invoker().onChannelRegister(null, sender, null, List.of(ModPackets.STATION_HOLOGRAM_SETTINGS));
			assertFalse(sentTo.isEmpty(), "joining a server must send the particle choice again");
		} finally {
			chooseParticles(before);
		}
	}

	/** Sets the choice only; the setter also tells the server, which needs a running game. */
	private static void chooseParticles(boolean on) throws ReflectiveOperationException {
		final Field field = HologramSettings.class.getDeclaredField("particles");
		field.setAccessible(true);
		field.setBoolean(null, on);
	}
}
