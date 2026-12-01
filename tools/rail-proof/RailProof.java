import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.RailMath;
import org.mtr.core.tool.Angle;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Places MTR's default 3D rail model (rail.obj, repeat interval 0.5) along real RailMath curves two ways and compares them:
 * - before: RenderRails' per-frame transform (translate to the piece's middle relative to the camera, then rotate Y, X, Z in degrees);
 * - after: RailDrawCache.modelMatrix (relative to the 16x16 cell's origin, baked once) followed by the draw-time translate
 *   from the cell origin to the camera.
 * Writes both as OBJ (the after one grouped by cell) and prints the largest gap between the two.
 */
public final class RailProof {
	static final double INTERVAL = 0.5, Y_OFFSET = 0;
	static final double CAM_X = 1000.3, CAM_Y = 70.6, CAM_Z = -2000.2; // a camera far from 0,0 like a real world
	static final List<float[]> MODEL_V = new ArrayList<>();
	static final List<int[]> MODEL_F = new ArrayList<>();

	public static void main(String[] args) throws Exception {
		for (String line : Files.readAllLines(Path.of(args[0]))) {
			final String[] p = line.trim().split("\\s+");
			if (p[0].equals("v")) MODEL_V.add(new float[]{Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])});
			if (p[0].equals("f")) { final int[] f = new int[p.length - 1]; for (int i = 1; i < p.length; i++) f[i - 1] = Integer.parseInt(p[i].split("/")[0]); MODEL_F.add(f); }
		}
		final Map<String, RailMath> rails = new LinkedHashMap<>();
		rails.put("curve", new RailMath(new Position(1000, 64, -2040), Angle.E, new Position(1040, 64, -2000), Angle.S, Rail.Shape.QUADRATIC, 0));
		rails.put("bend to 45 degrees", new RailMath(new Position(1000, 64, -1990), Angle.E, new Position(1056, 64, -1966), Angle.SE, Rail.Shape.QUADRATIC, 0));
		rails.put("slope", new RailMath(new Position(1000, 64, -1960), Angle.E, new Position(1060, 70, -1960), Angle.E, Rail.Shape.QUADRATIC, 0));
		final Path out = Path.of(args[1]);
		try (PrintWriter before = new PrintWriter(out.resolve("before.obj").toFile()); PrintWriter after = new PrintWriter(out.resolve("after.obj").toFile()); PrintWriter stats = new PrintWriter(out.resolve("stats.txt").toFile())) {
			int[] baseB = {1}, baseA = {1};
			double worst = 0; int totalPieces = 0; final Set<Long> allCells = new HashSet<>();
			for (Map.Entry<String, RailMath> e : rails.entrySet()) {
				final List<double[]> pieces = new ArrayList<>();
				e.getValue().render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> pieces.add(new double[]{x1, z1, x3, z3, y1, y2}), INTERVAL, 0, 0);
				// cells as RailDrawCache makes them: keyed by each piece's start, origin Y = floor of the lowest start
				final Map<Long, List<double[]>> cells = new LinkedHashMap<>();
				for (double[] p : pieces) cells.computeIfAbsent(key(p[0], p[1]), k -> new ArrayList<>()).add(p);
				double railWorst = 0;
				for (Map.Entry<Long, List<double[]>> c : cells.entrySet()) {
					final double originX = Math.floorDiv(c.getKey() >> 32, 1) * 16.0, originZ = (int) (long) c.getKey() * 16.0;
					double minY = Double.MAX_VALUE; for (double[] p : c.getValue()) minY = Math.min(minY, p[4]);
					final double originY = Math.floor(minY);
					after.printf("o %s_cell_%d_%d%n", e.getKey(), (int) (c.getKey() >> 32), (int) (long) c.getKey());
					for (double[] p : c.getValue()) {
						final Matrix4f old = oldMatrix(p);
						final Matrix4f baked = new Matrix4f(); modelMatrix(baked, originX, originY, originZ, p);
						final Matrix4f drawn = new Matrix4f().translation((float) (originX - CAM_X), (float) (originY - CAM_Y), (float) (originZ - CAM_Z));
						before.printf("o %s_piece%n", e.getKey());
						for (float[] v : MODEL_V) {
							final Vector3f a = old.transformPosition(new Vector3f(v[0], v[1], v[2]));
							// RailMeshBuilder stores the baked position as floats; the draw adds the cell's translate
							final Vector3f bakedV = baked.transformPosition(new Vector3f(v[0], v[1], v[2]));
							final Vector3f b = drawn.transformPosition(new Vector3f(bakedV));
							railWorst = Math.max(railWorst, a.distance(b));
							before.printf(Locale.ROOT, "v %.5f %.5f %.5f%n", a.x + CAM_X, a.y + CAM_Y, a.z + CAM_Z);
							after.printf(Locale.ROOT, "v %.5f %.5f %.5f%n", b.x + CAM_X, b.y + CAM_Y, b.z + CAM_Z);
						}
						for (int[] f : MODEL_F) { before.print("f"); after.print("f"); for (int i : f) { before.print(" " + (i + baseB[0] - 1)); after.print(" " + (i + baseA[0] - 1)); } before.println(); after.println(); }
						baseB[0] += MODEL_V.size(); baseA[0] += MODEL_V.size();
					}
					allCells.add(c.getKey());
				}
				totalPieces += pieces.size();
				worst = Math.max(worst, railWorst);
				stats.printf(Locale.ROOT, "%s: %d pieces in %d cells, largest gap %.6f blocks%n", e.getKey(), pieces.size(), cells.size(), railWorst);
			}
			stats.printf(Locale.ROOT, "all: %d pieces in %d cells, %d model vertices each, largest gap %.6f blocks (%.4f mm)%n", totalPieces, allCells.size(), MODEL_V.size(), worst, worst * 1000);
		}
		System.out.print(Files.readString(out.resolve("stats.txt")));
	}

	static long key(double x, double z) { return (Math.floorDiv((long) Math.floor(x), 16) << 32) | (Math.floorDiv((long) Math.floor(z), 16) & 0xFFFFFFFFL); }

	/** RenderRails before #238: StoredMatrixTransformations' translate (relative to the camera), then the three rotations. */
	static Matrix4f oldMatrix(double[] p) {
		final double x1 = p[0], z1 = p[1], x3 = p[2], z3 = p[3], y1 = p[4], y2 = p[5];
		final boolean flip = false;
		final double differenceX = x3 - x1, differenceZ = z3 - z1;
		final double yaw = Math.atan2(differenceZ, differenceX);
		final double pitch = Math.atan2(y2 - y1, Math.sqrt(differenceX * differenceX + differenceZ * differenceZ));
		return new Matrix4f().translation((float) ((x1 + x3) / 2 - CAM_X), (float) ((y1 + y2) / 2 + Y_OFFSET - CAM_Y), (float) ((z1 + z3) / 2 - CAM_Z))
				.rotateY((float) (Math.PI / 2 - yaw + (flip ? Math.PI : 0)))
				.rotateX((float) (Math.PI - pitch * (flip ? -1 : 1)))
				.rotateZ((float) Math.toRadians((float) ((x1 * z1) % 10) / 100));
	}

	/** RailDrawCache.Layer.modelMatrix from #238, copied as is. */
	static void modelMatrix(Matrix4f matrix, double originX, double originY, double originZ, double[] p) {
		final double x1 = p[0], z1 = p[1], x3 = p[2], z3 = p[3], y1 = p[4], y2 = p[5];
		final boolean flip = false; final double modelYOffset = Y_OFFSET;
		final double differenceX = x3 - x1;
		final double differenceZ = z3 - z1;
		final double yaw = Math.atan2(differenceZ, differenceX);
		final double pitch = Math.atan2(y2 - y1, Math.sqrt(differenceX * differenceX + differenceZ * differenceZ));
		final float roll = (float) ((x1 * z1) % 10) / 100;
		matrix.translation((float) ((x1 + x3) / 2 - originX), (float) ((y1 + y2) / 2 + modelYOffset - originY), (float) ((z1 + z3) / 2 - originZ))
				.rotateY((float) (Math.PI / 2 - yaw + (flip ? Math.PI : 0)))
				.rotateX((float) (Math.PI - pitch * (flip ? -1 : 1)))
				.rotateZ(roll * ((float) Math.PI / 180F));
	}
}
