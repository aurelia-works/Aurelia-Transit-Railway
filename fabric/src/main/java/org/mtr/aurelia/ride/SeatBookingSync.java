package org.mtr.aurelia.ride;

import com.aureliatransit.architecture.block.mtr.MtrFareContract;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.PersistentState;
import org.mtr.atr.compat.Compat;
import org.mtr.aurelia.Operators;
import org.mtr.mod.Init;
import org.mtr.mod.packet.PacketRidePose;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Seat booking on the server ({@link SeatBookings}). The lines that take bookings are saved in the overworld's data folder
 * ({@code atr_seat_booking.dat}, a file of its own so old worlds and MTR never see it) and switched with
 * {@code /atr_seat_booking <true|false> <line name>} by operators and creative players. Bookings arrive from the ticket
 * machine's booking screen, cost {@link #BOOKING_FEE} from the MTR balance and give a paper ticket. Every player is sent the
 * lines and the bookings on join and after each change, so drawn passengers leave booked seats free and seats show
 * "Reserved".
 */
public final class SeatBookingSync {

	public static final Identifier SYNC = new Identifier("mtr", "atr_seat_bookings");
	public static final Identifier BOOK = new Identifier("mtr", "atr_seat_book");
	public static final Identifier RIDE = new Identifier("mtr", "atr_seat_ride");
	/** The booking fee, in MTR balance units, on top of the fare. */
	public static final int BOOKING_FEE = 2;
	/** The ticket's own tag, for telling a seat ticket from paper. */
	public static final String TICKET_TAG = "atr_seat_booking";
	public static final int LABEL_MAX = 48;
	public static final int TRAIN_MAX = 96;
	private static final String FILE = "atr_seat_booking";
	private static final int EXPIRE_TICKS = 200;

	private static SeatBookings active = new SeatBookings();
	private static int ticks;
	/** Players who said they boarded before MTR told the server they ride: their booked seat is freed once it does. Server thread. */
	private static final Map<UUID, Boarding> BOARDING = new HashMap<>();
	private static final long BOARDING_MILLIS = 5000;

	private record Boarding(long vehicleId, long until) {
	}

	private SeatBookingSync() {
	}

	public static void registerServer() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			active = new SeatBookings();
			state(server).lines.forEach(line -> active.set(line, true));
			SeatClaims.reserved = (uuid, vehicleId, car, seat) -> active.reservedAgainst(uuid, vehicleId, car, seat);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			active = new SeatBookings();
			BOARDING.clear();
			SeatClaims.reserved = (uuid, vehicleId, car, seat) -> false;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!BOARDING.isEmpty()) {
				board(server, System.currentTimeMillis());
			}
			if (++ticks >= EXPIRE_TICKS) {
				ticks = 0;
				if (active.expire(System.currentTimeMillis())) {
					sendAll(server);
				}
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
			final UUID holder = handler.getPlayer().getUuid();
			SeatClaims.SERVER.release(holder);
			BOARDING.remove(holder);
			if (active.disconnected(holder)) {
				sendAll(server);
			}
		}));
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
		ServerPlayNetworking.registerGlobalReceiver(BOOK, (server, player, handler, buf, responseSender) -> {
			final long vehicleId = buf.readLong();
			final int car = buf.readVarInt();
			final int seat = buf.readVarInt();
			final String line = buf.readString(TRAIN_MAX);
			final String label = buf.readString(LABEL_MAX);
			final String train = buf.readString(TRAIN_MAX);
			server.execute(() -> book(server, player, vehicleId, car, seat, line, label, train));
		});
		ServerPlayNetworking.registerGlobalReceiver(RIDE, (server, player, handler, buf, responseSender) -> {
			final boolean boarded = buf.readBoolean();
			final long vehicleId = buf.readLong();
			server.execute(() -> ride(server, player, boarded, vehicleId));
		});
	}

	/** Whether any line takes bookings, for the ticket machine's hint. */
	public static boolean anyLine() {
		return !active.lines().isEmpty();
	}

	private static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("atr_seat_booking").requires(Operators::isOperatorOrCreativeSource)
				.then(CommandManager.argument("on", BoolArgumentType.bool())
						.then(CommandManager.argument("line", StringArgumentType.greedyString()).executes(SeatBookingSync::set))));
	}

	private static int set(CommandContext<ServerCommandSource> context) {
		final boolean on = BoolArgumentType.getBool(context, "on");
		final String line = SeatBookings.lineKey(StringArgumentType.getString(context, "line"));
		if (line.isEmpty()) {
			return 0;
		}
		final MinecraftServer server = context.getSource().getServer();
		if (active.set(line, on)) {
			final State state = state(server);
			state.lines.clear();
			state.lines.addAll(active.lines());
			state.markDirty();
			sendAll(server);
		}
		context.getSource().sendFeedback(() -> Text.translatable(on ? "command.aurelia.seat_booking.on" : "command.aurelia.seat_booking.off", line), false);
		return 1;
	}

	private static void book(MinecraftServer server, ServerPlayerEntity player, long vehicleId, int car, int seat, String line, String label, String train) {
		if (!active.on(line)) {
			player.sendMessage(Text.translatable("gui.aurelia.booking.off").formatted(Formatting.RED), false);
			return;
		}
		if (MtrFareContract.feesApply() && MtrFareContract.balance(player.getWorld(), player) < BOOKING_FEE) {
			player.sendMessage(Text.translatable("gui.aurelia.booking.balance", BOOKING_FEE).formatted(Formatting.RED), false);
			return;
		}
		final SeatBookings.Result result = active.book(player.getUuid(), vehicleId, car, seat, line, System.currentTimeMillis());
		if (result != SeatBookings.Result.BOOKED) {
			player.sendMessage(Text.translatable("gui.aurelia.booking." + result.name().toLowerCase(java.util.Locale.ROOT), SeatBookings.PER_PLAYER).formatted(Formatting.RED), false);
			return;
		}
		final int fee = Math.max(0, MtrFareContract.chargeFee(player.getWorld(), player, BOOKING_FEE));
		final ItemStack ticket = new ItemStack(Items.PAPER);
		ticket.setCustomName(Text.literal(label));
		final NbtCompound tag = new NbtCompound();
		tag.putLong("vehicle", vehicleId);
		tag.putInt("car", car);
		tag.putInt("seat", seat);
		tag.putString("train", train);
		ticket.getOrCreateNbt().put(TICKET_TAG, tag);
		player.getInventory().offerOrDrop(ticket);
		player.sendMessage(Text.translatable("gui.aurelia.booking.booked", label, train, fee), false);
		sendAll(server);
	}

	private static void ride(MinecraftServer server, ServerPlayerEntity player, boolean boarded, long vehicleId) {
		final UUID holder = player.getUuid();
		BOARDING.remove(holder);
		if (!boarded) {
			if (active.left(holder, vehicleId)) {
				sendAll(server);
			}
			return;
		}
		final long now = System.currentTimeMillis();
		if (Init.isRiding(holder)) {
			seat(server, holder, vehicleId, now);
		} else {
			BOARDING.put(holder, new Boarding(vehicleId, now + BOARDING_MILLIS));
		}
	}

	private static void board(MinecraftServer server, long now) {
		for (final Map.Entry<UUID, Boarding> entry : List.copyOf(BOARDING.entrySet())) {
			final boolean riding = Init.isRiding(entry.getKey());
			if (riding || now > entry.getValue().until) {
				BOARDING.remove(entry.getKey());
			}
			if (riding) {
				seat(server, entry.getKey(), entry.getValue().vehicleId, now);
			}
		}
	}

	private static void seat(MinecraftServer server, UUID holder, long vehicleId, long now) {
		final List<SeatBookings.Booking> kept = active.boarded(holder, vehicleId, now);
		for (final SeatBookings.Booking booking : kept) {
			// Whoever sits in the booked seat is asked to move: their seat is let go, which stands them up
			final UUID sitter = SeatClaims.SERVER.holder(vehicleId, booking.car(), booking.seat(), now);
			if (sitter == null || sitter.equals(holder)) {
				continue;
			}
			SeatClaims.SERVER.release(sitter);
			final ServerPlayerEntity sitting = server.getPlayerManager().getPlayer(sitter);
			if (sitting != null) {
				Init.REGISTRY.sendPacketToClient(new org.mtr.mapping.holder.ServerPlayerEntity(sitting), new PacketRidePose(sitter, true, vehicleId, booking.car(), SeatClaims.DENIED));
				sitting.sendMessage(Text.translatable("gui.aurelia.booking.move"), false);
			}
		}
		if (!kept.isEmpty()) {
			sendAll(server);
		}
	}

	private static void sendAll(MinecraftServer server) {
		server.getPlayerManager().getPlayerList().forEach(SeatBookingSync::send);
	}

	private static void send(ServerPlayerEntity player) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeVarInt(active.lines().size());
		active.lines().forEach(buf::writeString);
		buf.writeVarInt(active.bookings().size());
		for (final SeatBookings.Booking booking : active.bookings()) {
			buf.writeLong(booking.vehicleId());
			buf.writeVarInt(booking.car());
			buf.writeVarInt(booking.seat());
			buf.writeUuid(booking.holder());
			buf.writeBoolean(booking.aboard());
		}
		ServerPlayNetworking.send(player, SYNC, buf);
	}

	private static State state(MinecraftServer server) {
		return Compat.getOrCreate(server.getOverworld().getPersistentStateManager(), State::read, State::new, FILE);
	}

	private static final class State extends PersistentState {

		private final java.util.Set<String> lines = new java.util.TreeSet<>();

		private static State read(NbtCompound nbt) {
			final State state = new State();
			final NbtList list = nbt.getList("lines", NbtElement.STRING_TYPE);
			for (int i = 0; i < list.size(); i++) {
				state.lines.add(list.getString(i));
			}
			return state;
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt) {
			final NbtList list = new NbtList();
			lines.forEach(line -> list.add(NbtString.of(line)));
			nbt.put("lines", list);
			return nbt;
		}
	}
}
