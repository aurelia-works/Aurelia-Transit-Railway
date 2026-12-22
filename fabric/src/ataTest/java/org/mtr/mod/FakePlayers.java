package org.mtr.mod;

import com.mojang.authlib.GameProfile;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.MinecraftDedicatedServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.GameMode;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** A server and players that hold only what the network handlers read, made without starting a server. */
public final class FakePlayers {

	private static final Unsafe UNSAFE = unsafe();

	private FakePlayers() {
	}

	/** Thrown when a handler looks up the world, which it does only to change what the world saves. */
	public static final class ReachedTheWorld extends RuntimeException {
	}

	/** Queues what it is asked to run, as the real server does when another thread asks. */
	public static final class Server extends MinecraftDedicatedServer {

		private Deque<Runnable> queued;
		private Set<UUID> operators;

		private Server() {
			super(null, null, null, null, null, null, null, null);
		}

		@Override
		public void execute(Runnable task) {
			synchronized (queued) {
				queued.add(task);
			}
		}

		/** Level 2 for an operator; everyone else is a plain player, as on a dedicated server. */
		@Override
		public int getPermissionLevel(GameProfile profile) {
			return operators.contains(profile.getId()) ? 2 : 0;
		}

		public void runQueued() {
			synchronized (queued) {
				while (!queued.isEmpty()) {
					queued.poll().run();
				}
			}
		}
	}

	public static Server server() {
		final Server server = make(Server.class);
		server.queued = new ArrayDeque<>();
		server.operators = new HashSet<>();
		set(MinecraftServer.class, server, "worlds", new HashMap<>() {
			@Override
			public Object get(Object key) {
				throw new ReachedTheWorld();
			}
		});
		return server;
	}

	/** A plain ServerPlayerEntity, not a subclass: its constructor differs between 1.20.1 and 1.20.4, and both builds compile this. */
	public static ServerPlayerEntity player(Server server, GameMode gameMode, boolean operator) {
		final ServerPlayerEntity player = make(ServerPlayerEntity.class);
		final UUID id = UUID.randomUUID();
		if (operator) {
			server.operators.add(id);
		}
		final ServerPlayerInteractionManager interactionManager = make(ServerPlayerInteractionManager.class);
		set(ServerPlayerInteractionManager.class, interactionManager, "gameMode", gameMode);
		set(ServerPlayerEntity.class, player, "interactionManager", interactionManager);
		set(ServerPlayerEntity.class, player, "server", server);
		set(Entity.class, player, "uuid", id);
		set(Entity.class, player, "world", make(ServerWorld.class));
		set(PlayerEntity.class, player, "gameProfile", new GameProfile(id, "player"));
		set(PlayerEntity.class, player, "inventory", new PlayerInventory(player));
		return player;
	}

	public static ServerPlayNetworkHandler handler(ServerPlayerEntity player) {
		final ServerPlayNetworkHandler handler = make(ServerPlayNetworkHandler.class);
		set(ServerPlayNetworkHandler.class, handler, "player", player);
		return handler;
	}

	@SuppressWarnings("unchecked")
	static <T> T make(Class<T> type) {
		try {
			return (T) UNSAFE.allocateInstance(type);
		} catch (InstantiationException e) {
			throw new AssertionError(e);
		}
	}

	static void set(Class<?> owner, Object target, String name, Object value) {
		try {
			UNSAFE.putObject(target, UNSAFE.objectFieldOffset(owner.getDeclaredField(name)), value);
		} catch (NoSuchFieldException e) {
			throw new AssertionError(e);
		}
	}

	private static Unsafe unsafe() {
		try {
			final Field field = Unsafe.class.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			return (Unsafe) field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
