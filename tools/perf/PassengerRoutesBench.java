import org.mtr.mod.passenger.PassengerRoutes;
import org.mtr.mod.passenger.PassengerRoutesBefore;
import org.mtr.mod.passenger.PassengerNetwork;

import java.lang.management.ManagementFactory;
import java.util.*;

/** Run with passenger_routes.py: actual route-builder classes from two revisions, no Minecraft required. */
public final class PassengerRoutesBench {
    record Network(Map<Long, Long> platforms, Map<Long, long[]> direct) {}
    static volatile Object sink;
    static final com.sun.management.ThreadMXBean ALLOC = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    static Network network(int stations, int lines, int stops, boolean separate, long seed) {
        final Random random = new Random(seed);
        final Map<Long, Long> platforms = new LinkedHashMap<>();
        final Map<Long, long[]> direct = new LinkedHashMap<>();
        long id = 10_000;
        for (int line = 0; line < lines; line++) {
            int first = separate ? (line % 2) * stations / 2 : 0, count = separate ? stations / 2 : stations;
            final List<Long> selected = new ArrayList<>();
            for (long station = first; station < first + count; station++) selected.add(station);
            Collections.shuffle(selected, random);
            final List<Long> route = selected.subList(0, Math.min(stops, count));
            for (int direction = 0; direction < 2; direction++) {
                for (int i = 0; i < route.size() - 1; i++) {
                    platforms.put(id, route.get(i));
                    direct.put(id++, route.subList(i + 1, route.size()).stream().mapToLong(Long::longValue).toArray());
                }
                Collections.reverse(route);
            }
        }
        return new Network(platforms, direct);
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void compare(Network network, int changes) {
        var before = PassengerRoutesBefore.build(network.platforms, network.direct, changes);
        var after = PassengerRoutes.build(network.platforms, network.direct, changes);
        final Set<Long> stations = new HashSet<>(network.platforms.values());
        network.direct.values().forEach(list -> { for (long id : list) stations.add(id); });
        check(before.destinationsByPlatform().keySet().equals(after.destinationsByPlatform().keySet()), "platform keys");
        for (long platform : network.direct.keySet()) {
            // The array order matters: seed-based passenger selection indexes this exact array.
            check(Arrays.equals(before.destinations(platform), after.destinations(platform)), "destinations " + platform);
            for (long dest : stations) check(before.firstLeg(platform, dest) == after.firstLeg(platform, dest), "first leg " + platform + " -> " + dest);
        }
        for (long station : stations) for (long dest : stations) {
            var a = before.leg(station, dest);
            var b = after.leg(station, dest);
            check(a == null ? b == null : b != null && a.platformId() == b.platformId() && a.stationId() == b.stationId(), "leg " + station + " -> " + dest);
        }
    }

    static void transferScenario() {
        var routes = PassengerRoutes.build(Map.of(10L, 1L, 20L, 2L, 21L, 2L), Map.of(10L, new long[]{2L}, 20L, new long[]{3L}, 21L, new long[]{3L}), 2);
        var settings = new PassengerNetwork.Settings(true, 15, 50, 100, 4);
        var n = new PassengerNetwork();
        n.spawn(10, routes, 1, settings, 0, new Random(5));
        check(n.total() == 15, "spawn count");
        check(n.exchange(100, 10, 1, Set.of(2L), 1, settings, false, routes, 0).boarded() == 0, "closed doors");
        for (int i = 0; i < 20; i++) {
            n.exchange(100, 10, 1, Set.of(2L), 1, settings, true, routes, 0);
            n.exchange(100, 20, 2, Set.of(), 1, settings, true, routes, 0);
        }
        check(n.waitingAt(20) + n.waitingAt(21) > 0, "transfer riders missing");
        for (int i = 0; i < 20; i++) for (long platform : new long[]{20, 21}) {
            n.exchange(platform + 100, platform, 2, Set.of(3L), 1, settings, true, routes, 0);
            n.exchange(platform + 100, 30, 3, Set.of(), 1, settings, true, routes, 0);
        }
        check(n.total() == 0, "passengers stranded: " + n.total());
    }

    static long[] measure(Network n, int changes, boolean before) {
        long bytes = ALLOC.getCurrentThreadAllocatedBytes();
        long cpu = ALLOC.getCurrentThreadCpuTime();
        long start = System.nanoTime();
        sink = before ? PassengerRoutesBefore.build(n.platforms, n.direct, changes) : PassengerRoutes.build(n.platforms, n.direct, changes);
        return new long[]{System.nanoTime() - start, ALLOC.getCurrentThreadAllocatedBytes() - bytes, ALLOC.getCurrentThreadCpuTime() - cpu};
    }

    static long median(long[] samples) { Arrays.sort(samples); return samples[samples.length / 2]; }

    public static void main(String[] args) {
        // Repeated stations, sparse and disconnected routes, tied first legs, missing station-of-platform and duplicate stops.
        int checks = 0;
        for (int seed = 0; seed < 120; seed++) {
            Random random = new Random(seed);
            Map<Long, Long> p = new LinkedHashMap<>(); Map<Long, long[]> d = new LinkedHashMap<>();
            for(long id = 0; id < 30; id++) {
                if(random.nextBoolean()) p.put(id, (long) random.nextInt(12) - 4);
                d.put(id, random.longs(random.nextInt(10), -4, 12).toArray());
            }
            Network n = new Network(p, d);
            for (int changes = 0; changes <= 3; changes++) { compare(n, changes); checks++; }
        }
        transferScenario();
        System.out.println(checks + " exact route/leg/order comparisons + scripted passenger transfer passed");
        int[][] cases = {{24,5,8,0}, {120,20,24,0}, {180,36,40,0}, {180,36,35,1}};
        for (int[] c : cases) {
            Network n = network(c[0], c[1], c[2], c[3] != 0, 123);
            for (int changes : new int[]{0, 2}) {
                compare(n, changes);
                long[][] times = new long[2][11], bytes = new long[2][11], cpu = new long[2][11];
                for (int k = -6; k < 11; k++) {
                    for (int order = 0; order < 2; order++) {
                        int variant = (k + order) & 1;
                        long[] sample = measure(n, changes, variant == 0);
                        if (k >= 0) { times[variant][k] = sample[0]; bytes[variant][k] = sample[1]; cpu[variant][k] = sample[2]; }
                    }
                }
                System.out.printf(Locale.ROOT, "stations=%d lines=%d stops=%d disconnected=%d changes=%d: median wall %.3f -> %.3f ms, CPU %.3f -> %.3f ms, allocation %.3f -> %.3f MiB%n", c[0], c[1], c[2], c[3], changes, median(times[0])/1e6, median(times[1])/1e6, median(cpu[0])/1e6, median(cpu[1])/1e6, median(bytes[0])/1048576.0, median(bytes[1])/1048576.0);
            }
        }
    }
}
