/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.journal;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.road.ops.ApplyJob;
import org.mtr.aurelia.road.ops.BlockPlan;
import org.mtr.aurelia.road.ops.FakeWorld;
import org.mtr.aurelia.road.spi.SideEffectWriter;
import org.mtr.aurelia.road.undo.FakeStorage;
import org.mtr.aurelia.road.undo.OperationRecord;
import org.mtr.aurelia.road.undo.Operations;
import org.mtr.aurelia.road.undo.Operations.Refusal;
import org.mtr.aurelia.road.undo.Operations.Request;
import org.mtr.aurelia.road.undo.Operations.Result;
import org.mtr.aurelia.road.undo.Replacement;
import org.mtr.aurelia.road.world.Migrations;
import org.mtr.aurelia.road.world.WorldData;

/**
 * Road edits, undo, redo and delete, with saves, clean restarts and crashes in between, checked against a plain model
 * after every step. A player's history is a stack of operations (a road placed, or a road deleted) and a redo stack; the
 * world is the ground with every road the undo stack leaves standing painted over it, oldest first. A clean restart
 * keeps both stacks. A crash keeps what the last save held: the repair (world-data-format §5) must bring the blocks
 * back to exactly that, whatever Minecraft had written of each chunk, whether a request was cut off halfway, the journal
 * ends in a torn record, or the server crashed again during the repair.
 *
 * <p>{@link RecoveryTest}, {@code OperationsTest} and {@code WorldDataTest} each check one path; here 200 fixed-seed
 * sequences cross them (an undo cut off after a delete, a redo after a restart after a crash). A failure names its seed
 * and every step; {@code ATR_SEED=<seed>} (or the system property {@code atr.seed}) runs that sequence alone.
 */
class UndoModelTest {
    private static final String OWNER = "alice";
    private static final String OVERWORLD = Operations.OVERWORLD;
    private static final String AIR = "minecraft:air";
    private static final Instant T0 = Instant.parse("2026-11-30T12:00:00Z");
    private static final long BASE_SEED = 0x4154525f554e444fL; // "ATR_UNDO"
    private static final int SEQUENCES = 200;
    private static final int MIN_STEPS = 12;
    private static final int MAX_STEPS = 28;
    /** The row the roads are on: x 0..63 (chunks 0 to 3), z 0 and 1, at y 64. */
    private static final int WIDTH = 64;
    private static final int CHUNKS = WIDTH / 16;
    private static final int MAX_LENGTH = 12;
    /** Dirt is the ground's too, so some roads leave blocks as they were. */
    private static final String[] STATES = {"minecraft:stone", "minecraft:gray_concrete", "minecraft:andesite", "minecraft:dirt"};
    private static final long BUDGET = 5_000_000;
    /** 1 ms a block: about five a slice, so a crash can cut a road of up to 12 blocks off halfway. */
    private static final long WRITE_COST = 1_000_000;
    private static final OperationRecord.Draft DELETE = new OperationRecord.Draft("roads", "DELETE", "{}", "ab".repeat(32), List.of());

    @Test
    void theWorldAndTheHistoryMatchTheModelAfterEveryStep() throws IOException {
        String replay = System.getProperty("atr.seed", System.getenv("ATR_SEED"));
        List<Long> seeds = new ArrayList<>();
        if (replay != null && !replay.isBlank()) {
            seeds.add(Long.decode(replay.trim()));
        } else {
            Random seedSource = new Random(BASE_SEED);
            for (int i = 0; i < SEQUENCES; i++) {
                seeds.add(seedSource.nextLong());
            }
        }
        for (long seed : seeds) {
            new Sequence(seed).run();
        }
    }

    /** A road: {@code length} blocks of {@code state} from {@code (x0, 64, z)} along x. */
    private record Road(UUID id, int x0, int length, int z, String state) {
        boolean overlaps(Road other) {
            return this.z == other.z && this.x0 < other.x0 + other.length && other.x0 < this.x0 + this.length;
        }

        void paint(Map<String, String> world) {
            for (int x = this.x0; x < this.x0 + this.length; x++) {
                world.put(FakeWorld.key(x, 64, this.z), this.state);
            }
        }

        /** Whether placing it on {@code world} would change a block. */
        boolean changes(Map<String, String> world) {
            for (int x = this.x0; x < this.x0 + this.length; x++) {
                if (!this.state.equals(world.getOrDefault(FakeWorld.key(x, 64, this.z), AIR))) {
                    return true;
                }
            }
            return false;
        }

        BlockPlan plan() {
            BlockPlan.Builder plan = BlockPlan.builder(3465);
            for (int x = this.x0; x < this.x0 + this.length; x++) {
                plan.set(x, 64, this.z, this.state);
            }
            return plan.build();
        }

        @Override
        public String toString() {
            return "road " + this.id.getLeastSignificantBits() + " x " + this.x0 + ".." + (this.x0 + this.length - 1) + " z " + this.z + " "
                    + this.state.substring("minecraft:".length());
        }
    }

    /** An operation in the history: {@code road} placed, or deleted. */
    private record Op(UUID id, Road road, boolean delete) {
    }

    /** What the player's history should be. */
    private static final class Model {
        final List<Op> undo = new ArrayList<>();
        final List<Op> redo = new ArrayList<>();

        Model copy() {
            Model copy = new Model();
            copy.undo.addAll(this.undo);
            copy.redo.addAll(this.redo);
            return copy;
        }

        void push(Op op) {
            this.undo.add(op);
            this.redo.clear();
        }

        void undo() {
            this.redo.add(this.undo.remove(this.undo.size() - 1));
        }

        void redo() {
            this.undo.add(this.redo.remove(this.redo.size() - 1));
        }

        /** The roads standing, in the order they were placed. */
        List<Road> roads() {
            List<Road> roads = new ArrayList<>();
            for (Op op : this.undo) {
                if (op.delete()) {
                    roads.remove(op.road());
                } else {
                    roads.add(op.road());
                }
            }
            return roads;
        }

        @Override
        public String toString() {
            return "undo " + this.undo.stream().map(op -> (op.delete() ? "delete " : "place ") + op.road().id().getLeastSignificantBits()).toList()
                    + ", redo " + this.redo.stream().map(op -> (op.delete() ? "delete " : "place ") + op.road().id().getLeastSignificantBits()).toList();
        }
    }

    /** The ground with {@code roads} painted over it in order; no air. */
    private static Map<String, String> paint(Map<String, String> ground, List<Road> roads) {
        Map<String, String> world = new HashMap<>(ground);
        roads.forEach(road -> road.paint(world));
        return world;
    }

    private static int chunkOf(String key) {
        return StrictMath.floorDiv(Integer.parseInt(key.substring(0, key.indexOf(','))), 16);
    }

    /** One seeded sequence: a world of its own, its steps, and the model. */
    private static final class Sequence {
        final long seed;
        final Random random;
        final List<String> steps = new ArrayList<>();
        final FakeStorage storage = new FakeStorage();
        final AtomicLong ids = new AtomicLong();
        final List<String> log = new ArrayList<>();
        final Map<String, String> ground = new HashMap<>();
        /** The blocks Minecraft has written to disk. */
        final Map<String, String> disk = new HashMap<>();
        FakeWorld world;
        WorldData data;
        Model model = new Model();
        /** The history the last save holds. */
        Model saved = new Model();
        long nextId;

        Sequence(long seed) {
            this.seed = seed;
            this.random = new Random(seed);
        }

        void run() throws IOException {
            for (int x = 10; x < 30; x++) {
                this.ground.put(FakeWorld.key(x, 64, 0), "minecraft:dirt");
            }
            for (int x = 30; x < 40; x++) {
                this.ground.put(FakeWorld.key(x, 64, 1), "minecraft:grass_block");
            }
            this.disk.putAll(this.ground);
            this.world = worldFromDisk();
            this.data = load();
            int count = MIN_STEPS + this.random.nextInt(MAX_STEPS - MIN_STEPS + 1);
            for (int i = 0; i < count; i++) {
                try {
                    step();
                } catch (IOException | RuntimeException e) {
                    throw new AssertionError(context("it threw " + e), e);
                }
                verify();
            }
        }

        void step() throws IOException {
            int roll = this.random.nextInt(100);
            if (roll < 30) {
                place();
            } else if (roll < 44) {
                undo();
            } else if (roll < 54) {
                redo();
            } else if (roll < 64) {
                delete();
            } else if (roll < 75) {
                this.steps.add("save");
                this.data.save();
                this.saved = this.model.copy();
            } else if (roll < 84) {
                minecraftSaves("");
            } else if (roll < 89) {
                cleanRestart();
            } else {
                crash();
            }
        }

        // --- Requests ---

        void place() {
            Optional<Road> road = newRoad();
            if (road.isEmpty()) {
                this.steps.add("place: no road would change a block");
                return;
            }
            this.steps.add("place " + road.get());
            accepted(ops().apply(OWNER, road.get().plan(), road.get().id()), "place");
            succeeded(finish("place"), "place");
            this.model.push(new Op(road.get().id(), road.get(), false));
        }

        void undo() {
            this.steps.add("undo");
            Request request = ops().undo(OWNER);
            if (this.model.undo.isEmpty()) {
                check(request.refusal().equals(Optional.of(Refusal.NOTHING_TO_UNDO)), () -> "undo with nothing to undo: " + request);
                return;
            }
            accepted(request, "undo");
            succeeded(finish("undo"), "undo");
            this.model.undo();
        }

        void redo() {
            this.steps.add("redo");
            Request request = ops().redo(OWNER);
            if (this.model.redo.isEmpty()) {
                check(request.refusal().equals(Optional.of(Refusal.NOTHING_TO_REDO)), () -> "redo with nothing to redo: " + request);
                return;
            }
            accepted(request, "redo");
            succeeded(finish("redo"), "redo");
            this.model.redo();
        }

        void delete() {
            Optional<Road> road = deletable();
            if (road.isEmpty()) {
                this.steps.add("delete: no road to delete");
                return;
            }
            UUID id = new UUID(8, ++this.nextId);
            this.steps.add("delete " + road.get() + " as " + id.getLeastSignificantBits());
            accepted(ops().replace(OWNER, BlockPlan.builder(3465).build(), deletion(road.get()), id, DELETE), "delete");
            succeeded(finish("delete"), "delete");
            this.model.push(new Op(id, road.get(), true));
        }

        /** A delete as the roads module asks for it first: the road's one operation, asking about hand edits (there are none). */
        static Replacement deletion(Road road) {
            return new Replacement(road.id(), List.of(road.id()), Optional.empty(), Optional.empty(), Set.of(), true, ApplyJob.Guard.ASK);
        }

        /** A road that would change at least one block of the model's world; empty if ten tries found none. */
        Optional<Road> newRoad() {
            Map<String, String> now = paint(this.ground, this.model.roads());
            for (int attempt = 0; attempt < 10; attempt++) {
                int length = 1 + this.random.nextInt(MAX_LENGTH);
                Road road = new Road(new UUID(7, ++this.nextId), this.random.nextInt(WIDTH - length), length, this.random.nextInt(2),
                        STATES[this.random.nextInt(STATES.length)]);
                if (road.changes(now)) {
                    return Optional.of(road);
                }
            }
            return Optional.empty();
        }

        /**
         * A standing road no later road overlaps (one that does would read as a hand edit to the delete), and whose delete
         * would change a block; empty if there is none.
         */
        Optional<Road> deletable() {
            List<Road> roads = this.model.roads();
            Map<String, String> now = paint(this.ground, roads);
            List<Road> candidates = new ArrayList<>();
            for (int i = 0; i < roads.size(); i++) {
                Road road = roads.get(i);
                boolean covered = false;
                for (int j = i + 1; j < roads.size(); j++) {
                    covered |= roads.get(j).overlaps(road);
                }
                List<Road> without = new ArrayList<>(roads);
                without.remove(i);
                if (!covered && !paint(this.ground, without).equals(now)) {
                    candidates.add(road);
                }
            }
            return candidates.isEmpty() ? Optional.empty() : Optional.of(candidates.get(this.random.nextInt(candidates.size())));
        }

        Operations ops() {
            return this.data.operations(OVERWORLD);
        }

        void accepted(Request request, String what) {
            check(request.isAccepted(), () -> what + " was refused: " + request.refusal());
        }

        void succeeded(Result result, String what) {
            check(result.code().isEmpty(), () -> what + " ended " + result.code().orElse("") + " (" + result.job().flatMap(ApplyJob::failure).orElse("")
                    + ")");
        }

        /** Ticks until the player's request is filed, as the server does. */
        Result finish(String what) {
            Operations operations = ops();
            for (int tick = 0; tick < 10_000; tick++) {
                operations.scheduler().tick(this.world, BUDGET, () -> this.world.now);
                for (Result result : operations.afterTick()) {
                    if (result.owner().equals(OWNER)) {
                        this.data.afterTick();
                        return result;
                    }
                }
                this.data.afterTick();
            }
            throw new AssertionError(context(what + " never finished"));
        }

        // --- Saves, restarts and crashes ---

        /** Minecraft writes chunks {@code from} to {@code to} (along x) to disk, as they are now. */
        void saveChunks(int from, int to) {
            this.disk.keySet().removeIf(key -> chunkOf(key) >= from && chunkOf(key) <= to);
            this.world.blocks.forEach((key, state) -> {
                if (chunkOf(key) >= from && chunkOf(key) <= to) {
                    this.disk.put(key, state);
                }
            });
        }

        /** Minecraft writes a random run of chunks; noted as a step of its own, or inside {@code within}. */
        String minecraftSaves(String within) {
            int from = this.random.nextInt(CHUNKS);
            int to = from + this.random.nextInt(CHUNKS - from);
            saveChunks(from, to);
            String what = "Minecraft writes chunks " + from + ".." + to;
            if (within.isEmpty()) {
                this.steps.add(what);
            }
            return what;
        }

        FakeWorld worldFromDisk() {
            FakeWorld fresh = new FakeWorld();
            fresh.writeCost = WRITE_COST;
            fresh.blocks.putAll(this.disk);
            return fresh;
        }

        WorldData load() {
            return WorldData.load(this.storage, new WorldData.Settings(0, 200, 1L << 30, () -> new UUID(1, this.ids.incrementAndGet()),
                    SideEffectWriter.UNAVAILABLE, () -> T0, 3465, "stratos 0.1.0+test"), Migrations.ALL, this.log::add);
        }

        /** The world opens again: its data loads and the repair, if any, runs to the end and needs no attention. */
        WorldData restart() {
            WorldData restarted = load();
            repair(restarted);
            Optional<Recovery.Report> report = restarted.repairReport();
            check(report.map(Recovery.Report::needAttention).orElse(0) == 0, () -> "the repair needs attention: " + report.orElseThrow() + "\n"
                    + String.join("\n", this.log));
            return restarted;
        }

        void repair(WorldData repairing) {
            repairing.startRepair(dimension -> dimension.equals(OVERWORLD));
            for (int tick = 0; repairing.isRepairing(); tick++) {
                check(tick < 10_000, () -> "the repair never finished");
                tickAll(repairing);
            }
        }

        void tickAll(WorldData ticking) {
            for (Operations operations : ticking.allOperations()) {
                operations.scheduler().tick(this.world, BUDGET, () -> this.world.now);
                operations.afterTick();
            }
            ticking.afterTick();
        }

        /** The server stops cleanly (its last save, then Minecraft writes every chunk) and starts again: nothing is lost. */
        void cleanRestart() throws IOException {
            this.steps.add("clean restart");
            this.data.stop();
            this.data.save();
            this.data.stopped();
            saveChunks(0, CHUNKS - 1);
            this.world = worldFromDisk();
            this.data = restart();
            this.saved = this.model.copy();
        }

        /**
         * The JVM dies, perhaps with a request cut off, perhaps with a torn record at the journal's end, perhaps again
         * during the repair: the world must come back as the last save's history says.
         */
        void crash() throws IOException {
            StringBuilder what = new StringBuilder("crash");
            if (this.random.nextBoolean()) {
                cutOff(what);
            }
            if (this.random.nextInt(3) == 0) {
                what.append("; ").append(minecraftSaves("crash"));
            }
            this.storage.crash(0);
            this.world = worldFromDisk();
            if (this.random.nextInt(3) == 0) {
                tear(what);
            }
            if (this.random.nextInt(4) == 0) {
                WorldData repairing = load();
                repairing.startRepair(dimension -> dimension.equals(OVERWORLD));
                int ticks = this.random.nextInt(3);
                for (int i = 0; i < ticks; i++) {
                    tickAll(repairing);
                }
                what.append("; crashes again ").append(ticks).append(" ticks into the repair");
                if (this.random.nextBoolean()) {
                    what.append(" after ").append(minecraftSaves("crash"));
                }
                this.storage.crash(0);
                this.world = worldFromDisk();
            }
            this.steps.add(what.toString());
            this.data = restart();
            this.model = this.saved.copy();
        }

        /** Starts a request and places a few slices of it (Minecraft may write chunks meanwhile), then leaves it there. */
        void cutOff(StringBuilder what) {
            int kind = this.random.nextInt(4);
            Request request;
            String label;
            if (kind == 0) {
                Optional<Road> road = newRoad();
                if (road.isEmpty()) {
                    return;
                }
                request = ops().apply(OWNER, road.get().plan(), road.get().id());
                label = "place " + road.get();
            } else if (kind == 1) {
                if (this.model.undo.isEmpty()) {
                    return;
                }
                request = ops().undo(OWNER);
                label = "undo";
            } else if (kind == 2) {
                if (this.model.redo.isEmpty()) {
                    return;
                }
                request = ops().redo(OWNER);
                label = "redo";
            } else {
                Optional<Road> road = deletable();
                if (road.isEmpty()) {
                    return;
                }
                request = ops().replace(OWNER, BlockPlan.builder(3465).build(), deletion(road.get()), new UUID(8, ++this.nextId), DELETE);
                label = "delete " + road.get();
            }
            this.steps.add("(" + label + ", cut off by the crash below)");
            accepted(request, label);
            Operations operations = ops();
            operations.afterTick(); // its job starts
            int slices = this.random.nextInt(3);
            for (int i = 0; i < slices; i++) {
                operations.scheduler().tick(this.world, BUDGET, () -> this.world.now);
                operations.afterTick();
                this.data.afterTick();
                if (this.random.nextInt(3) == 0) {
                    what.append("; ").append(minecraftSaves("crash")).append(" after slice ").append(i + 1);
                }
            }
            what.append("; ").append(label).append(" cut off after ").append(slices).append(" slices");
        }

        /** The crash cut a record short at the end of the newest segment: a RETIRED of a run the repair must not skip. */
        void tear(StringBuilder what) throws IOException {
            List<String> segments = this.storage.list(Journal.FOLDER).stream().filter(path -> path.endsWith(".log")).toList();
            if (segments.isEmpty()) {
                return;
            }
            String segment = segments.get(segments.size() - 1);
            List<RunLog> runs = JournalScan.read(this.storage).unretired();
            UUID run = runs.isEmpty() ? new UUID(9, 9) : runs.get(this.random.nextInt(runs.size())).run();
            byte[] record = JournalCodec.encode(new JournalRecord.Retired(run));
            int keep = 1 + this.random.nextInt(record.length - 1);
            byte[] bytes = this.storage.read(segment);
            byte[] torn = Arrays.copyOf(bytes, bytes.length + keep);
            System.arraycopy(record, 0, torn, bytes.length, keep);
            this.storage.files.put(segment, torn);
            what.append("; torn RETIRED (").append(keep).append(" of ").append(record.length).append(" bytes) at the end of ").append(segment);
        }

        // --- Checks ---

        void verify() {
            Map<String, String> expected = paint(this.ground, this.model.roads());
            Map<String, String> actual = new HashMap<>(this.world.blocks);
            actual.values().removeIf(AIR::equals);
            if (!expected.equals(actual)) {
                throw new AssertionError(context("the world isn't the model's (model: " + this.model + "):\n" + diff(expected, actual)));
            }
            Operations operations = ops();
            check(operations.undoDepth(OWNER) == this.model.undo.size() && operations.redoDepth(OWNER) == this.model.redo.size(),
                    () -> "undo/redo depth " + operations.undoDepth(OWNER) + "/" + operations.redoDepth(OWNER) + ", the model's " + this.model.undo.size()
                            + "/" + this.model.redo.size() + " (" + this.model + ")");
        }

        static String diff(Map<String, String> expected, Map<String, String> actual) {
            Set<String> keys = new TreeSet<>(expected.keySet());
            keys.addAll(actual.keySet());
            StringBuilder diff = new StringBuilder();
            for (String key : keys) {
                String want = expected.getOrDefault(key, AIR);
                String found = actual.getOrDefault(key, AIR);
                if (!want.equals(found)) {
                    diff.append("  ").append(key).append(": expected ").append(want).append(", found ").append(found).append('\n');
                }
            }
            return diff.toString();
        }

        void check(boolean ok, Supplier<String> message) {
            if (!ok) {
                throw new AssertionError(context(message.get()));
            }
        }

        String context(String message) {
            StringBuilder text = new StringBuilder("seed ").append(this.seed).append(" (run it alone: ATR_SEED=").append(this.seed)
                    .append(" ./gradlew setupFiles :fabric:test -x runGameTest --tests '*UndoModelTest'): ").append(message).append("\nsteps:\n");
            for (int i = 0; i < this.steps.size(); i++) {
                text.append("  ").append(i + 1).append(". ").append(this.steps.get(i)).append('\n');
            }
            return text.toString();
        }
    }
}
