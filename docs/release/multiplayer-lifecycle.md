# Multiplayer lifecycle release gate

Use a disposable world, one server or LAN host, and two clients. Do not exercise a development or release candidate against the only copy of a real world.

## Ownership and ordering

- Fabric player join, dimension changes, and respawn establish the Minecraft server thread as owner of transient rider physics and seat state. A newly logged-in native player owns its rides, even if it has the same UUID as a previous actor.
- Minecraft Mapping's packet receiver accepts work on Netty then submits it to the Minecraft server. Fabric's disconnect listener can run inline on Netty. Disconnect therefore enqueues a server task; it cannot safely edit either the Minecraft rider table or Core on that listener thread. The original MTR 4.0.5 Runnable and disconnect lambdas retain their existing bytecode targets for add-ons; the adapter attaches native player identity without replacing those callbacks.
- The Core simulation has separate transient client views and rider membership. A departure marker goes into the same FIFO as accepted requests; the generic simulation runnable queue drains too early. A dimension exit or logout clears the old view and ride, where a same-dimension respawn retains the view but clears the retired actor's ride. A presence check can retire only a view, not a ride.
- The client renders remote poses separately from server seat reservations. A seated actor's terminal transition explicitly clears the last observed pose in its old dimension, even if the tracking subscription has already disappeared. Only actors with an active sitting pose send that terminal packet; ordinary heartbeats keep their existing nearby/seatmate audience. Terminal cleanup is not a station dismount or a fare transaction. On relog, the odometer keeps the existing ticket and accumulated distance but seeds its next position on the server thread, not on the Netty disconnect listener.
- Data, ride, pose, and seat-booking dispatch may still reach the server queue after disconnect or respawn. An old native actor cannot submit them against its newer replacement, and a late disconnect cannot clear a replacement's current view or booking. This does not change seat-denial rules or establish records for future visits.

## Repeatable checks

| Test | Protected behavior |
| --- | --- |
| ClientSubscriptionsTest | Earlier Core requests cannot race past a departure marker; fresh same-tick views, valid later ride updates, another player, and other dimensions are preserved; presence does not force dismount. |
| ClientSubscriptionsGameTests rapidDimensionReturnReplacesOnlyTheDepartedSubscription | Actual Fabric callback and real pinned Core inbox; a quick return creates a new view without touching the observer. |
| ClientSubscriptionsGameTests crossDimensionRespawnRetiresOriginButKeepsDestination | Real event callback targeting the former world leaves destination views and peers untouched. |
| ClientSubscriptionsGameTests changingDimensionWhileMountedDoesNotCarryTheRide, respawningWhileMountedClearsTheOldRide, sameWorldRespawnKeepsViewButNotTheRetiredRide | Each terminal transition clears both the native ride record and the origin's Core rider membership while the neighbor remains mounted; only a same-world respawn retains the old view. |
| ClientSubscriptionsGameTests lateOldActorRetirementDoesNotTouchReplacementRide | Replacement native object reuses the old UUID; an old actor's retirement cannot remove its or the neighbor's ride. |
| Two Minecraft clients on the packaged JAR | Confirm server and observer agree after board, sit, explicit dismount, and sit again. Abruptly close the seated client with a GET_DATA already accepted; verify old view, Core ride, seat claim and observer pose all clear. Reconnect the same account with the observer continuously connected; require a new native actor, exactly one fresh view, and the same running service. Replay deferred previous-actor gameplay work in the isolated fixture and assert the replacement's and observer's state stays intact. Save and reopen the disposable world. |

Run the ordinary Fabric unit suite and the focused Minecraft tests with the same version/toolchain as release:

    sh gradlew setupFiles :fabric:test
    sh gradlew setupFiles :fabric:runGameTest -Pata.gametests=ClientSubscriptionsGameTests

The headless GameTest actor and inbox fixtures are intentionally different from real socket logins. Separately run the packaged-JAR two-client checklist. A receiver replay with ordinary packets is not proof of manually walking through a carriage's door, and it does not certify physical GPU performance or the previously separate denied-seat behavior.
