package org.mtr.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LocalVariableNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Some add-ons read a method's local variables with {@code LocalCapture} mixins. Mixin hands the handler the first locals in
 * scope at the hook, in slot order, and the game crashes at launch when their types no longer match.
 * New locals in these methods go after the captured ones. Others replace a call, which must stay in the method they name.
 */
public final class AddonLocalCaptureTest {

	/**
	 * Joban Client Mod 2.2.5 ({@code TicketSystemMixin}) hooks the balance change in {@code TicketSystem.onExit} and reads the
	 * three entry zones, whether the player had entered, the fare and the amount charged.
	 */
	@Test
	public void jobanClientModTicketExit() throws IOException {
		Assertions.assertEquals(List.of("I", "I", "I", "Z", "J", "J"), localsAt("org/mtr/mod/data/TicketSystem", "onExit", "incrementPlayerScore", 6));
	}

	/**
	 * MTR France Addon 2.1.0 ({@code Mi09DoorSoundMixin}) replaces the door movement in {@code PersistentVehicleData.tick}: the
	 * {@code clamp} call must be in MTR's own {@code tick}, not in an overload that it calls. Without it the class fails to load
	 * and no train is shown.
	 */
	@Test
	public void franceAddonDoorMovement() throws IOException {
		final MethodNode tick = read("org/mtr/mod/data/PersistentVehicleData").methods.stream().filter(m -> m.name.equals("tick")).findFirst().orElseThrow();
		Assertions.assertEquals("(DJLorg/mtr/core/data/VehicleExtraData;)V", tick.desc, "MTR's tick comes first");
		int clamps = 0;
		for (final AbstractInsnNode insn : tick.instructions) {
			if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals("org/mtr/core/tool/Utilities") && ((MethodInsnNode) insn).name.equals("clamp")) {
				clamps++;
			}
		}
		Assertions.assertEquals(1, clamps, "MTR's tick moves the doors itself");
	}

	private static ClassNode read(String className) throws IOException {
		final ClassNode classNode = new ClassNode();
		try (final InputStream inputStream = AddonLocalCaptureTest.class.getClassLoader().getResourceAsStream(className + ".class")) {
			Assertions.assertNotNull(inputStream, className);
			new ClassReader(inputStream).accept(classNode, 0);
		}
		return classNode;
	}

	private static List<String> localsAt(String className, String methodName, String invokedName, int count) throws IOException {
		final ClassNode classNode = read(className);
		final MethodNode method = classNode.methods.stream().filter(m -> m.name.equals(methodName)).findFirst().orElseThrow();
		Assertions.assertNotNull(method.localVariables, className + " is compiled without local variable names");
		AbstractInsnNode hook = null;
		for (final AbstractInsnNode insn : method.instructions) {
			if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals(invokedName)) {
				hook = insn;
				break;
			}
		}
		Assertions.assertNotNull(hook, methodName + " no longer calls " + invokedName);

		final int at = method.instructions.indexOf(hook);
		final int firstLocal = (Type.getArgumentsAndReturnSizes(method.desc) >> 2) - ((method.access & Opcodes.ACC_STATIC) != 0 ? 1 : 0);
		final List<LocalVariableNode> live = new ArrayList<>();
		for (final LocalVariableNode local : method.localVariables) {
			if (local.index >= firstLocal && method.instructions.indexOf(local.start) <= at && at < method.instructions.indexOf(local.end)) {
				live.add(local);
			}
		}
		live.sort(Comparator.comparingInt(local -> local.index));
		final List<String> types = new ArrayList<>();
		for (int i = 0; i < Math.min(count, live.size()); i++) {
			types.add(live.get(i).desc);
		}
		return types;
	}
}
