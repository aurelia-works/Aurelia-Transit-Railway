package org.mtr.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Add-ons inject into MTR's numbered lambdas by name ({@code @Inject(method = "lambda$render$5")}). javac numbers a class's
 * lambdas in source order, so a lambda ATR adds before an existing one shifts every later number by one:
 * {@link DropInSignaturesTest} still finds {@code lambda$render$5} with the same descriptor, but it now holds the code of
 * MTR's {@code lambda$render$4}. The add-on's injection then lands in the wrong lambda, or crashes the game at launch
 * when its {@code at} target isn't in the code it lands in.
 *
 * <p>Each synthetic {@code lambda$} method of MTR 4.0.5's {@code org.mtr.mod} classes is fingerprinted by the methods it
 * calls, the fields it reads and writes, and the lambdas and call sites it creates, in order, and compared with ATR's
 * lambda of the same name. Minecraft's own names differ between the released jar (intermediary) and the dev classes
 * (Yarn), so a Minecraft class, or a member with an intermediary name, matches any of the same kind there.
 *
 * <p>Lambdas that already differ are listed in {@value #ALLOWLIST} (test resources), one {@code class.lambda} per line;
 * a line starting with # is a comment. A lambda not listed that differs fails the test. Without the file the test fails
 * and prints today's differing lambdas between {@value #BEGIN} and {@value #END}, to be committed as that file.
 */
public final class DropInLambdaBodiesTest {

	private static final String PREFIX = "org/mtr/mod/";
	/** Generated from the config schema; no add-on hooks it, and new config keys renumber its lambdas. */
	private static final String GENERATED = "org/mtr/mod/generated/";
	private static final String ALLOWLIST = "/atr/lambda-allowlist.txt";
	private static final String BEGIN = "=== ATR LAMBDA ALLOWLIST BEGIN ===";
	private static final String END = "=== ATR LAMBDA ALLOWLIST END ===";
	/** A Minecraft class in a descriptor or an owner, named differently in the released jar and the dev build. */
	private static final Pattern MINECRAFT_CLASS = Pattern.compile("(net/minecraft|com/mojang)/[A-Za-z0-9_/$]+");
	/** An intermediary member name, as the released jar has for Minecraft's methods and fields (also those MTR's classes inherit). */
	private static final Pattern INTERMEDIARY = Pattern.compile("(method|field|comp)_\\d+");

	@Test
	public void everyMtr405LambdaStillHoldsItsCode() throws IOException {
		final String baselineJar = System.getProperty("atr.mtrBaselineJar");
		Assertions.assertNotNull(baselineJar, "atr.mtrBaselineJar is set by fabric/build.gradle");
		final Map<String, String> differing = new TreeMap<>();
		int compared = 0;

		try (final ZipFile zipFile = new ZipFile(baselineJar)) {
			final Enumeration<? extends ZipEntry> entries = zipFile.entries();
			while (entries.hasMoreElements()) {
				final String name = entries.nextElement().getName();
				if (!name.startsWith(PREFIX) || name.startsWith(GENERATED) || !name.endsWith(".class")) {
					continue;
				}
				final Map<String, MethodNode> baseline;
				try (final InputStream inputStream = zipFile.getInputStream(zipFile.getEntry(name))) {
					baseline = lambdas(inputStream);
				}
				if (baseline.isEmpty()) {
					continue;
				}
				final Map<String, MethodNode> atr;
				try (final InputStream inputStream = DropInLambdaBodiesTest.class.getClassLoader().getResourceAsStream(name)) {
					if (inputStream == null) {
						continue; // DropInSignaturesTest reports a class that is gone
					}
					atr = lambdas(inputStream);
				}
				final String className = name.substring(0, name.length() - ".class".length());
				for (final MethodNode lambda : baseline.values()) {
					final MethodNode now = atr.get(lambda.name);
					if (now == null) {
						continue; // DropInSignaturesTest reports a method that is gone
					}
					compared++;
					final String difference = difference(lambda, now);
					if (difference != null) {
						differing.put(className + "." + lambda.name, difference);
					}
				}
			}
		}

		Assertions.assertTrue(compared > 100, "only " + compared + " MTR 4.0.5 lambdas found in ATR: the baseline jar or the classpath is wrong");
		final Set<String> allowed = allowlist();
		if (allowed == null) {
			System.out.println(BEGIN);
			System.out.println("# MTR 4.0.5 lambdas whose code ATR changed before this test existed (" + differing.size() + "); DropInLambdaBodiesTest");
			differing.keySet().forEach(System.out::println);
			System.out.println(END);
			Assertions.fail("no " + ALLOWLIST + ": copy the " + differing.size() + " lines printed between " + BEGIN + " and " + END
					+ " into fabric/src/test/resources" + ALLOWLIST);
		}
		final List<String> unexpected = new ArrayList<>();
		differing.forEach((lambda, difference) -> {
			if (!allowed.contains(lambda)) {
				unexpected.add(lambda + ": " + difference);
			}
		});
		final List<String> stale = allowed.stream().filter(lambda -> !differing.containsKey(lambda)).toList();
		if (!stale.isEmpty()) {
			System.out.println(stale.size() + " lambdas in " + ALLOWLIST + " match MTR 4.0.5 again and can come off it: " + stale);
		}
		Assertions.assertEquals(List.of(), unexpected, unexpected.size() + " MTR 4.0.5 lambdas now hold other code: a new lambda before them renumbered"
				+ " them, or their code changed (move new code into a new method)");
	}

	/** The allowlisted lambdas, or null if the file isn't there. */
	private static Set<String> allowlist() throws IOException {
		try (final InputStream inputStream = DropInLambdaBodiesTest.class.getResourceAsStream(ALLOWLIST)) {
			if (inputStream == null) {
				return null;
			}
			final Set<String> allowed = new TreeSet<>();
			for (final String line : new String(inputStream.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
				final String trimmed = line.strip();
				if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
					allowed.add(trimmed);
				}
			}
			return allowed;
		}
	}

	/** The synthetic {@code lambda$} methods of a class file, by name (javac numbers them across the class, so a name is unique). */
	static Map<String, MethodNode> lambdas(InputStream inputStream) throws IOException {
		final Map<String, MethodNode> lambdas = new TreeMap<>();
		new ClassReader(inputStream).accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
				if ((access & Opcodes.ACC_SYNTHETIC) == 0 || !name.startsWith("lambda$")) {
					return null;
				}
				final MethodNode method = new MethodNode(Opcodes.ASM9, access, name, descriptor, signature, exceptions);
				lambdas.put(name, method);
				return method;
			}
		}, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		return lambdas;
	}

	/** Why ATR's lambda {@code now} isn't MTR's {@code baseline}; null if it is. */
	static String difference(MethodNode baseline, MethodNode now) {
		if ((baseline.access & Opcodes.ACC_STATIC) != (now.access & Opcodes.ACC_STATIC) || !sameDescriptor(baseline.desc, now.desc)) {
			return "was " + ((baseline.access & Opcodes.ACC_STATIC) != 0 ? "static " : "") + baseline.desc + ", is " + ((now.access & Opcodes.ACC_STATIC) != 0
					? "static " : "") + now.desc;
		}
		final List<Ref> before = fingerprint(baseline);
		final List<Ref> after = fingerprint(now);
		for (int i = 0; i < Math.min(before.size(), after.size()); i++) {
			if (!before.get(i).matches(after.get(i))) {
				return "reference " + (i + 1) + " was " + before.get(i) + ", is " + after.get(i);
			}
		}
		if (before.size() != after.size()) {
			return before.size() + " references, now " + after.size() + (after.size() > before.size() ? "; the first new one is " + after.get(before.size())
					: "; the first gone is " + before.get(after.size()));
		}
		return null;
	}

	/** One method call, field access or call site of a lambda's code. */
	record Ref(String kind, String owner, String name, String descriptor) {

		/** Whether ATR's {@code now} is this reference of MTR's, allowing for Minecraft's names. */
		boolean matches(Ref now) {
			return kind.equals(now.kind) && sameDescriptor(owner, now.owner) && (name.equals(now.name) || INTERMEDIARY.matcher(name).matches())
					&& sameDescriptor(descriptor, now.descriptor);
		}

		@Override
		public String toString() {
			return kind + " " + owner + "." + name + descriptor;
		}
	}

	/** The lambda's calls, field accesses and call sites (with the method each lambda or method reference runs), in order. */
	static List<Ref> fingerprint(MethodNode method) {
		final List<Ref> refs = new ArrayList<>();
		for (final AbstractInsnNode instruction : method.instructions) {
			if (instruction instanceof MethodInsnNode call) {
				refs.add(new Ref("call" + instruction.getOpcode(), normalise(call.owner), call.name, normalise(call.desc)));
			} else if (instruction instanceof FieldInsnNode field) {
				refs.add(new Ref("field" + instruction.getOpcode(), normalise(field.owner), field.name, normalise(field.desc)));
			} else if (instruction instanceof InvokeDynamicInsnNode site) {
				Handle runs = null;
				for (final Object argument : site.bsmArgs) {
					if (argument instanceof Handle handle) {
						runs = handle;
						break;
					}
				}
				refs.add(runs == null
						? new Ref("site " + site.bsm.getName(), "", site.name, normalise(site.desc))
						: new Ref("site " + site.bsm.getName() + " " + site.name + normalise(site.desc), normalise(runs.getOwner()), runs.getName(), normalise(runs.getDesc())));
			}
		}
		return refs;
	}

	/** The release jar relocates some libraries (occlusion culling) under org/mtr/libraries/; the dev classes do not. */
	private static String normalise(String name) {
		return name.replace("org/mtr/libraries/com/", "com/");
	}

	/** Whether two descriptors or class names are the same but for the names of Minecraft's classes. */
	private static boolean sameDescriptor(String baseline, String now) {
		final String plain = normalise(baseline);
		final String other = normalise(now);
		return plain.equals(other) || MINECRAFT_CLASS.matcher(plain).replaceAll("#").equals(MINECRAFT_CLASS.matcher(other).replaceAll("#"));
	}
}
