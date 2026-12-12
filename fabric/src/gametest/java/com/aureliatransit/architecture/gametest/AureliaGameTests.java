package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.block.DropRodBlock;
import com.aureliatransit.architecture.live.AdScreenBlockEntity;
import com.aureliatransit.architecture.network.EditValidation;
import com.aureliatransit.architecture.registry.LiveBlocks;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.Role;
import com.aureliatransit.architecture.station.WorldOp;
import com.aureliatransit.architecture.station.world.StationBuildJob;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.registry.Registries;
import net.minecraft.server.OperatorEntry;
import net.minecraft.server.OperatorList;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.property.Property;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Headless in-game checks for live block permissions and saved-world registry compatibility.
 */
public class AureliaGameTests implements FabricGameTest {

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void adScreensRejectOrdinaryBuilders(TestContext context) {
		final BlockPos local = new BlockPos(2, 2, 2);
		context.setBlockState(local, LiveBlocks.AD_SCREEN);
		final BlockPos pos = context.getAbsolutePos(local);
		final ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
		final OperatorList ops = context.getWorld().getServer().getPlayerManager().getOpList();
		try {
			player.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() - 1.5, 0, 0);
			if (!EditValidation.canEdit(player, pos)) {
				throw fail("Expected an ordinary creative builder within reach of the ad screen");
			}
			if (AdScreenBlockEntity.editableBy(player, pos) != null) {
				throw fail("Creative mode alone allowed an ad change or upload");
			}
			if (!context.getWorld().getBlockEntity(pos).copyItemDataRequiresOperator()) {
				throw fail("Placing a copied block can change the ad without operator permission");
			}
			ops.add(new OperatorEntry(player.getGameProfile(), 2, false));
			if (AdScreenBlockEntity.editableBy(player, pos) == null) {
				throw fail("A nearby operator could not edit an ad screen");
			}
			ops.remove(player.getGameProfile());
			if (AdScreenBlockEntity.editableBy(player, pos) != null) {
				throw fail("A former operator retained ad editing rights");
			}
		} finally {
			ops.remove(player.getGameProfile());
			context.getWorld().getServer().getPlayerManager().remove(player);
		}
		context.complete();
	}

	// ---- registry guard ---------------------------------------------------------------------------------------------

	/** The namespaces whose ids saved worlds, configs and add-ons store: MTR's (ATR keeps it), ATA's, Stratos's and Aurelia's. */
	private static final Set<String> GUARDED_NAMESPACES = Set.of("mtr", AureliaTransitArchitecture.MOD_ID, "stratos", "aurelia");
	/** Every registry line of {@link #registryLines} a release had, one per line; a line starting with # is a comment. */
	private static final String REGISTRY_SNAPSHOT = "/atr/registry-snapshot.txt";
	private static final String SNAPSHOT_BEGIN = "=== ATR REGISTRY SNAPSHOT BEGIN ===";
	private static final String SNAPSHOT_END = "=== ATR REGISTRY SNAPSHOT END ===";

	/** Each end of a joined display has one stub. Every rod in the column must follow that same stub. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void joinedDisplayHangers(TestContext context) {
		final BlockPos start = context.getAbsolutePos(new BlockPos(1, 1, 1));
		final List<WorldOp> ops = new ArrayList<>();
		for (int x = 0; x < 2; x++) {
			for (int y = 2; y >= 0; y--) {
				final String id = y == 0 ? "hanging_platform_pids" : "drop_rod";
				ops.add(new WorldOp(WorldOp.Kind.PLACE, start.getX() + x, start.getY() + y, start.getZ(),
						Role.FIXTURE, AureliaTransitArchitecture.MOD_ID + ":" + id, Heading.NORTH, ""));
			}
		}
		final StationBuildJob job = StationBuildJob.build(context.getWorld(), UUID.randomUUID(), ops, true, message -> {});
		job.step(64);
		if (!job.finished() || job.placed() != ops.size()) {
			throw fail("Could not place joined display and rods");
		}
		for (int y = 1; y <= 2; y++) {
			if (context.getWorld().getBlockState(start.up(y)).get(DropRodBlock.HANGER) != DropRodBlock.Hanger.LOW
					|| context.getWorld().getBlockState(start.east().up(y)).get(DropRodBlock.HANGER) != DropRodBlock.Hanger.HIGH) {
				throw fail("Wrong hangers above joined display at height " + y);
			}
		}
		context.complete();
	}

	/**
	 * A block, item, block entity type or entity type id that a world, config or add-on stores must never go, and a block
	 * property must never lose a value: Minecraft turns a block it can't find into air, an item into nothing, and a state
	 * with an unknown value into the block's default, so a world opened after such a change silently loses what was
	 * there. Every line of the committed snapshot must still be registered; new lines are fine.
	 *
	 * <p>Without a snapshot the test fails and logs today's lines between {@value #SNAPSHOT_BEGIN} and
	 * {@value #SNAPSHOT_END}, to be committed as {@code fabric/src/gametest/resources/atr/registry-snapshot.txt}.
	 */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void noRegisteredIdOrBlockStateValueIsEverRemoved(TestContext context) {
		final List<String> current = registryLines();
		final Set<String> registered = new HashSet<>(current);
		for (final String namespace : List.of("mtr", AureliaTransitArchitecture.MOD_ID)) {
			if (current.stream().noneMatch(line -> line.startsWith("block " + namespace + ":"))) {
				throw fail("no block is registered under " + namespace + ": the registry guard reads the wrong namespaces");
			}
		}
		final List<String> snapshot;
		try (InputStream in = AureliaGameTests.class.getResourceAsStream(REGISTRY_SNAPSHOT)) {
			if (in == null) {
				AureliaTransitArchitecture.LOGGER.info("[gametest] {} registry lines (commit them as fabric/src/gametest/resources{}):\n{}\n{}\n{}",
						current.size(), REGISTRY_SNAPSHOT, SNAPSHOT_BEGIN, String.join("\n", current), SNAPSHOT_END);
				try {
					final java.nio.file.Path written = FabricLoader.getInstance().getGameDir().resolve("atr-registry-snapshot.txt");
					java.nio.file.Files.writeString(written, String.join("\n", current) + "\n", StandardCharsets.UTF_8);
					AureliaTransitArchitecture.LOGGER.info("[gametest] the registry lines are also in {}", written.toAbsolutePath());
				} catch (java.io.IOException e) {
					AureliaTransitArchitecture.LOGGER.warn("[gametest] couldn't write the registry lines to a file: {}", e.toString());
				}
				throw fail("no registry snapshot at " + REGISTRY_SNAPSHOT + ": copy the " + current.size() + " lines logged between " + SNAPSHOT_BEGIN
						+ " and " + SNAPSHOT_END + " into fabric/src/gametest/resources" + REGISTRY_SNAPSHOT);
			}
			snapshot = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::strip)
					.filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
		} catch (java.io.IOException e) {
			throw fail("cannot read " + REGISTRY_SNAPSHOT + ": " + e);
		}
		final List<String> missing = snapshot.stream().filter(line -> !registered.contains(line)).toList();
		final Set<String> inSnapshot = new HashSet<>(snapshot);
		final long added = current.stream().filter(line -> !inSnapshot.contains(line)).count();
		AureliaTransitArchitecture.LOGGER.info("[gametest] registry guard: {} snapshot lines, {} registered lines not in it yet", snapshot.size(), added);
		failIfAny(missing, "registered ids or block state values gone since the snapshot (worlds and add-ons store them; old ones stay registered)");
		context.complete();
	}

	/**
	 * Sorted lines for every id of {@link #GUARDED_NAMESPACES} in the block, item, block entity type and entity type
	 * registries: {@code block mtr:rail}, then one {@code block_state mtr:rail facing=true} line per value of each of its
	 * properties, so a value added later only adds a line.
	 */
	private static List<String> registryLines() {
		final List<String> lines = new ArrayList<>();
		for (final Identifier id : Registries.BLOCK.getIds()) {
			if (!GUARDED_NAMESPACES.contains(id.getNamespace())) {
				continue;
			}
			lines.add("block " + id);
			for (final Property<?> property : Registries.BLOCK.get(id).getStateManager().getProperties()) {
				for (final String value : valueNames(property)) {
					lines.add("block_state " + id + " " + property.getName() + "=" + value);
				}
			}
		}
		addIds(lines, "item", Registries.ITEM.getIds());
		addIds(lines, "block_entity_type", Registries.BLOCK_ENTITY_TYPE.getIds());
		addIds(lines, "entity_type", Registries.ENTITY_TYPE.getIds());
		lines.sort(String::compareTo);
		return lines;
	}

	private static void addIds(List<String> lines, String kind, Set<Identifier> ids) {
		for (final Identifier id : ids) {
			if (GUARDED_NAMESPACES.contains(id.getNamespace())) {
				lines.add(kind + " " + id);
			}
		}
	}

	private static <T extends Comparable<T>> List<String> valueNames(Property<T> property) {
		final List<String> names = new ArrayList<>();
		for (final T value : property.getValues()) {
			names.add(property.name(value));
		}
		return names;
	}

	private static GameTestException fail(String message) {
		return new GameTestException(message);
	}

	/** Throws one failure listing up to eight problems, if there are any. */
	private static void failIfAny(List<String> problems, String what) {
		if (!problems.isEmpty()) {
			final int limit = 8;
			final String shown = String.join("\n  - ", problems.subList(0, Math.min(limit, problems.size())));
			throw fail(what + ": " + problems.size() + " problem(s)\n  - " + shown + (problems.size() > limit ? "\n  ... and " + (problems.size() - limit) + " more" : ""));
		}
	}
}
