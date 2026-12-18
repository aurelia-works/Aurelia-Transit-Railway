package org.mtr.aurelia.render;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * O(1) shadow-pass check via Iris's public {@code IrisApi.getInstance().isRenderingShadowPass()}.
 * Avoids walking the JVM thread stack on every block-entity render call when Iris is installed.
 * Returns {@code null} when Iris is absent so callers fall back to {@code ShadowPassDetector} / {@code OptimizedRenderer}.
 */
public final class IrisShadowCheck {

	@Nullable
	private static final Object IRIS_API;
	@Nullable
	private static final MethodHandle IS_RENDERING_SHADOW_PASS;

	static {
		Object api = null;
		MethodHandle handle = null;
		try {
			final Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi", false, IrisShadowCheck.class.getClassLoader());
			final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			final MethodHandle getInstance = lookup.findStatic(apiClass, "getInstance", MethodType.methodType(apiClass));
			api = getInstance.invoke();
			if (api != null) {
				handle = lookup.findVirtual(apiClass, "isRenderingShadowPass", MethodType.methodType(boolean.class)).bindTo(api);
			}
		} catch (Throwable ignored) {
			api = null;
			handle = null;
		}
		IRIS_API = api;
		IS_RENDERING_SHADOW_PASS = handle;
	}

	private IrisShadowCheck() {
	}

	@Nullable
	public static Boolean renderingShadows() {
		if (IRIS_API == null || IS_RENDERING_SHADOW_PASS == null) {
			return null;
		}
		try {
			return (boolean) IS_RENDERING_SHADOW_PASS.invokeExact();
		} catch (Throwable ignored) {
			return null;
		}
	}
}
