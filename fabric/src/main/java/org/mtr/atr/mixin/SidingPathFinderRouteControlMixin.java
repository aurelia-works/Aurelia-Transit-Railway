package org.mtr.atr.mixin;

import org.mtr.aurelia.route.RouteControlPlan;
import org.mtr.core.data.PathData;
import org.mtr.core.path.PathFindingBudget;
import org.mtr.core.path.SidingPathFinder;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * MTR rejects any intermediate path with fewer than two rails. A waypoint hop is exactly one rail (the chosen
 * waypoint rail), so when the pending finder chain includes one of those throw-away platforms this takes over the
 * same tick loop, inside the simulator's shared path finding budget, and accepts a single-rail hop. Everything else behaves like the core method.
 */
@Mixin(value = SidingPathFinder.class, remap = false)
public abstract class SidingPathFinderRouteControlMixin {

	@Inject(method = "findPathTick", at = @At("HEAD"), cancellable = true)
	private static void atr$findPathTick(ObjectArrayList path, ObjectArrayList sidingPathFinders, long cruisingAltitude, Runnable callbackSuccess, BiConsumer callbackFail, CallbackInfo callback) {
		if (sidingPathFinders.isEmpty()) {
			return;
		}

		boolean hasWaypointHop = false;
		for (int i = 0; i < sidingPathFinders.size(); i++) {
			final SidingPathFinder<?, ?, ?, ?> finder = (SidingPathFinder<?, ?, ?, ?>) sidingPathFinders.get(i);
			if (isWaypointHop(finder)) {
				hasWaypointHop = true;
				break;
			}
		}
		if (!hasWaypointHop) {
			return;
		}
		callback.cancel();

		// Shares the simulator's one path finding budget per tick with every other depot and siding,
		// even when the front finder is a synthetic waypoint hop backed by WaypointData (whose own budget is null).
		PathFindingBudget sharedBudget = null;
		for (int i = 0; i < sidingPathFinders.size(); i++) {
			sharedBudget = ((SidingPathFinderAccessor) sidingPathFinders.get(i)).atr$getPathFindingBudget();
			if (sharedBudget != null) {
				break;
			}
		}
		final Supplier<Boolean> step = () -> {
			final SidingPathFinder<?, ?, ?, ?> finder = (SidingPathFinder<?, ?, ?, ?>) sidingPathFinders.get(0);
			final ObjectArrayList<PathData> tempPath = ((SidingPathFinderAccessor) (Object) finder).atr$tick(cruisingAltitude);

			if (tempPath != null) {
				final boolean waypointHop = isWaypointHop(finder);
				if (tempPath.size() < (waypointHop ? 1 : 2)) {
					sidingPathFinders.clear();
					path.clear();
					RouteControlPlan.failed(finder.startSavedRail.getId());
					RouteControlPlan.failed(finder.endSavedRail.getId());
					callbackFail.accept(finder.startSavedRail, finder.endSavedRail);
					return Boolean.TRUE;
				}

				if (SidingPathFinder.overlappingPaths(path, tempPath)) {
					tempPath.remove(0);
				}
				path.addAll(tempPath);
				sidingPathFinders.remove(0);
				if (sidingPathFinders.isEmpty()) {
					callbackSuccess.run();
					return Boolean.TRUE;
				}
			}
			return null;
		};
		if (sharedBudget != null) {
			sharedBudget.loop(step);
		} else {
			SidingPathFinder.loopWithinBudget(sidingPathFinders, step);
		}
	}

	private static boolean isWaypointHop(SidingPathFinder<?, ?, ?, ?> finder) {
		return RouteControlPlan.isWaypointPlatform(finder.startSavedRail.getId()) || RouteControlPlan.isWaypointPlatform(finder.endSavedRail.getId());
	}
}
