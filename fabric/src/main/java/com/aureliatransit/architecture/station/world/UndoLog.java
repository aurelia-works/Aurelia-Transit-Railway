package com.aureliatransit.architecture.station.world;

import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a build changed, in write order: the state each cell had before and the state it had right after the write, plus the
 * block entity data the cell had before the write. Undo walks it backwards and only touches cells that still hold the written
 * block (same block, and the same {@code is_connected} for rail nodes; see {@link StationBuildJob#stillPlaced}).
 *
 * <p>It also remembers grass and mycelium the build covered. Vanilla turns them into dirt under a solid block, which is not a
 * write of ours; undo puts them back once the block above is gone, but only where the cell is still plain dirt.
 *
 * <p>Every build writes a journal to its own file under {@code <world>/data/ata_station_undo/<owner>/} (see {@link UndoStore}):
 * a header record, then one small record per changed cell, every lift, rail node, station and airport, and the covered soil.
 * Records are appended between batches, so an undo survives a server restart without rewriting a big file. The file format
 * reads the three-field {@link Entry} shape older builds used: a missing block entity is simply nothing to put back.
 */
public final class UndoLog {

	/** How often a running build may write its journal to disk, and how many records force a write sooner. */
	private static final long SAVE_INTERVAL_MS = 1000L;
	private static final int SAVE_RECORDS = 4096;
	private static final int MAX_STRING = 16000;

	/** @param placed the cell's state read back after the write, so neighbour updates during the write are included */
	public record Entry(BlockPos pos, BlockState previous, BlockState placed, @Nullable NbtCompound previousEntity) {

		public Entry {
			previousEntity = previousEntity == null ? null : previousEntity.copy();
		}

		/** The old three-field entry: no block entity data to put back. */
		public Entry(BlockPos pos, BlockState previous, BlockState placed) {
			this(pos, previous, placed, null);
		}
	}

	private final RegistryKey<World> dimension;
	private final List<Entry> entries = new ArrayList<>();
	/** Each written cell's rebuild key (block state and text, see {@link StationBuildJob#key}), last write wins, in write order. */
	private final Map<BlockPos, String> keys = new LinkedHashMap<>();
	private final Map<BlockPos, BlockState> coveredSoil = new HashMap<>();
	/** The road paint each cell held before the build first painted it (0 for none); undo puts it back. */
	private final Map<BlockPos, Integer> previousPaint = new HashMap<>();
	/** One stop of each MTR lift the build formed; undo deletes those lifts before the blocks. */
	private final List<BlockPos> lifts = new ArrayList<>();
	/** Both nodes of every MTR platform rail the build laid. */
	private final List<BlockPos> railNodes = new ArrayList<>();
	/** Ids of the MTR stations the build added; undo deletes them. */
	private final List<Long> stations = new ArrayList<>();
	/** The MTR ids the airport builds added (gate platforms, sidings, route, depot). */
	private final List<AirportMtr.Ids> airports = new ArrayList<>();
	/** What line builder clicks changed in MTR's data ({@code LineData}), as JSON. */
	private final List<String> networks = new ArrayList<>();
	/** A line builder click made this build. It says so before the first block, so one that stopped halfway is known too. */
	private boolean lineClick;
	/** Set once undo has taken the stations: one MTR answers after that is deleted at once instead of kept. */
	private boolean stationsTaken;
	/** Set once undo or a rebuild has taken the airports, as {@link #stationsTaken}. */
	private boolean airportsTaken;

	private final UUID build;
	private long created;
	@Nullable
	private UUID owner;
	/** Rebuild only: the build whose cells this log took over, and whether its journal holds all of them yet. */
	@Nullable
	private UUID replaces;
	private boolean tookOver;
	/**
	 * Rebuild only: cells of the replaced build this one means to write again and has not reached. They are in the journal from
	 * the start, so a rebuild that ends early still undoes them ({@link #settle}).
	 */
	private final Map<BlockPos, Entry> unreached = new LinkedHashMap<>();
	private final Map<BlockPos, String> unreachedKeys = new HashMap<>();
	/** Rebuild only: how many taken-over cells the new plan left out, now back as they were, and where they stood in the entries. */
	private int dropped;
	private int droppedAt;
	private boolean settled;
	/** This build's file once it has been written; null until then (or when the server's save path is not writable). */
	@Nullable
	private File file;
	/** Records added since the last append; a batch's cells go to disk together, not one syscall each. */
	private final List<NbtCompound> pending = new ArrayList<>();
	/** Whether the journal's header is on disk. */
	private boolean started;
	private boolean trimmed;
	private boolean saveFailed;
	/** Entries undo has taken since the journal was last written. */
	private boolean undone;
	private long lastSave;

	public UndoLog(RegistryKey<World> dimension) {
		this(dimension, UUID.randomUUID(), System.currentTimeMillis());
	}

	private UndoLog(RegistryKey<World> dimension, UUID build, long created) {
		this.dimension = dimension;
		this.build = build;
		this.created = created;
		// 0 rather than the creation time: the first batch of cells is written at once, then at the interval
		this.lastSave = 0;
	}

	public RegistryKey<World> dimension() {
		return dimension;
	}

	/** This build's id, also its file name after the start time. */
	public UUID buildId() {
		return build;
	}

	public long createdAt() {
		return created;
	}

	@Nullable
	UUID owner() {
		return owner;
	}

	/** Moves the start time after every earlier build's; only before the journal is named. */
	void notBefore(long earliest) {
		created = Math.max(created, earliest);
	}

	/** Marks this as the log of a rebuild that takes over {@code last}'s cells. */
	void replace(UndoLog last) {
		replaces = last.build;
	}

	@Nullable
	UUID replaces() {
		return replaces;
	}

	/** True once the journal holds everything taken over from the replaced build, so that one's file may go. */
	boolean tookOver() {
		return tookOver;
	}

	/** Remembers a cell of the replaced build that this one is going to write again. */
	void expect(Entry entry, String key) {
		unreached.put(entry.pos(), entry);
		unreachedKeys.put(entry.pos(), key);
	}

	/** The build ended: cells it gave back leave the journal too, and cells of the replaced build it did not reach join the log. */
	void settle() {
		if (settled) {
			return;
		}
		settled = true;
		if (dropped > 0) {
			final NbtCompound record = marker("dropped");
			record.putInt("at", droppedAt);
			record.putInt("count", dropped);
			record(record);
		}
		for (final Entry entry : List.copyOf(unreached.values())) {
			add(entry, unreachedKeys.get(entry.pos()));
		}
		flushNow();
	}

	/** Remembers whose build this is and names its journal under {@code root}; a no-op once attached. */
	void attach(File root, UUID owner) {
		if (this.owner != null) {
			return;
		}
		this.owner = owner;
		saveFailed = !UndoStore.begin(root, this);
		journalHeld();
	}

	/**
	 * Writes what the log already holds when it is attached, as a rebuild's log is filled with the kept cells, soil and rails
	 * before it has an owner. Encoded and appended a batch at a time: encoding a whole airport's site at once ran the
	 * server out of memory (884,240 cells, AirportMtrRebuildGameTests).
	 */
	private void journalHeld() {
		for (final Entry entry : unreached.values()) {
			batched(expected(cell(entry, unreachedKeys.get(entry.pos()))));
		}
		for (final Entry entry : entries) {
			batched(cell(entry, keys.get(entry.pos())));
		}
		for (final Map.Entry<BlockPos, BlockState> soil : coveredSoil.entrySet()) {
			batched(soil(soil.getKey(), soil.getValue()));
		}
		for (final Map.Entry<BlockPos, Integer> paint : previousPaint.entrySet()) {
			batched(paint(paint.getKey(), paint.getValue()));
		}
		for (final BlockPos stop : lifts) {
			batched(position("lift", stop));
		}
		for (final BlockPos node : railNodes) {
			batched(position("rail", node));
		}
		for (final long id : stations) {
			batched(station(id));
		}
		for (final AirportMtr.Ids ids : airports) {
			batched(airport(ids));
		}
		for (final String change : networks) {
			batched(network(change));
		}
		if (lineClick) {
			batched(marker("line_click"));
		}
		if (replaces != null) {
			tookOver = true;
			record(marker("took_over"));
		}
		flushNow();
	}

	private void batched(@Nullable NbtCompound record) {
		record(record);
		if (pending.size() >= SAVE_RECORDS) {
			flushNow();
		}
	}

	/** True once the log has a journal to write to; before that it records nothing, and {@link #attach} writes it all. */
	private boolean journaling() {
		return owner != null && !saveFailed;
	}

	@Nullable
	File file() {
		return file;
	}

	void file(File file) {
		this.file = file;
	}

	boolean started() {
		return started;
	}

	void started(boolean started) {
		this.started = started;
	}

	/** True when a restart would bring this log back as it is, so it need not stay in memory. */
	boolean onDisk() {
		return started && !saveFailed && !undone && pending.isEmpty() && file != null && file.exists();
	}

	public int size() {
		return entries.size();
	}

	public boolean isEmpty() {
		return entries.isEmpty();
	}

	/** Every cell in the log, as {@link BlockPos#asLong}. */
	void positions(java.util.function.LongConsumer cell) {
		for (final Entry entry : entries) {
			cell.accept(entry.pos().asLong());
		}
	}

	void add(Entry entry) {
		add(entry, null);
	}

	void add(Entry entry, @Nullable String key) {
		unreached.remove(entry.pos());
		entries.add(entry);
		if (key != null) {
			keys.remove(entry.pos());
			keys.put(entry.pos(), key);
		}
		if (journaling()) {
			record(cell(entry, key));
		}
	}

	/** What each written cell was written as, in write order; a rebuild at the same spot compares its plan with this. */
	Map<BlockPos, String> keys() {
		return keys;
	}

	/** Each cell's state before the build first wrote it, and the state its last write left. */
	Map<BlockPos, Entry> cells() {
		final Map<BlockPos, Entry> cells = new LinkedHashMap<>();
		for (final Entry entry : entries) {
			final Entry first = cells.get(entry.pos());
			cells.put(entry.pos(), new Entry(entry.pos(), first == null ? entry.previous() : first.previous(), entry.placed(),
					first == null ? entry.previousEntity() : first.previousEntity()));
		}
		return cells;
	}

	/** Covered soil carries over to the log of a rebuild at the same spot. */
	void copySoil(UndoLog from) {
		from.coveredSoil.forEach((pos, state) -> {
			if (coveredSoil.putIfAbsent(pos, state) == null && journaling()) {
				record(soil(pos, state));
			}
		});
	}

	/** Remembers soil that decays when covered, the first time the build writes above it. */
	void coverSoil(BlockPos pos, BlockState soil) {
		if (coveredSoil.putIfAbsent(pos, soil) == null && journaling()) {
			record(soil(pos, soil));
		}
	}

	/** Remembers the paint a cell held the first time the build paints it, so undo can put it back. */
	void coverPaint(BlockPos pos, int previous) {
		if (previousPaint.putIfAbsent(pos, previous) == null && journaling()) {
			record(paint(pos, previous));
		}
	}

	/** The paint {@code pos} held before the build painted it (0 for none), or null when the build never painted it. */
	@Nullable
	Integer previousPaint(BlockPos pos) {
		return previousPaint.get(pos);
	}

	/** Paint taken over by a rebuild at the same spot, as {@link #copySoil}: the first build's original stays. */
	void copyPaint(UndoLog from) {
		from.previousPaint.forEach((pos, value) -> {
			if (previousPaint.putIfAbsent(pos, value) == null && journaling()) {
				record(paint(pos, value));
			}
		});
	}

	/** The covered soil state at {@code pos}, or null. */
	BlockState coveredSoil(BlockPos pos) {
		return coveredSoil.get(pos);
	}

	void addLift(BlockPos stop) {
		lifts.add(stop);
		record(position("lift", stop));
	}

	/** How many MTR lifts the build formed (and undo will delete). */
	public int lifts() {
		return lifts.size();
	}

	/** The lifts' stops, once: undo deletes the lifts and forgets them. */
	List<BlockPos> takeLifts() {
		final List<BlockPos> taken = List.copyOf(lifts);
		lifts.clear();
		return taken;
	}

	void addRail(BlockPos a, BlockPos b) {
		railNodes.add(a);
		railNodes.add(b);
		record(position("rail", a));
		record(position("rail", b));
	}

	/** The nodes of the platform rails the build laid, once: undo removes the rails and forgets them. */
	List<BlockPos> takeRailNodes() {
		final List<BlockPos> taken = List.copyOf(railNodes);
		railNodes.clear();
		return taken;
	}

	/** Marks rail nodes the build placed as joined, and remembers them: undo frees them before it takes the blocks away. */
	public void connect(net.minecraft.server.world.ServerWorld world, List<BlockPos> nodes) {
		for (final BlockPos node : nodes) {
			MtrRails.connect(world, node);
			railNodes.add(node);
			record(position("rail", node));
		}
		flushNow();
	}

	public void addNetwork(String change) {
		networks.add(change);
		persist(network(change));
	}

	/** Marks the build as a line builder click. */
	public void markLineClick() {
		lineClick = true;
		record(marker("line_click"));
	}

	/** Whether a line builder click made this build, finished or not. */
	public boolean isLineClick() {
		return lineClick || !networks.isEmpty();
	}

	/** The changes to MTR's data, newest first, without removing them. */
	public List<String> peekNetworks() {
		final List<String> copy = new ArrayList<>(networks);
		java.util.Collections.reverse(copy);
		return copy;
	}

	/** The changes to MTR's data, newest first, once: undo takes them back and forgets them. */
	public List<String> takeNetworks() {
		final List<String> taken = new ArrayList<>(networks);
		java.util.Collections.reverse(taken);
		networks.clear();
		return taken;
	}

	/** Whether {@code pos} is a node of a platform rail the build laid. */
	boolean railNode(BlockPos pos) {
		return railNodes.contains(pos);
	}

	/** The rail nodes the build laid, still in the log. */
	List<BlockPos> railNodes() {
		return List.copyOf(railNodes);
	}

	/** A rebuild keeps the last build's platform rails (MTR routes use them) and its undo still removes them. */
	void copyRails(UndoLog last, Set<BlockPos> keep) {
		for (final BlockPos node : last.railNodes) {
			if (!keep.contains(node)) {
				continue;
			}
			railNodes.add(node);
			record(position("rail", node));
		}
	}

	/** @return false when undo already ran, so the caller deletes the station instead */
	boolean addStation(long id) {
		if (stationsTaken) {
			return false;
		}
		stations.add(id);
		persist(station(id));
		return true;
	}

	/** How many MTR stations the build added (and undo will delete). */
	public int stations() {
		return stations.size();
	}

	/** The added MTR stations' ids, once: undo deletes them and forgets them. */
	List<Long> takeStations() {
		final List<Long> taken = List.copyOf(stations);
		stations.clear();
		stationsTaken = true;
		return taken;
	}

	/** @return false when undo (or a rebuild) already took the airports, so the caller must not add this one to MTR */
	boolean addAirport(AirportMtr.Ids ids) {
		if (airportsTaken) {
			return false;
		}
		airports.add(ids);
		persist(airport(ids));
		return true;
	}

	/** True once undo or a rebuild took the airports: an MTR answer arriving after that adds nothing. */
	boolean airportsTaken() {
		return airportsTaken;
	}

	/** The airports' MTR ids, once: undo deletes them and forgets them. */
	List<AirportMtr.Ids> takeAirports() {
		final List<AirportMtr.Ids> taken = List.copyOf(airports);
		airports.clear();
		airportsTaken = true;
		return taken;
	}

	Entry last() {
		return entries.get(entries.size() - 1);
	}

	void removeLast() {
		entries.remove(entries.size() - 1);
		if (replaces != null && !settled) {
			dropped++;
			droppedAt = entries.size();
		} else {
			undone = true;
		}
	}

	// ---- the journal ------------------------------------------------------------------------------------------------

	/** A new record that did not fit the last batch; a record that cannot be encoded leaves the in-memory undo usable. */
	private void record(@Nullable NbtCompound record) {
		if (record != null && journaling()) {
			pending.add(record);
		}
	}

	/** Appends a late MTR answer at once; the rest of a batch is flushed by {@link #flush}. */
	private void persist(NbtCompound record) {
		record(record);
		flushNow();
	}

	/**
	 * Writes the records added since the last append when {@code force} is set, a second has passed or
	 * {@link #SAVE_RECORDS} arrived; the build calls it between batches, so a stopped server loses at most the last second of
	 * its undo. The first successful append with cells in it trims the player's history.
	 */
	void flush(boolean force) {
		final long now = System.currentTimeMillis();
		if (force || now - lastSave >= SAVE_INTERVAL_MS || pending.size() >= SAVE_RECORDS) {
			flushNow();
		}
	}

	/** Writes now for a late MTR answer (a station or airport id) that arrives after the build's last batch. */
	void persist() {
		flushNow();
	}

	/**
	 * Writes how far an undo got, when it is put aside for a newer build or the server stops with the world saved, so it goes on
	 * from there and leaves alone what a player put in the cells already taken back. Not written while the undo runs: after a
	 * crash the world may be older than the journal, and then the whole undo is repeated, which changes nothing twice.
	 */
	void saveUndone() {
		if (undone) {
			final NbtCompound record = marker("undone");
			record.putInt("left", entries.size());
			record(record);
			flushNow();
			undone = saveFailed;
		}
	}

	private void flushNow() {
		if (owner == null || saveFailed) {
			return;
		}
		if (pending.isEmpty()) {
			return;
		}
		if (UndoStore.append(this)) {
			pending.clear();
			lastSave = System.currentTimeMillis();
			if (!trimmed && !entries.isEmpty() && (replaces == null || tookOver)) {
				UndoStore.trim(this);
				trimmed = true;
			}
		} else {
			// a read-only or missing save folder: keep the undo in memory, do not retry every batch
			saveFailed = true;
		}
	}

	/** The records waiting to be appended; {@link UndoStore} writes and clears them. */
	List<NbtCompound> pending() {
		return pending;
	}

	// ---- records ----------------------------------------------------------------------------------------------------

	@Nullable
	private static NbtCompound cell(Entry entry, @Nullable String key) {
		final NbtElement previous = state(entry.previous());
		final NbtElement placed = state(entry.placed());
		if (previous == null || placed == null) {
			return null;
		}
		final NbtCompound cell = new NbtCompound();
		cell.putString("type", "cell");
		cell.putLong("pos", entry.pos().asLong());
		cell.put("previous", previous);
		cell.put("placed", placed);
		if (entry.previousEntity() != null) {
			cell.put("previous_entity", entry.previousEntity().copy());
		}
		if (key != null) {
			cell.putString("key", key);
		}
		return cell;
	}

	@Nullable
	private static NbtCompound soil(BlockPos pos, BlockState state) {
		final NbtElement encoded = state(state);
		if (encoded == null) {
			return null;
		}
		final NbtCompound soil = new NbtCompound();
		soil.putString("type", "soil");
		soil.putLong("pos", pos.asLong());
		soil.put("state", encoded);
		return soil;
	}

	private static NbtCompound marker(String type) {
		final NbtCompound record = new NbtCompound();
		record.putString("type", type);
		return record;
	}

	@Nullable
	private static NbtCompound expected(@Nullable NbtCompound cell) {
		if (cell != null) {
			cell.putString("type", "expected");
		}
		return cell;
	}

	private static NbtCompound paint(BlockPos pos, int value) {
		final NbtCompound record = new NbtCompound();
		record.putString("type", "paint");
		record.putLong("pos", pos.asLong());
		record.putInt("value", value);
		return record;
	}

	private static NbtCompound position(String type, BlockPos pos) {
		final NbtCompound record = new NbtCompound();
		record.putString("type", type);
		record.putLong("pos", pos.asLong());
		return record;
	}

	private static NbtCompound station(long id) {
		final NbtCompound record = new NbtCompound();
		record.putString("type", "station");
		record.putLong("id", id);
		return record;
	}

	/** In pieces: a string in NBT holds 65535 bytes. */
	private static NbtCompound network(String change) {
		final NbtCompound record = marker("network");
		final net.minecraft.nbt.NbtList parts = new net.minecraft.nbt.NbtList();
		for (int at = 0; at < change.length(); at += MAX_STRING) {
			parts.add(net.minecraft.nbt.NbtString.of(change.substring(at, Math.min(change.length(), at + MAX_STRING))));
		}
		record.put("change", parts);
		return record;
	}

	private static NbtCompound airport(AirportMtr.Ids ids) {
		final NbtCompound record = new NbtCompound();
		record.putString("type", "airport");
		record.putLongArray("platforms", ids.platforms());
		record.putLongArray("sidings", ids.sidings());
		record.putLong("route", ids.route());
		record.putLong("depot", ids.depot());
		return record;
	}

	/** The header that starts a build's journal. */
	NbtCompound header() {
		final NbtCompound header = new NbtCompound();
		header.putString("type", "header");
		header.putInt("version", 1);
		header.putString("dimension", dimension.getValue().toString());
		header.putUuid("build", build);
		header.putLong("created", created);
		if (owner != null) {
			header.putUuid("owner", owner);
		}
		if (replaces != null) {
			header.putUuid("replaces", replaces);
		}
		return header;
	}

	/** A log from its header, or null when the file is not a journal this version understands. */
	@Nullable
	static UndoLog fromHeader(NbtCompound header) {
		if (!"header".equals(header.getString("type")) || header.getInt("version") != 1
				|| !header.containsUuid("build") || !header.containsUuid("owner")) {
			return null;
		}
		final Identifier dimensionId = Identifier.tryParse(header.getString("dimension"));
		if (dimensionId == null) {
			return null;
		}
		final UndoLog log = new UndoLog(RegistryKey.of(RegistryKeys.WORLD, dimensionId), header.getUuid("build"), header.getLong("created"));
		log.owner = header.getUuid("owner");
		log.replaces = header.containsUuid("replaces") ? header.getUuid("replaces") : null;
		log.started = true;
		log.trimmed = true;
		return log;
	}

	/** Adds one journal record to this log; unknown record types are ignored, so a newer file still partly reads. */
	void apply(NbtCompound record) {
		switch (record.getString("type")) {
			case "cell" -> {
				final Entry entry = entry(record);
				if (entry != null) {
					unreached.remove(entry.pos());
					entries.add(entry);
					if (record.contains("key")) {
						keys.remove(entry.pos());
						keys.put(entry.pos(), record.getString("key"));
					}
				}
			}
			case "expected" -> {
				final Entry entry = entry(record);
				if (entry != null) {
					expect(entry, record.getString("key"));
				}
			}
			case "took_over" -> tookOver = true;
			case "line_click" -> lineClick = true;
			case "dropped" -> {
				final int at = Math.min(entries.size(), Math.max(0, record.getInt("at")));
				entries.subList(at, Math.min(entries.size(), at + Math.max(0, record.getInt("count")))).clear();
			}
			case "undone" -> {
				// undo takes the MTR parts first, all at once
				entries.subList(Math.min(entries.size(), Math.max(0, record.getInt("left"))), entries.size()).clear();
				lifts.clear();
				railNodes.clear();
				stations.clear();
				airports.clear();
				networks.clear();
			}
			case "network" -> {
				final StringBuilder change = new StringBuilder();
				record.getList("change", NbtElement.STRING_TYPE).forEach(part -> change.append(part.asString()));
				networks.add(change.toString());
			}
			case "soil" -> {
				final BlockState state = state(record.get("state"));
				if (state != null) {
					coveredSoil.put(BlockPos.fromLong(record.getLong("pos")), state);
				}
			}
			case "paint" -> previousPaint.putIfAbsent(BlockPos.fromLong(record.getLong("pos")), record.getInt("value"));
			case "lift" -> lifts.add(BlockPos.fromLong(record.getLong("pos")));
			case "rail" -> railNodes.add(BlockPos.fromLong(record.getLong("pos")));
			case "station" -> stations.add(record.getLong("id"));
			case "airport" -> airports.add(new AirportMtr.Ids(longs(record.getLongArray("platforms")),
					longs(record.getLongArray("sidings")), record.getLong("route"), record.getLong("depot")));
			default -> {
			}
		}
	}

	/** A cell record's entry, or null when it names a block that no longer exists. */
	@Nullable
	private static Entry entry(NbtCompound record) {
		final BlockState previous = state(record.get("previous"));
		final BlockState placed = state(record.get("placed"));
		return previous == null || placed == null ? null : new Entry(BlockPos.fromLong(record.getLong("pos")), previous, placed,
				record.contains("previous_entity") ? record.getCompound("previous_entity") : null);
	}

	private static List<Long> longs(long[] values) {
		final List<Long> list = new ArrayList<>(values.length);
		for (final long value : values) {
			list.add(value);
		}
		return list;
	}

	@Nullable
	private static NbtElement state(BlockState state) {
		return BlockState.CODEC.encodeStart(NbtOps.INSTANCE, state).result().orElse(null);
	}

	@Nullable
	private static BlockState state(@Nullable NbtElement nbt) {
		return nbt == null ? null : BlockState.CODEC.parse(NbtOps.INSTANCE, nbt).result().orElse(null);
	}
}
