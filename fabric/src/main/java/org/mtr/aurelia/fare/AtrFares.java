package org.mtr.aurelia.fare;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import org.mtr.atr.compat.Compat;
import org.mtr.core.data.Position;
import org.mtr.core.data.Station;
import org.mtr.core.operation.NearbyAreasRequest;
import org.mtr.core.operation.NearbyAreasResponse;
import org.mtr.mod.Init;
import org.mtr.mod.data.TicketSystem;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * ATR's part of MTR's ticket barriers ({@link TicketSystem}): distance fares where stations have no zones, a daily cap,
 * a forgotten tap-out charged to the last station the player rode to, and the price said before paying. The distance is
 * what the player actually rode: an odometer runs while MTR has them riding a vehicle, so walking and teleports don't
 * count. Spending per Minecraft day is saved in {@code atr_fare_day}; the odometer and open journeys are not, so a
 * journey open across a restart pays the base fare.
 */
public final class AtrFares {

	public static final Identifier RULES = new Identifier("mtr", "atr_fare_rules");
	public static final Identifier TAP = new Identifier("mtr", "atr_fare_tap");

	/** A step longer than this in one tick is a teleport or a respawn, not a ride. MTR's fastest trains do about 4. */
	private static final double MAX_STEP = 12;
	private static final int SETTINGS_CHECK_TICKS = 200;
	private static final String FILE = "atr_fare_day";
	private static final String KEY = "gui.aurelia.fare.";

	private static final Map<UUID, Odometer> ODOMETERS = new HashMap<>();
	/** The odometer reading at each open journey's tap-in. */
	private static final Map<UUID, Double> STARTS = new HashMap<>();
	/** Where each player last got off a vehicle at a station. */
	private static final Map<UUID, Stop> LAST_STOPS = new HashMap<>();
	@Nullable
	private static MinecraftServer server;
	private static int ticks;

	private AtrFares() {
	}

	public static void registerServer() {
		FareSettings.init(FabricLoader.getInstance().getConfigDir());
		ServerLifecycleEvents.SERVER_STARTED.register(started -> server = started);
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			ODOMETERS.clear();
			STARTS.clear();
			LAST_STOPS.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> sendRules(handler.getPlayer()));
		// kept across a relog so an open journey's start still lines up; the first step after is not counted.
		// Fires on the connection's network thread; the map belongs to the server thread
		ServerPlayConnectionEvents.DISCONNECT.register((handler, left) -> left.execute(() -> {
			final Odometer odometer = ODOMETERS.get(handler.getPlayer().getUuid());
			if (odometer != null) {
				odometer.placed = false;
			}
		}));
		ServerTickEvents.END_SERVER_TICK.register(AtrFares::tick);
	}

	private static void tick(MinecraftServer ticking) {
		for (final ServerPlayerEntity player : ticking.getPlayerManager().getPlayerList()) {
			ODOMETERS.computeIfAbsent(player.getUuid(), uuid -> new Odometer()).step(player, Init.isRiding(player.getUuid()));
		}
		if (++ticks >= SETTINGS_CHECK_TICKS) {
			ticks = 0;
			if (FareSettings.refresh()) {
				ticking.getPlayerManager().getPlayerList().forEach(AtrFares::sendRules);
			}
		}
	}

	/** MTR says this player got off a vehicle: remember the station there, if any, for a forgotten tap-out. */
	public static void dismounted(ServerPlayerEntity player) {
		final UUID uuid = player.getUuid();
		final double reading = odometer(uuid);
		final World world = player.getWorld();
		final NearbyAreasRequest<Station, ?> nearby = new NearbyAreasRequest<>(new Position((long) Math.floor(player.getX()), (long) Math.floor(player.getY()), (long) Math.floor(player.getZ())), 4);
		Init.sendMessageC2S("nearby_stations", new org.mtr.mapping.holder.MinecraftServer(player.getServer()), new org.mtr.mapping.holder.World(world), nearby,
				(NearbyAreasResponse response) -> {
					if (!response.getStations().isEmpty()) {
						final Station station = response.getStations().get(0);
						LAST_STOPS.put(uuid, new Stop(name(station), new long[]{station.getZone1(), station.getZone2(), station.getZone3()}, reading));
					}
				}, NearbyAreasResponse.class);
	}

	/**
	 * Tapped in at {@code station}. Starts the journey and says the most it can cost. False leaves MTR's own message, as
	 * for zone fares.
	 */
	public static boolean tappedIn(org.mtr.mapping.holder.World world, org.mtr.mapping.holder.PlayerEntity player, Station station, int balance) {
		final PlayerEntity raw = player.data;
		final String stationName = name(station);
		STARTS.put(raw.getUuid(), odometer(raw.getUuid()));
		LAST_STOPS.remove(raw.getUuid());
		final DistanceFare rules = FareSettings.get();
		final boolean byDistance = rules.byDistance(DistanceFare.zonesSet(station.getZone1(), station.getZone2(), station.getZone3()));
		if (raw instanceof ServerPlayerEntity serverPlayer && ServerPlayNetworking.canSend(serverPlayer, TAP)) {
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeLong(station.getId());
			buf.writeBoolean(byDistance);
			buf.writeVarInt(balance);
			ServerPlayNetworking.send(serverPlayer, TAP, buf);
		}
		if (!byDistance) {
			return false;
		}
		final int max = rules.maxJourney();
		raw.sendMessage(max >= 0
				? Text.translatable(KEY + "entered_max", stationName, balance, capLeft(raw, max))
				: Text.translatable(KEY + "entered", stationName, balance), true);
		return true;
	}

	/**
	 * The fare for a journey tapped out at {@code station}, before any concession: by distance ridden where the rules say
	 * so, else MTR's {@code zoneFare}.
	 */
	public static Quote exitQuote(org.mtr.mapping.holder.PlayerEntity player, Station station, long entryZone1, long entryZone2, long entryZone3, long zoneFare) {
		final UUID uuid = player.data.getUuid();
		final Double start = STARTS.remove(uuid);
		final boolean zonesSet = DistanceFare.zonesSet(entryZone1, entryZone2, entryZone3) || DistanceFare.zonesSet(station.getZone1(), station.getZone2(), station.getZone3());
		final DistanceFare rules = FareSettings.get();
		if (!rules.byDistance(zonesSet)) {
			return new Quote(zoneFare, -1);
		}
		final double blocks = start == null ? 0 : Math.max(0, odometer(uuid) - start);
		return new Quote(rules.forBlocks(blocks), blocks);
	}

	/**
	 * The fare for the journey left open by a forgotten tap-out: to the last station the player got off at, by distance
	 * or zone as that journey would have been charged, after the concession and the daily cap. Taken by MTR in place of
	 * its evasion fine.
	 */
	public static long forgottenTapOut(org.mtr.mapping.holder.World world, org.mtr.mapping.holder.PlayerEntity player, long entryZone1, long entryZone2, long entryZone3, boolean concessionary) {
		final PlayerEntity raw = player.data;
		final UUID uuid = raw.getUuid();
		final Double start = STARTS.remove(uuid);
		final Stop stop = LAST_STOPS.remove(uuid);
		final DistanceFare rules = FareSettings.get();
		final long[] entry = {entryZone1, entryZone2, entryZone3};
		final boolean zonesSet = DistanceFare.zonesSet(entryZone1, entryZone2, entryZone3) || stop != null && DistanceFare.zonesSet(stop.zones[0], stop.zones[1], stop.zones[2]);
		final long fare;
		if (rules.byDistance(zonesSet)) {
			fare = rules.forBlocks(start == null || stop == null ? 0 : Math.max(0, stop.odometer - start));
		} else {
			fare = stop == null ? DistanceFare.ZONE_BASE : DistanceFare.forZones(entry, stop.zones);
		}
		final long charged = chargeToday(world, player, concessionary ? (long) Math.ceil(fare / 2F) : fare);
		raw.sendMessage(stop == null
				? Text.translatable(KEY + "forgot", charged).formatted(Formatting.YELLOW)
				: Text.translatable(KEY + "forgot_to", charged, stop.name).formatted(Formatting.YELLOW), false);
		return charged;
	}

	/** What to take for {@code fare} under the daily cap, and records it as spent today. */
	public static long chargeToday(org.mtr.mapping.holder.World world, org.mtr.mapping.holder.PlayerEntity player, long fare) {
		final PlayerEntity raw = player.data;
		final State state = state(raw);
		if (state == null) {
			return fare;
		}
		final long day = day(raw);
		final int charged = FareSettings.get().capped(fare, state.spent(raw.getUuid(), day));
		state.add(raw.getUuid(), day, charged);
		return charged;
	}

	/** Says the fare on tap-out when ATR set it; false leaves MTR's own message. */
	public static boolean tappedOut(org.mtr.mapping.holder.PlayerEntity player, Station station, @Nullable Quote quote, long fare, long charged, int balance) {
		if (quote == null || quote.blocks() < 0 && charged >= fare) {
			return false;
		}
		final String stationName = name(station);
		final PlayerEntity raw = player.data;
		final String km = String.format(java.util.Locale.ROOT, "%.1f", Math.max(0, quote.blocks()) / 1000D);
		if (charged < fare) {
			raw.sendMessage(Text.translatable(KEY + "exited_capped", stationName, charged, balance), true);
		} else {
			raw.sendMessage(Text.translatable(KEY + "exited", stationName, km, charged, balance), true);
		}
		return true;
	}

	/** The fare rules in one chat line, for a ticket machine. Nothing when barriers are free. */
	public static void describe(PlayerEntity player) {
		if (TicketSystem.freePassage()) {
			return;
		}
		FareSettings.refresh();
		final DistanceFare rules = FareSettings.get();
		final Text line = switch (rules.mode()) {
			case ZONES -> Text.translatable(KEY + "rules_zones");
			case DISTANCE -> distanceRules(rules);
			case AUTO -> distanceRules(rules).copy().append(" ").append(Text.translatable(KEY + "rules_auto"));
		};
		player.sendMessage(Text.translatable(KEY + "rules", line, rules.dailyCap() > 0 ? Text.translatable(KEY + "rules_cap", rules.dailyCap(), spentToday(player)) : Text.empty()), false);
	}

	/** {@link #describe} for MTR's own ticket machine. */
	public static void describe(org.mtr.mapping.holder.PlayerEntity player) {
		describe(player.data);
	}

	private static Text distanceRules(DistanceFare rules) {
		return rules.maxJourney() >= 0
				? Text.translatable(KEY + "rules_distance_max", rules.base(), rules.perKm(), rules.maxJourney())
				: Text.translatable(KEY + "rules_distance", rules.base(), rules.perKm());
	}

	/** The most this journey can still take today. */
	private static int capLeft(PlayerEntity player, int max) {
		return FareSettings.get().capped(max, spentToday(player));
	}

	private static long spentToday(PlayerEntity player) {
		final State state = state(player);
		return state == null ? 0 : state.spent(player.getUuid(), day(player));
	}

	private static String name(Station station) {
		return station.getName().replace('|', ' ');
	}

	private static double odometer(UUID uuid) {
		final Odometer odometer = ODOMETERS.get(uuid);
		return odometer == null ? 0 : odometer.total;
	}

	private static long day(PlayerEntity player) {
		final MinecraftServer running = player.getServer();
		final World overworld = running == null ? player.getWorld() : running.getOverworld();
		return Math.floorDiv(overworld.getTimeOfDay(), 24000L);
	}

	public static void sendRules(ServerPlayerEntity player) {
		if (!ServerPlayNetworking.canSend(player, RULES)) {
			return;
		}
		final DistanceFare rules = FareSettings.get();
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeVarInt(rules.mode().ordinal());
		buf.writeVarInt(rules.base());
		buf.writeVarInt(rules.perKm());
		buf.writeVarInt(rules.maxFare());
		buf.writeVarInt(rules.dailyCap());
		buf.writeBoolean(TicketSystem.freePassage());
		ServerPlayNetworking.send(player, RULES, buf);
	}

	@Nullable
	private static State state(PlayerEntity player) {
		final MinecraftServer running = player.getServer() == null ? server : player.getServer();
		return running == null ? null : Compat.getOrCreate(running.getOverworld().getPersistentStateManager(), State::fromNbt, State::new, FILE);
	}

	/** @param blocks distance ridden, or -1 for a zone fare */
	public record Quote(long fare, double blocks) {
	}

	private record Stop(String name, long[] zones, double odometer) {
	}

	private static final class Odometer {

		private double x;
		private double y;
		private double z;
		private boolean placed;
		private double total;

		private void step(PlayerEntity player, boolean riding) {
			if (placed && riding) {
				final double dx = player.getX() - x;
				final double dy = player.getY() - y;
				final double dz = player.getZ() - z;
				final double step = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (step <= MAX_STEP) {
					total += step;
				}
			}
			x = player.getX();
			y = player.getY();
			z = player.getZ();
			placed = true;
		}
	}

	/** What each player paid on their last fare day. Only the current day matters, so one entry per player. */
	private static final class State extends PersistentState {

		private final Map<UUID, long[]> spent = new HashMap<>();

		private long spent(UUID uuid, long day) {
			final long[] entry = spent.get(uuid);
			return entry == null || entry[0] != day ? 0 : entry[1];
		}

		private void add(UUID uuid, long day, long amount) {
			spent.put(uuid, new long[]{day, spent(uuid, day) + Math.max(0, amount)});
			markDirty();
		}

		private static State fromNbt(NbtCompound nbt) {
			final State state = new State();
			final NbtList list = nbt.getList("players", NbtElement.COMPOUND_TYPE);
			for (int i = 0; i < list.size(); i++) {
				final NbtCompound entry = list.getCompound(i);
				if (entry.containsUuid("uuid")) {
					state.spent.put(entry.getUuid("uuid"), new long[]{entry.getLong("day"), entry.getLong("spent")});
				}
			}
			return state;
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt) {
			final NbtList list = new NbtList();
			spent.forEach((uuid, entry) -> {
				final NbtCompound compound = new NbtCompound();
				compound.putUuid("uuid", uuid);
				compound.putLong("day", entry[0]);
				compound.putLong("spent", entry[1]);
				list.add(compound);
			});
			nbt.put("players", list);
			return nbt;
		}
	}
}
