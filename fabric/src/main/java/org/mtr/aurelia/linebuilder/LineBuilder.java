package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.earthworks.StationPad;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.LocalFrame;
import com.aureliatransit.architecture.station.PlannedBlock;
import com.aureliatransit.architecture.station.Role;
import com.aureliatransit.architecture.station.SiteProbe;
import com.aureliatransit.architecture.station.SiteSurvey;
import com.aureliatransit.architecture.station.StationPlan;
import com.aureliatransit.architecture.station.SurveyReport;
import com.aureliatransit.architecture.station.WorldOp;
import com.aureliatransit.architecture.station.world.BlockStateResolver;
import com.aureliatransit.architecture.station.world.MtrRailContract;
import com.aureliatransit.architecture.station.world.StationActions;
import com.aureliatransit.architecture.station.world.StationBuildJob;
import com.aureliatransit.architecture.station.world.StationHologram;
import com.aureliatransit.architecture.station.world.StationSessions;
import com.aureliatransit.architecture.station.world.UndoLog;
import com.aureliatransit.architecture.station.world.WorldSiteProbe;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LinePlan.Action;
import org.mtr.aurelia.linebuilder.LinePlan.Refusal;
import org.mtr.aurelia.linebuilder.LinePlanner.Choice;
import org.mtr.aurelia.track.ServerRails;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The line builder on the server: look at a place and see the stop that would stand there with its track, click and it is
 * built, click the next place and the line goes on to it. Everything runs on the server thread; the plan is
 * {@link LinePlanner}'s, the blocks are one station build job with one undo, and MTR's data is {@link LineData}'s.
 */
public final class LineBuilder {

	/** Client to server: the block looked at (or none) and the way the player looks. */
	public static final Identifier LOOK = AureliaTransitArchitecture.id("line_builder_look");
	/** Client to server: build at that block; with the trains the client has. */
	public static final Identifier CLICK = AureliaTransitArchitecture.id("line_builder_click");
	/** Client to server: {@link Command}. */
	public static final Identifier COMMAND = AureliaTransitArchitecture.id("line_builder_command");
	/** Server to client: {@link Said}, then what it says. */
	public static final Identifier VIEW = AureliaTransitArchitecture.id("line_builder_view");

	/** The order is sent; add new ones at the end. */
	public enum Command {
		/** Take back the last click. */
		UNDO,
		/** This line is done; the next click begins another. */
		FINISH,
		/** The tool was put away. */
		AWAY
	}

	/** What a message to the client holds. The order is sent; add new ones at the end. */
	public enum Said {
		/** Nothing to show. */
		NOTHING,
		/** A {@link View}. */
		VIEW,
		/** A line about what was just done. */
		TEXT
	}

	/** How far along a player is, for the hint they get. The order is sent; add new ones at the end. */
	public enum Stage {FIRST_STOP, SECOND_STOP, MORE_STOPS}

	/**
	 * What the client writes over the hologram.
	 *
	 * @param works whether a click builds what is shown
	 */
	public record View(BlockPos anchor, Text title, Text text, Stage stage, boolean works) {

		public void write(PacketByteBuf buf) {
			buf.writeBlockPos(anchor);
			buf.writeText(title);
			buf.writeText(text);
			buf.writeEnumConstant(stage);
			buf.writeBoolean(works);
		}

		public static View read(PacketByteBuf buf) {
			return new View(buf.readBlockPos(), buf.readText(), buf.readText(), buf.readEnumConstant(Stage.class), buf.readBoolean());
		}
	}

	private static final String KEY = "message.aurelia_transit_architecture.line_builder.";
	/** Furthest a player may click, a little more than the client looks. */
	private static final int MAX_CLICK = 200;
	/** A click builds the nearest place that works when it is at most this far from where the player looked. */
	private static final int SNAP = 60;
	/** For another way round one block that is in the way; not spread over ticks. */
	private static final long ROUND_NANOS = 40_000_000;
	/** What all searches together may take of one tick. */
	private static final long TICK_NANOS = 20_000_000;
	/** Enough to look at every place round the click, which takes about 0.2 s on hills. */
	private static final long SEARCH_NANOS = 2_000_000_000L;
	/** Ticks to wait for MTR to find the trains' way. */
	private static final int MAX_WAIT = 1200;
	/** Whether the station generator is warm; null until somebody first holds the tool. */
	@Nullable
	private static CompletableFuture<Void> ready;
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	private static final List<Start> STARTS = new ArrayList<>();
	private static final List<Search> SEARCHES = new ArrayList<>();
	private static final Map<String, StopShape> SHAPES = new LinkedHashMap<>(16, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, StopShape> eldest) {
			return size() > 16;
		}
	};

	private LineBuilder() {
	}

	private static final class Session {
		private Choice choice = Choice.NONE;
		/** A click is being built or taken back. */
		private boolean busy;
		/** The plan on its way for a look at {@code lookedAt}; a newer look waits in {@code next}. */
		private boolean planning;
		@Nullable
		private BlockPos lookedAt;
		@Nullable
		private Heading lookedAlong;
		@Nullable
		private Runnable next;
		/** What the hologram shows, so that the same one is not sent twice. */
		private String shown = "";
		/** Where the player looked for it. */
		@Nullable
		private BlockPos shownFor;
		/** The line's outline took the place of the player's station preview, which comes back when the tool is put away. */
		private boolean covered;
		/** The tool is put away: a plan still on its way is not shown any more. */
		private boolean away;
	}

	/** A line whose trains wait for MTR to find their way. */
	private static final class Start {
		private final ServerWorld world;
		private final long depot;
		private final long before;
		private final Consumer<Boolean> then;
		private int ticks;
		private boolean asked;

		private Start(ServerWorld world, LineData.Changed changed, Consumer<Boolean> then) {
			this.world = world;
			depot = changed.depot();
			before = changed.before();
			this.then = then;
		}
	}

	public static void registerServer() {
		ServerPlayNetworking.registerGlobalReceiver(LOOK, (server, player, handler, buf, response) -> {
			final BlockPos pos = buf.readBoolean() ? buf.readBlockPos() : null;
			final Heading heading = buf.readEnumConstant(Heading.class);
			server.execute(() -> look(player, pos, heading));
		});
		ServerPlayNetworking.registerGlobalReceiver(CLICK, (server, player, handler, buf, response) -> {
			final BlockPos pos = buf.readBlockPos();
			final Heading heading = buf.readEnumConstant(Heading.class);
			final List<LineStarter.Train> trains = LineStarter.readTrains(buf);
			server.execute(() -> click(player, pos, heading, trains));
		});
		ServerPlayNetworking.registerGlobalReceiver(COMMAND, (server, player, handler, buf, response) -> {
			final Command command = buf.readEnumConstant(Command.class);
			server.execute(() -> {
				switch (command) {
					case UNDO -> undo(player);
					case FINISH -> finish(player);
					case AWAY -> putAway(player);
				}
			});
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> SESSIONS.remove(handler.getPlayer().getUuid())));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			if (ready == null) {
				ready = CompletableFuture.runAsync(() -> StopShape.plan(StopShape.Size.HALT, ""));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SESSIONS.clear();
			STARTS.clear();
			SEARCHES.clear();
		});
	}

	private static Session session(ServerPlayerEntity player) {
		return SESSIONS.computeIfAbsent(player.getUuid(), id -> new Session());
	}

	private static MutableText text(String key, Object... values) {
		return Text.translatable(KEY + key, values);
	}

	/** The words for why a place does not work. */
	static MutableText words(Refusal refusal) {
		final String key = "refused." + refusal.reason().name().toLowerCase(Locale.ROOT);
		return refusal.name().isEmpty() ? text(key) : text(key + ".named", refusal.name());
	}

	private static MutableText blocked(SiteGuard.Blocker blocker) {
		return text("refused.blocked", blocker.blockName(), blocker.pos().getX(), blocker.pos().getY(), blocker.pos().getZ());
	}

	private static void tell(ServerPlayerEntity player, Text text) {
		if (ServerPlayNetworking.canSend(player, VIEW)) {
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeEnumConstant(Said.TEXT);
			buf.writeText(text);
			ServerPlayNetworking.send(player, VIEW, buf);
		} else if (!player.isDisconnected()) {
			player.sendMessage(text, true);
		}
	}

	// ---- planning -----------------------------------------------------------------------------------------------------

	private static StopShape shape(StopShape.Size size, String name) {
		return SHAPES.computeIfAbsent(size + "|" + name, key -> StopShape.plan(size, name));
	}

	private record Planned(Network network, LinePlan.Answer answer, @Nullable SiteGuard.Blocker blocker, boolean missing) {
	}

	/** A place looked for over several ticks; {@code slow} runs once when the first was not enough. */
	private static final class Search {
		private final LinePlanner planner;
		private final Network network;
		private final WorldGround ground;
		private final BooleanSupplier gone;
		private final Consumer<Planned> then;
		@Nullable
		private Runnable slow;

		private Search(LinePlanner planner, Network network, WorldGround ground, BooleanSupplier gone, Runnable slow, Consumer<Planned> then) {
			this.planner = planner;
			this.network = network;
			this.ground = ground;
			this.gone = gone;
			this.slow = slow;
			this.then = then;
		}

		/** True when it is over, one way or the other. */
		private boolean step(long nanos) {
			if (gone.getAsBoolean()) {
				then.accept(null);
				return true;
			}
			final LinePlan.Answer answer;
			try {
				answer = planner.step(nanos);
			} catch (RuntimeException e) {
				AureliaTransitArchitecture.LOGGER.error("The line builder could not plan", e);
				then.accept(null);
				return true;
			}
			if (answer == null) {
				if (slow != null) {
					slow.run();
					slow = null;
				}
				return false;
			}
			then.accept(new Planned(network, answer, ground.blocker(), ground.missing()));
			return true;
		}
	}

	/**
	 * Reads the railway, then plans on the server thread, over as many ticks as it takes. A look and a click search the same
	 * way, so that the outline shows what the click builds. {@code then} gets null when MTR could not be read, or once {@code gone}.
	 */
	private static void plan(ServerPlayerEntity player, BlockPos pos, Heading heading, Choice choice, boolean load, BooleanSupplier gone, Runnable slow, Consumer<Planned> then) {
		final ServerWorld world = player.getServerWorld();
		ServerRails.withSimulator(world.getServer(), Init.getWorldId(new org.mtr.mapping.holder.World(world)), simulator -> Network.read(simulator, pos.getX(), pos.getZ()), network -> {
			if (network == null) {
				then.accept(null);
				return;
			}
			final String name = StopNames.next(network.places().stream().map(Network.Place::name).toList());
			final WorldGround ground = new WorldGround(world, load);
			final LinePlanner planner = LinePlanner.start(new LinePlanner.Request(pos.getX(), pos.getZ(), heading, name, choice, network, ground, LineBuilder::shape, SEARCH_NANOS));
			SEARCHES.add(new Search(planner, network, ground, gone, slow, then));
		});
	}

	private static boolean mayBuild(ServerPlayerEntity player, BlockPos pos) {
		return StationActions.allowed(player) && player.getBlockPos().isWithinDistance(pos, MAX_CLICK);
	}

	// ---- looking ------------------------------------------------------------------------------------------------------

	private static void look(ServerPlayerEntity player, @Nullable BlockPos pos, Heading heading) {
		final Session session = session(player);
		if (session.busy) {
			return;
		}
		session.away = false;
		if (pos == null) {
			if (session.planning) {
				// nothing takes its place, and its outline must not come up any more
				session.next = () -> {
				};
			}
			clear(player);
			return;
		}
		if (!mayBuild(player, pos)) {
			return;
		}
		if (ready == null) {
			// the first station a game plans takes seconds; not on the server thread, and shown as soon as it is there
			ready = CompletableFuture.runAsync(() -> StopShape.plan(StopShape.Size.HALT, "")).whenComplete((done, error) -> player.getServer().execute(() -> {
				if (!session.away) {
					look(player, pos, heading);
				}
			}));
		}
		if (!ready.isDone()) {
			return;
		}
		if (session.planning) {
			// the client repeats a look that has not moved
			session.next = pos.equals(session.lookedAt) && heading == session.lookedAlong ? null : () -> look(player, pos, heading);
			return;
		}
		session.planning = true;
		session.lookedAt = pos;
		session.lookedAlong = heading;
		final ServerWorld world = player.getServerWorld();
		plan(player, pos, heading, session.choice, false, () -> session.next != null || session.busy || session.away || player.isDisconnected(), () -> {
			// what stands there for another place is not what a click builds now
			if (!session.shown.isEmpty() && !pos.equals(session.shownFor)) {
				clear(player);
			}
		}, planned -> {
			session.planning = false;
			final Runnable next = session.next;
			session.next = null;
			if (session.busy || session.away || player.isDisconnected() || player.getServerWorld() != world) {
				return;
			}
			if (planned != null) {
				show(player, session, pos, heading, planned);
			}
			if (next != null) {
				next.run();
			}
		});
	}

	private static void show(ServerPlayerEntity player, Session session, BlockPos pos, Heading heading, Planned planned) {
		LinePlan plan = planned.answer.plan();
		final ServerWorld world = player.getServerWorld();
		if (plan == null) {
			clear(player);
			final Text why = planned.answer.refusal().reason() == LinePlan.Reason.BUILT && planned.blocker != null
					? blocked(planned.blocker) : words(planned.answer.refusal());
			view(player, new View(pos.up(4), text("not_here").formatted(Formatting.RED), why, stage(session, planned.network), false));
			return;
		}
		SiteGuard.Blocker blocker = null;
		List<WorldOp> trackOps = List.of();
		if (plan.action() != Action.PICK) {
			final int rail = (int) (plan.source() == null ? middle(plan, pos).getY() + 1 : plan.source().gate().leave().getY());
			final PreviewSite preview = new PreviewSite(world, rail);
			final List<WorldOp> stopOps = plan.stop() != null ? surveyStop(plan.stop(), preview).ops() : List.of();
			final List<WorldOp> allOps = LineBlocks.plan(plan, planned.network, preview, stopOps).ops();
			blocker = SiteGuard.findBlocker(world, allOps, false);
			if (blocker != null) {
				final LinePlan alternative = replanAround(world, pos, heading, session.choice, planned.network, blocker.pos());
				if (alternative != null) {
					plan = alternative;
					final int altRail = (int) (plan.source() == null ? middle(plan, pos).getY() + 1 : plan.source().gate().leave().getY());
					final PreviewSite altPreview = new PreviewSite(world, altRail);
					trackOps = plan.tracks().isEmpty() ? List.of() : LineBlocks.plan(plan, planned.network, altPreview, List.of()).ops();
				} else {
					clear(player);
					view(player, new View(pos.up(4), text("not_here").formatted(Formatting.RED), blocked(blocker), stage(session, planned.network), false));
					return;
				}
			} else if (!plan.tracks().isEmpty()) {
				trackOps = LineBlocks.plan(plan, planned.network, preview, List.of()).ops();
			}
		}
		final boolean builtRefusal = blocker != null || plan.moved() != null && plan.moved().reason() == LinePlan.Reason.BUILT;
		final BlockPos middle = middle(plan, pos);
		final boolean works = !builtRefusal && near(plan, pos);
		final String key = plan.action() + "|" + (plan.stop() == null ? "" : plan.stop().frame() + "|" + plan.stop().shape().size()) + "|" + plan.name() + "|" + plan.tracks();
		if (!key.equals(session.shown)) {
			session.shown = key;
			session.shownFor = pos;
			session.covered = true;
			final LocalFrame frame = plan.stop() != null ? plan.stop().frame() : new LocalFrame(middle.getX(), middle.getY(), middle.getZ(), Heading.NORTH);
			final List<PlannedBlock> blocks = new ArrayList<>();
			if (plan.stop() != null) {
				blocks.addAll(plan.stop().shape().blocks());
			}
			if (!trackOps.isEmpty()) {
				blocks.addAll(LineBlocks.picture(trackOps, frame));
			}
			if (blocks.isEmpty()) {
				StationHologram.clear(player);
			} else {
				StationHologram.show(player, world, frame, blocks);
			}
		}
		final Text title = Text.literal(plan.name()).formatted(works ? Formatting.WHITE : Formatting.GOLD);
		final Text line;
		if (builtRefusal) {
			final SiteGuard.Blocker shownBlocker = blocker != null ? blocker : planned.blocker;
			final MutableText why = (shownBlocker != null ? blocked(shownBlocker) : words(plan.moved())).formatted(Formatting.GOLD);
			line = plan.stop() != null ? why.append(" ").append(nearest(plan, pos)) : why;
		} else {
			line = status(plan, planned.network, pos, works, session.choice);
		}
		view(player, new View(middle.up(16), title, line, plan.action() == Action.START ? Stage.FIRST_STOP : stage(session, planned.network), works));
	}

	@Nullable
	private static LinePlan replanAround(ServerWorld world, BlockPos pos, Heading heading, Choice choice, Network network, BlockPos blocked) {
		final WorldGround base = new WorldGround(world, false);
		final Ground avoiding = new Ground() {
			@Override
			public int top(int x, int z) {
				return base.top(x, z);
			}

			@Override
			public boolean wet(int x, int z) {
				return base.wet(x, z);
			}

			@Override
			public boolean built(int x, int z) {
				return Math.abs(x - blocked.getX()) <= 4 && Math.abs(z - blocked.getZ()) <= 4 || base.built(x, z);
			}
		};
		final String name = StopNames.next(network.places().stream().map(Network.Place::name).toList());
		final LinePlan candidate = LinePlanner.plan(new LinePlanner.Request(pos.getX(), pos.getZ(), heading, name, choice, network, avoiding, LineBuilder::shape, ROUND_NANOS)).plan();
		if (candidate == null || candidate.action() == Action.PICK) {
			return null;
		}
		final int rail = (int) (candidate.source() == null ? middle(candidate, pos).getY() + 1 : candidate.source().gate().leave().getY());
		final PreviewSite preview = new PreviewSite(world, rail);
		final List<WorldOp> stopOps = candidate.stop() != null ? surveyStop(candidate.stop(), preview).ops() : List.of();
		final List<WorldOp> allOps = LineBlocks.plan(candidate, network, preview, stopOps).ops();
		return SiteGuard.findBlocker(world, allOps, false) == null ? candidate : null;
	}

	private static MutableText nearest(LinePlan plan, BlockPos pos) {
		final double dx = plan.stop().area().centerX() - pos.getX();
		final double dz = plan.stop().area().centerZ() - pos.getZ();
		final Heading way = Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Heading.EAST : Heading.WEST : dz > 0 ? Heading.SOUTH : Heading.NORTH;
		return text("nearest", (int) Math.hypot(dx, dz), text("way." + way.name().toLowerCase(Locale.ROOT)));
	}

	private static SurveyReport surveyStop(StopShape.Placed stop, SiteProbe site) {
		final StationPlan stationPlan = stop.shape().stationPlan();
		final LocalFrame frame = stop.frame();
		final SiteSurvey.Survey survey = SiteSurvey.start(stationPlan, frame, site, true);
		survey.step(Long.MAX_VALUE);
		final StationPad pad = StationPad.start(stationPlan, frame);
		pad.step(site, Long.MAX_VALUE);
		return pad.merge(survey.report(), site);
	}

	private static BlockPos middle(LinePlan plan, BlockPos pos) {
		if (plan.stop() != null) {
			return new BlockPos((int) plan.stop().area().centerX(), plan.stop().top(), (int) plan.stop().area().centerZ());
		}
		return plan.area() != null && plan.action() == Action.PICK ? new BlockPos((int) plan.area().centerX(), pos.getY(), (int) plan.area().centerZ()) : pos;
	}

	/** Whether the plan is close enough to where the player looks to be what they mean. */
	private static boolean near(LinePlan plan, BlockPos pos) {
		return plan.moved() == null || plan.stop() == null || Math.hypot(plan.stop().area().centerX() - pos.getX(), plan.stop().area().centerZ() - pos.getZ()) <= SNAP;
	}

	/** One line: what a click does, or why it can't and where it can. */
	private static Text status(LinePlan plan, Network network, BlockPos pos, boolean works, Choice choice) {
		final String line = plan.source() == null || plan.source().depot() == 0 ? "" : network.line(plan.source().depot()).name();
		final MutableText does = switch (plan.action()) {
			case START -> plan.station() == 0 ? text("click.start") : text("click.change");
			case LINE -> text("click.line", plan.source().name(), plan.length());
			case GROW -> text("click.grow", line, plan.length());
			case INSERT -> text("click.insert");
			case PICK -> plan.station() == choice.station() ? text("click.next") : line.isEmpty() ? text("click.pick") : text("click.pick_line", line);
		};
		if (plan.moved() == null) {
			return does.formatted(Formatting.GREEN);
		}
		final MutableText why = words(plan.moved()).formatted(Formatting.GOLD);
		if (works) {
			return why.append(" ").append(text("moved").formatted(Formatting.GREEN));
		}
		final double dx = plan.stop().area().centerX() - pos.getX();
		final double dz = plan.stop().area().centerZ() - pos.getZ();
		final Heading way = Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Heading.EAST : Heading.WEST : dz > 0 ? Heading.SOUTH : Heading.NORTH;
		return why.append(" ").append(text("nearest", (int) Math.hypot(dx, dz), text("way." + way.name().toLowerCase(Locale.ROOT))));
	}

	private static Stage stage(Session session, Network network) {
		if (session.choice.fresh() || session.choice.depot() == 0 && session.choice.station() == 0) {
			return network.lines().isEmpty() ? Stage.FIRST_STOP : Stage.MORE_STOPS;
		}
		return session.choice.depot() == 0 ? Stage.SECOND_STOP : Stage.MORE_STOPS;
	}

	private static void view(ServerPlayerEntity player, View view) {
		if (ServerPlayNetworking.canSend(player, VIEW)) {
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeEnumConstant(Said.VIEW);
			view.write(buf);
			ServerPlayNetworking.send(player, VIEW, buf);
		}
	}

	private static void clear(ServerPlayerEntity player) {
		final Session session = session(player);
		if (!session.shown.isEmpty()) {
			session.shown = "";
			StationHologram.clear(player);
		}
		if (ServerPlayNetworking.canSend(player, VIEW)) {
			final PacketByteBuf buf = PacketByteBufs.create();
			buf.writeEnumConstant(Said.NOTHING);
			ServerPlayNetworking.send(player, VIEW, buf);
		}
	}

	/** The tool is no longer held: the outline goes, and the preview of a planned station is back where it was. */
	private static void putAway(ServerPlayerEntity player) {
		final Session session = session(player);
		session.away = true;
		session.next = null;
		clear(player);
		if (session.covered) {
			session.covered = false;
			StationHologram.clear(player);
			if (!StationSessions.particlePreview(player.getUuid())) {
				StationActions.reshowPreview(player);
			}
		}
	}

	// ---- clicking -----------------------------------------------------------------------------------------------------

	private static void finish(ServerPlayerEntity player) {
		final Session session = session(player);
		if (!session.busy) {
			session.choice = new Choice(0, 0, true);
			session.shown = "";
			tell(player, text("finished"));
		}
	}

	/** Builds what the hologram at {@code pos} shows. */
	public static void click(ServerPlayerEntity player, BlockPos pos, Heading heading, List<LineStarter.Train> trains) {
		final Session session = session(player);
		if (!mayBuild(player, pos)) {
			return;
		}
		if (session.busy || StationSessions.job(player.getUuid()) != null || StationSessions.task(player.getUuid()) != null) {
			tell(player, text("busy"));
			return;
		}
		session.busy = true;
		final ServerWorld world = player.getServerWorld();
		final BooleanSupplier gone = () -> player.isDisconnected() || player.getServerWorld() != world;
		final Runnable slow = () -> tell(player, text("searching"));
		// What the look before it found is built. Land out of sight is not loaded for that; only when there is nothing to build, or
		// something out of sight is in the way, it is, and then the line goes round that.
		plan(player, pos, heading, session.choice, false, gone, slow, seen -> {
			if (seen == null || !seen.missing || seen.answer.plan() != null && !blockedOutOfSight(world, seen)) {
				build(player, session, world, pos, trains, seen);
			} else {
				plan(player, pos, heading, session.choice, true, gone, slow, all -> build(player, session, world, pos, trains, all));
			}
		});
	}

	private static boolean blockedOutOfSight(ServerWorld world, Planned planned) {
		final LinePlan plan = planned.answer.plan();
		if (plan.action() == Action.PICK || plan.tracks().isEmpty()) {
			return false;
		}
		final WorldSiteProbe site = WorldSiteProbe.loading(world);
		try {
			return SiteGuard.findBlocker(world, LineBlocks.plan(plan, planned.network, site, List.of()).ops(), true) != null;
		} catch (RuntimeException e) {
			// the search with all land loaded, or the build after it, says what is wrong
			AureliaTransitArchitecture.LOGGER.error("The line builder could not check the way", e);
			return true;
		} finally {
			site.release();
		}
	}

	private static void build(ServerPlayerEntity player, Session session, ServerWorld world, BlockPos pos, List<LineStarter.Train> trains, @Nullable Planned planned) {
		try {
			if (planned == null || player.getServerWorld() != world || !build(player, session, world, pos, planned, trains)) {
				session.busy = false;
				if (planned == null) {
					tell(player, text("not_here").formatted(Formatting.RED));
				}
			}
		} catch (RuntimeException e) {
			AureliaTransitArchitecture.LOGGER.error("The line builder could not build at {}", pos, e);
			session.busy = false;
			tell(player, text("failed").formatted(Formatting.RED));
		}
	}

	/** False when nothing was started. */
	private static boolean build(ServerPlayerEntity player, Session session, ServerWorld world, BlockPos pos, Planned planned, List<LineStarter.Train> trains) {
		final LinePlan plan = planned.answer.plan();
		if (plan == null) {
			final MutableText why = planned.answer.refusal().reason() == LinePlan.Reason.BUILT && planned.blocker != null
					? blocked(planned.blocker) : words(planned.answer.refusal());
			tell(player, why.formatted(Formatting.RED));
			return false;
		}
		if (plan.action() == Action.PICK) {
			session.choice = new Choice(plan.source().depot(), plan.station(), false);
			session.shown = "";
			tell(player, text("picked", plan.name()).formatted(Formatting.GREEN));
			return false;
		}
		if (plan.moved() != null && plan.moved().reason() == LinePlan.Reason.BUILT) {
			final MutableText why = planned.blocker != null ? blocked(planned.blocker) : words(plan.moved());
			tell(player, why.formatted(Formatting.RED));
			return false;
		}
		if (!near(plan, pos)) {
			tell(player, status(plan, planned.network, pos, false, session.choice));
			return false;
		}
		if (plan.action() == Action.LINE && trains.isEmpty()) {
			tell(player, text("no_trains").formatted(Formatting.RED));
			return false;
		}
		final WorldSiteProbe site = WorldSiteProbe.loading(world);
		final LineBlocks.Result blocks;
		final SiteGuard.Blocker blocker;
		try {
			List<WorldOp> stop = List.of();
			if (plan.stop() != null) {
				final SurveyReport report = surveyStop(plan.stop(), site);
				if (report.hasHardIssue()) {
					tell(player, text("refused.hard").formatted(Formatting.RED));
					return false;
				}
				stop = report.ops();
			}
			blocks = LineBlocks.plan(plan, planned.network, site, stop);
			blocker = SiteGuard.findBlocker(world, blocks.ops(), true);
		} finally {
			site.release();
		}
		if (blocker != null) {
			tell(player, blocked(blocker).formatted(Formatting.RED));
			return false;
		}
		final StationBuildJob job = StationBuildJob.build(world, player.getUuid(), BlockStateResolver.resolve(blocks.ops()), true, quiet -> {
		});
		job.undoLog().markLineClick();
		final MinecraftServer server = world.getServer();
		job.whenEnded(() -> {
			if (job.state() == StationBuildJob.State.DONE) {
				lay(server, player.getUuid(), session, world, plan, blocks, job.undoLog(), trains);
			} else {
				session.busy = false;
				tell(player, text("stopped").formatted(Formatting.RED));
			}
		});
		if (!StationSessions.start(job)) {
			return false;
		}
		StationSessions.forgetBuilt(player.getUuid());
		tell(player, text("building", plan.name()));
		return true;
	}

	/** The blocks stand: MTR gets the line. */
	private static void lay(MinecraftServer server, UUID owner, Session building, ServerWorld world, LinePlan plan, LineBlocks.Result blocks, UndoLog log, List<LineStarter.Train> trains) {
		final List<BlockPos> nodes = new ArrayList<>();
		for (final WorldOp op : blocks.ops()) {
			if (op.role() == Role.RAIL_NODE) {
				nodes.add(new BlockPos(op.x(), op.y(), op.z()));
			}
		}
		MtrRailContract.connectOnly(world, nodes);
		final long bottom = world.getBottomY();
		final long top = world.getTopY();
		ServerRails.withSimulator(server, Init.getWorldId(new org.mtr.mapping.holder.World(world)), simulator -> LineData.apply(simulator, plan, trains, bottom, top), changed -> {
			building.busy = false;
			final ServerPlayerEntity player = server.getPlayerManager().getPlayer(owner);
			// somebody who left and came back meanwhile has a new session, and goes on with this line in it
			final Session session = player == null ? building : session(player);
			session.shown = "";
			if (changed == null) {
				if (player != null) {
					tell(player, text("failed").formatted(Formatting.RED));
				}
				return;
			}
			log.addNetwork(changed.undo());
			ClientNetwork.send(world, changed);
			session.choice = new Choice(changed.depot(), changed.station(), false);
			if (player != null) {
				if (session.covered && !session.away) {
					StationHologram.clear(player);
				}
				if (changed.depot() == 0) {
					tell(player, (plan.action() == Action.START ? text("built.start", plan.name()) : text("failed")).formatted(plan.action() == Action.START ? Formatting.GREEN : Formatting.RED));
				} else {
					tell(player, text(plan.action() == Action.LINE ? "built.line" : "built.stop", plan.name(), changed.line()).formatted(Formatting.GREEN));
				}
			}
			if (changed.depot() != 0) {
				STARTS.add(new Start(world, changed, running -> {
					final ServerPlayerEntity now = server.getPlayerManager().getPlayer(owner);
					if (now != null) {
						tell(now, running ? text("running", changed.line(), changed.stops()).formatted(Formatting.GREEN) : text("no_way", changed.line()).formatted(Formatting.RED));
					}
				}));
			}
		});
	}

	// ---- trains -------------------------------------------------------------------------------------------------------

	private static void tick() {
		if (!SEARCHES.isEmpty()) {
			final List<Search> searches = List.copyOf(SEARCHES);
			SEARCHES.clear();
			for (final Search search : searches) {
				try {
					if (!search.step(TICK_NANOS / searches.size())) {
						SEARCHES.add(search);
					}
				} catch (RuntimeException e) {
					// in a tick it would stop the server
					AureliaTransitArchitecture.LOGGER.error("The line builder could not show a plan", e);
				}
			}
		}
		for (final Start start : List.copyOf(STARTS)) {
			if (++start.ticks > MAX_WAIT) {
				STARTS.remove(start);
				start.then.accept(false);
			} else if (!start.asked && start.ticks % 5 == 0) {
				start.asked = true;
				ServerRails.withSimulator(start.world.getServer(), Init.getWorldId(new org.mtr.mapping.holder.World(start.world)), simulator -> LineData.deploy(simulator, start.depot, start.before), running -> {
					start.asked = false;
					if (running != null && STARTS.remove(start)) {
						start.then.accept(running);
					}
				});
			}
		}
	}

	// ---- undo ---------------------------------------------------------------------------------------------------------

	/** Takes back the player's last click: blocks, track, routes and trains. */
	public static void undo(ServerPlayerEntity player) {
		final Session session = session(player);
		final UUID id = player.getUuid();
		if (!StationActions.allowed(player)) {
			return;
		}
		if (session.busy || StationSessions.job(id) != null || StationSessions.task(id) != null) {
			tell(player, text("busy"));
			return;
		}
		final MinecraftServer server = player.getServer();
		if (StationSessions.undoable(server, id) == 0) {
			tell(player, text("undo.nothing"));
			return;
		}
		session.busy = true;
		StationSessions.startUndo(server, id, (log, covered) -> {
			session.busy = false;
			if (log.isLineClick()) {
				takeBack(player, log, covered);
			} else {
				tell(player, text("undo.nothing"));
			}
		}, () -> {
			session.busy = false;
			tell(player, text("undo.nothing"));
		});
	}

	/** Undoes one line builder click, unless another line uses what it made. Every undo of such a click comes through here. */
	public static void takeBack(ServerPlayerEntity player, UndoLog log, it.unimi.dsi.fastutil.longs.LongSet covered) {
		final Session session = session(player);
		final UUID id = player.getUuid();
		final MinecraftServer server = player.getServer();
		if (session.busy) {
			tell(player, text("busy"));
			return;
		}
		final ServerWorld world = server.getWorld(log.dimension());
		if (world == null) {
			return;
		}
		session.busy = true;
		final List<String> networks = log.peekNetworks();
		ServerRails.withSimulator(server, Init.getWorldId(new org.mtr.mapping.holder.World(world)), simulator -> {
			final List<LineData.Changed> results = new ArrayList<>();
			for (final String change : networks) {
				final LineData.Changed changed = LineData.restore(simulator, change);
				results.add(changed);
				if (changed.refused()) {
					break;
				}
			}
			return results;
		}, results -> {
			if (results == null) {
				session.busy = false;
				return;
			}
			for (final LineData.Changed changed : results) {
				if (changed.refused()) {
					session.busy = false;
					tell(player, text("undo.used", changed.refusedStation(), changed.refusedLine()).formatted(Formatting.RED));
					return;
				}
			}
			log.takeNetworks();
			for (final LineData.Changed changed : results) {
				disconnectFreed(world, changed);
				ClientNetwork.send(world, changed);
				if (changed.depot() != 0) {
					STARTS.add(new Start(world, changed, running -> {
					}));
				}
			}
			startUndoJob(player, session, world, id, log, covered);
		});
	}

	private static void startUndoJob(ServerPlayerEntity player, Session session, ServerWorld world, UUID id, UndoLog log, it.unimi.dsi.fastutil.longs.LongSet covered) {
		final StationBuildJob job = StationBuildJob.undo(world, id, log, covered, quiet -> {
		});
		job.whenEnded(() -> {
			session.busy = false;
			session.shown = "";
			session.choice = Choice.NONE;
			tell(player, text(job.skipped() > 0 ? "undo.some" : "undo.done").formatted(Formatting.YELLOW));
		});
		if (!StationSessions.start(job)) {
			session.busy = false;
		}
	}

	private static void disconnectFreed(ServerWorld world, LineData.Changed changed) {
		if (!changed.freedNodes().isEmpty()) {
			MtrRailContract.disconnect(world, changed.freedNodes().stream().map(p -> new BlockPos((int) p.getX(), (int) p.getY(), (int) p.getZ())).toList());
		}
	}

	/** The MTR part of an undo, for every build that has one ({@link StationBuildJob#undo}). */
	public static void restore(ServerWorld world, List<String> changes) {
		for (final String undo : changes) {
			ServerRails.withSimulator(world.getServer(), Init.getWorldId(new org.mtr.mapping.holder.World(world)), simulator -> LineData.restore(simulator, undo), changed -> {
				if (changed != null && !changed.refused()) {
					disconnectFreed(world, changed);
					ClientNetwork.send(world, changed);
					if (changed.depot() != 0) {
						STARTS.add(new Start(world, changed, running -> {
						}));
					}
				}
			});
		}
	}

	/** For the game tests: whether the player's last click is built, and laid in MTR. */
	public static boolean idle(ServerPlayerEntity player) {
		final Session session = SESSIONS.get(player.getUuid());
		return session == null || !session.busy;
	}
}
