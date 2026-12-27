package org.mtr.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mtr.atr.mixin.BoardingDwellMixin;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * ATR 1.2.0 crashed at launch on Fabric Loader 0.18.6. Mixin 0.17.5 (Loader 0.20.1) made {@code @Redirect(at = ...)} a list, so javac
 * writes a list, and the MixinExtras 0.5.3 inside the older loader casts it to a single {@code @At}. Newer loaders read both forms.
 * If this fails after a bump of {@code fabricLoaderVersion}, the jar no longer starts for players on an older loader.
 */
public final class OlderLoaderMixinTest {

	@Test
	public void redirectsStartOnOlderLoaders() throws IOException, URISyntaxException {
		final Path classes = Path.of(BoardingDwellMixin.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		final List<String> single = new ArrayList<>();
		final List<String> lists = new ArrayList<>();
		try (final Stream<Path> files = Files.walk(classes)) {
			for (final Path file : files.filter(path -> path.toString().endsWith("Mixin.class")).toList()) {
				read(Files.readAllBytes(file), classes.relativize(file).toString(), single, lists);
			}
		}
		Assertions.assertEquals(List.of(), lists, "@Redirect compiled in the form that crashes Fabric Loader 0.18.6");
		Assertions.assertFalse(single.isEmpty(), "No @Redirect found, so this checked nothing");
	}

	private static void read(byte[] bytes, String name, List<String> single, List<String> lists) {
		new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
				return new MethodVisitor(Opcodes.ASM9) {
					@Override
					public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
						if (!annotation.equals("Lorg/spongepowered/asm/mixin/injection/Redirect;")) {
							return null;
						}
						return new AnnotationVisitor(Opcodes.ASM9) {
							@Override
							public AnnotationVisitor visitAnnotation(String key, String type) {
								if ("at".equals(key)) {
									single.add(name + "." + method);
								}
								return null;
							}

							@Override
							public AnnotationVisitor visitArray(String key) {
								if (key.equals("at")) {
									lists.add(name + "." + method);
								}
								return null;
							}
						};
					}
				};
			}
		}, ClassReader.SKIP_CODE);
	}
}
