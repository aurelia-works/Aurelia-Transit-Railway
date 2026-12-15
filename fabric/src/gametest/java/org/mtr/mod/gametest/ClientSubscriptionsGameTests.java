package org.mtr.mod.gametest;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTask;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.world.World;
import org.mtr.core.data.Client;
import org.mtr.core.data.Position;
import org.mtr.core.operation.DataRequest;
import org.mtr.core.operation.DataResponse;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.serializer.WriterBase;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.servlet.QueueObject;
import org.mtr.core.simulation.Simulator;
import org.mtr.mod.Init;
import org.mtr.mod.engine.ClientSubscriptions;
import org.mtr.mod.engine.MtrSimulators;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Actual Fabric lifecycle callbacks and Core inboxes, using local synthetic players rather than network logins. */
public final class ClientSubscriptionsGameTests implements FabricGameTest {

	private static final SerializedDataBase FENCE = new SerializedDataBase() {
		@Override
		public void updateData(ReaderBase readerBase) {
		}

		@Override
		public void serializeData(WriterBase writerBase) {
		}
	};

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
	public void rapidDimensionReturnReplacesOnlyTheDepartedSubscription(TestContext context) {
		final Fixture f = fixture(context);
		final var oldClient = request(f.homeSim(), f.uuid());
		final var peer = request(f.homeSim(), f.peer());
		final var result = CompletableFuture.allOf(oldClient, peer).thenCompose(ignored -> onServer(f.home().getServer(), () -> {
			check(oldClient.join() != null && peer.join() != null, "initial subscribers missing");
			final var queuedBeforeDeparture = request(f.homeSim(), f.uuid());
			final var player = new ServerPlayerEntity(f.home().getServer(), f.away(), f.profile());
			ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.invoker().afterChangeWorld(player, f.home(), f.away());
			final var absent = observe(f.homeSim(), f.uuid());
			player.setServerWorld(f.home());
			ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.invoker().afterChangeWorld(player, f.away(), f.home());
			final var returned = request(f.homeSim(), f.uuid());
			final var peerAfter = observe(f.homeSim(), f.peer());
			return CompletableFuture.allOf(queuedBeforeDeparture, absent, returned, peerAfter).thenRun(() -> {
				check(queuedBeforeDeparture.join() == oldClient.join(), "older request ran after cleanup");
				check(absent.join() == null, "origin subscriber survived departure");
				check(returned.join() != null && returned.join() != oldClient.join(), "rapid return did not create a fresh view");
				check(peerAfter.join() == peer.join(), "the peer lost its subscription");
			});
		}));
		finish(context, f, result);
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
	public void crossDimensionRespawnRetiresOriginButKeepsDestination(TestContext context) {
		final Fixture f = fixture(context);
		final var oldClient = request(f.awaySim(), f.uuid());
		final var destination = request(f.homeSim(), f.uuid());
		final var peer = request(f.homeSim(), f.peer());
		final var result = CompletableFuture.allOf(oldClient, destination, peer).thenCompose(ignored -> onServer(f.home().getServer(), () -> {
			check(oldClient.join() != null && destination.join() != null && peer.join() != null, "initial subscribers missing");
			final var queuedBeforeRespawn = request(f.awaySim(), f.uuid());
			final var previous = new ServerPlayerEntity(f.home().getServer(), f.away(), f.profile());
			final var replacement = new ServerPlayerEntity(f.home().getServer(), f.home(), f.profile());
			ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(previous, replacement, false);
			final var absent = observe(f.awaySim(), f.uuid());
			final var homeAfter = observe(f.homeSim(), f.uuid());
			final var peerAfter = observe(f.homeSim(), f.peer());
			return CompletableFuture.allOf(queuedBeforeRespawn, absent, homeAfter, peerAfter).thenRun(() -> {
				check(queuedBeforeRespawn.join() == oldClient.join(), "older request ran after respawn cleanup");
				check(absent.join() == null, "old dimension kept the respawned player");
				check(homeAfter.join() == destination.join(), "respawn removed its destination subscription");
				check(peerAfter.join() == peer.join(), "respawn damaged the peer subscription");
			});
		}));
		finish(context, f, result);
	}

	/** A change of world must retire physics and the Core seat, not just hide the player's client view. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
	public void changingDimensionWhileMountedDoesNotCarryTheRide(TestContext context) {
		testMountedTransition(context, RideEnd.WORLD);
	}

	/** Death replaces the native entity; the old entity's no-gravity/riding bookkeeping must disappear. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
	public void respawningWhileMountedClearsTheOldRide(TestContext context) {
		testMountedTransition(context, RideEnd.RESPAWN);
	}

	/** A local respawn keeps the client's train view, but never the retired entity's ride. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
	public void sameWorldRespawnKeepsViewButNotTheRetiredRide(TestContext context) {
		testMountedTransition(context, RideEnd.SAME_WORLD_RESPAWN);
	}

	/**
	 * A retired entity cannot remove the replacement's server physics record even though
	 * the UUID is reused. Real loopback disconnect/reconnect is exercised separately.
	 */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
	public void lateOldActorRetirementDoesNotTouchReplacementRide(TestContext context) {
		final var f = fixture(context);
		final var previous = new org.mtr.mapping.holder.ServerPlayerEntity(
				new ServerPlayerEntity(f.home().getServer(), f.home(), f.profile()));
		final var replacement = new org.mtr.mapping.holder.ServerPlayerEntity(
				new ServerPlayerEntity(f.home().getServer(), f.home(), f.profile()));
		final var neighbor = new org.mtr.mapping.holder.ServerPlayerEntity(
				new ServerPlayerEntity(f.home().getServer(), f.home(), new GameProfile(f.peer(), "atr-neighbor")));
		try {
			Init.updateRidingEntity(previous, false);
			Init.updateRidingEntity(neighbor, false);
			check(Init.isRiding(f.uuid()), "old ride never started");
			Init.resetRidingEntityOnJoin(replacement);
			check(!Init.isRiding(f.uuid()), "new connection carried previous riding state");
			Init.updateRidingEntity(replacement, false);
			Init.retireRidingEntity(previous);
			check(Init.isRiding(f.uuid()), "late old actor removed replacement ride");
			check(Init.isRiding(f.peer()), "late old actor removed unrelated rider");
			context.complete();
		} finally {
			Init.retireRidingEntity(replacement);
			Init.retireRidingEntity(neighbor);
		}
	}

	private static void testMountedTransition(TestContext context, RideEnd end) {
		final Fixture f = fixture(context);
		// Nonzero throwaway fixture IDs: this tests the real pinned Core ride map, not whether
		// a client can reach a door collision box. The two-client replay covers loaded trains.
		final long ownVehicle = 1204;
		final long peerVehicle = 763;
		final var actor = new ServerPlayerEntity(f.home().getServer(), f.home(), f.profile());
		final var other = new ServerPlayerEntity(f.home().getServer(), f.home(), new GameProfile(f.peer(), "atr-test-peer"));
		Init.updateRidingEntity(new org.mtr.mapping.holder.ServerPlayerEntity(actor), false);
		Init.updateRidingEntity(new org.mtr.mapping.holder.ServerPlayerEntity(other), false);
		final var client = request(f.homeSim(), f.uuid());
		final var seeded = onCore(f.homeSim(), () -> {
			f.homeSim().ride(f.uuid(), ownVehicle);
			f.homeSim().ride(f.peer(), peerVehicle);
		});
		final var observed = CompletableFuture.allOf(client, seeded).thenCompose(ignored ->
				onServer(f.home().getServer(), () -> {
					check(client.join() != null, "rider never subscribed");
					check(Init.isRiding(f.uuid()) && Init.isRiding(f.peer()), "mounted state was not established");
					if (end == RideEnd.WORLD) {
						actor.setServerWorld(f.away());
						ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.invoker().afterChangeWorld(actor, f.home(), f.away());
					} else {
						final ServerWorld destination = end == RideEnd.RESPAWN ? f.away() : f.home();
						final var replacement = new ServerPlayerEntity(f.home().getServer(), destination, f.profile());
						ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(actor, replacement, false);
					}
					final boolean stillRidingInMinecraft = Init.isRiding(f.uuid());
					final boolean peerInMinecraft = Init.isRiding(f.peer());
					return onCore(f.homeSim(), () -> {
						check(!f.homeSim().isRiding(f.uuid(), ownVehicle),
								end + " left the departed rider on the old simulator");
						check(!stillRidingInMinecraft, end + " left the retired Minecraft riding state");
						check(peerInMinecraft && f.homeSim().isRiding(f.peer(), peerVehicle),
								end + " cleared an unrelated player's ride");
						check((lookup(f.homeSim(), f.uuid()) == client.join()) == (end == RideEnd.SAME_WORLD_RESPAWN),
								end + " did not preserve the correct client view");
					});
				}));
		finish(context, f, observed, () -> {
			Init.retireRidingEntity(new org.mtr.mapping.holder.ServerPlayerEntity(actor));
			Init.retireRidingEntity(new org.mtr.mapping.holder.ServerPlayerEntity(other));
			onCore(f.homeSim(), () -> {
				f.homeSim().stopRiding(f.uuid());
				f.homeSim().stopRiding(f.peer());
			});
		});
	}

	private static CompletableFuture<Void> onCore(Simulator simulator, Runnable callback) {
		final var result = new CompletableFuture<Void>();
		simulator.sendMessageC2S(new QueueObject("atr_gametest:rider_fence", FENCE, ignored -> {
			try {
				callback.run();
				result.complete(null);
			} catch (RuntimeException | Error error) {
				result.completeExceptionally(error);
			}
		}, SerializedDataBase.class));
		return result;
	}

	private enum RideEnd { WORLD, RESPAWN, SAME_WORLD_RESPAWN }

	private static Fixture fixture(TestContext context) {
		final ServerWorld home = context.getWorld();
		final ServerWorld away = home.getServer().getWorld(World.NETHER);
		check(away != null && away != home, "the game-test server must load the Nether");
		return new Fixture(home, away, simulator(home), simulator(away),
				new GameProfile(UUID.randomUUID(), "atr-subscription"), UUID.randomUUID());
	}

	private static Simulator simulator(ServerWorld world) {
		final String id = Init.getWorldId(new org.mtr.mapping.holder.World(world));
		return Objects.requireNonNull(MtrSimulators.get(), "simulation not started").stream()
				.filter(simulator -> simulator.dimension.equals(id)).findFirst().orElseThrow();
	}

	private static CompletableFuture<Client> request(Simulator simulator, UUID uuid) {
		final var client = new CompletableFuture<Client>();
		simulator.sendMessageC2S(new QueueObject(OperationProcessor.GET_DATA, new DataRequest(uuid, new Position(0, 64, 0), 64),
				ignored -> client.complete(lookup(simulator, uuid)), DataResponse.class));
		return client;
	}

	private static CompletableFuture<Client> observe(Simulator simulator, UUID uuid) {
		final var client = new CompletableFuture<Client>();
		simulator.sendMessageC2S(new QueueObject("atr_gametest:observe", FENCE,
				ignored -> client.complete(lookup(simulator, uuid)), SerializedDataBase.class));
		return client;
	}

	private static Client lookup(Simulator simulator, UUID uuid) {
		return simulator.clients.stream().filter(client -> client.uuid.equals(uuid)).findFirst().orElse(null);
	}

	private static CompletableFuture<Void> onServer(MinecraftServer server, Supplier<CompletableFuture<Void>> action) {
		final var dispatched = new CompletableFuture<CompletableFuture<Void>>();
		server.send(new ServerTask(server.getTicks(), () -> {
			try {
				dispatched.complete(action.get());
			} catch (RuntimeException | Error error) {
				dispatched.completeExceptionally(error);
			}
		}));
		return dispatched.thenCompose(result -> result);
	}

	private static void finish(TestContext context, Fixture f, CompletableFuture<Void> result) {
		finish(context, f, result, () -> {});
	}

	private static void finish(TestContext context, Fixture f, CompletableFuture<Void> result, Runnable cleanup) {
		context.runAtEveryTick(() -> {
			if (result.isDone()) {
				try {
					result.join();
					context.complete();
				} finally {
					ClientSubscriptions.forget(f.home(), f.uuid());
					ClientSubscriptions.forget(f.away(), f.uuid());
					ClientSubscriptions.forget(f.home(), f.peer());
					cleanup.run();
				}
			}
		});
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}

	private record Fixture(ServerWorld home, ServerWorld away, Simulator homeSim, Simulator awaySim,
						   GameProfile profile, UUID peer) {
		UUID uuid() {
			return profile.getId();
		}
	}
}
