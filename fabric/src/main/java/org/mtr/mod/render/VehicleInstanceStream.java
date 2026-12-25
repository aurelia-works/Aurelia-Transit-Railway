package org.mtr.mod.render;

import org.joml.Matrix4f;
import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mapping.render.vertex.VertexAttributeMapping;
import org.mtr.mapping.render.vertex.VertexAttributeState;
import org.mtr.mapping.render.vertex.VertexAttributeType;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.lwjgl.opengl.GL33.*;
import static org.mtr.mapping.render.vertex.VertexAttributeType.*;

/**
 * Borrow the bound MTR mesh, not its VAO state. A separate scratch VAO and stream buffer live only for
 * drawAll, even on an exceptional exit. Never change a divisor, pointer or element binding on MTR's VAO.
 */
final class VehicleInstanceStream {

	static final int LIMIT = 512;
	private static final int COLOR_OFFSET = 16 * Float.BYTES;
	private static final int OVERLAY_OFFSET = COLOR_OFFSET + 4;
	private static final int LIGHT_OFFSET = OVERLAY_OFFSET + 4;
	static final int STRIDE = LIGHT_OFFSET + 4;
	/** The first draw is checked for a driver that refuses without throwing; asking after every one would hold up the frame. */
	private static boolean checkedDriver;
	private int checkedProgram;
	private int array;
	private int buffer;

	/** Minecraft asks for OpenGL 3.2, one version before instanced attributes, and drivers then offer them as an extension. */
	static boolean supported() {
		final GLCapabilities capabilities = GL.getCapabilities();
		return capabilities.OpenGL33 || capabilities.OpenGL31 && capabilities.GL_ARB_instanced_arrays;
	}

	boolean draw(VertexArray part, List<VertexAttributeState> states) {
		final int program = glGetInteger(GL_CURRENT_PROGRAM);
		if (program == 0 || program != checkedProgram && glGetAttribLocation(program, "ModelMat") != MATRIX_MODEL.location) {
			return false;
		}
		checkedProgram = program;
		final int previousArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
		final int previousBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
		final int vertices = glGetVertexAttribi(POSITION.location, GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING);
		final int indices = glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING);
		if (previousArray == 0 || vertices == 0 || indices == 0) {
			return false;
		}

		if (!checkedDriver) {
			for (int i = 0; i < 16 && glGetError() != GL_NO_ERROR; i++) {
				// left by someone else
			}
		}
		try {
			if (array == 0) {
				array = glGenVertexArrays();
				buffer = glGenBuffers();
				if (array == 0 || buffer == 0) {
					throw new IllegalStateException("Could not allocate vehicle instance stream");
				}
				glBindVertexArray(array);
				glBindBuffer(GL_ARRAY_BUFFER, buffer);
				final int capacity = STRIDE * LIMIT;
				glBufferData(GL_ARRAY_BUFFER, (long) capacity, GL_STREAM_DRAW);
				if (glGetBufferParameteri(GL_ARRAY_BUFFER, GL_BUFFER_SIZE) != capacity) {
					throw new IllegalStateException("Incomplete vehicle instance allocation");
				}
				instanceAttribute(MATRIX_MODEL, 0);
				instanceAttribute(COLOR, COLOR_OFFSET);
				instanceAttribute(UV_OVERLAY, OVERLAY_OFFSET);
				instanceAttribute(UV_LIGHTMAP, LIGHT_OFFSET);
			} else {
				glBindVertexArray(array);
				glBindBuffer(GL_ARRAY_BUFFER, buffer);
			}
			upload(states, part.materialProperties.vertexAttributeState);

			glBindBuffer(GL_ARRAY_BUFFER, vertices);
			vertexAttribute(POSITION, part.mapping);
			vertexAttribute(UV_TEXTURE, part.mapping);
			vertexAttribute(NORMAL, part.mapping);
			glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices);
			glDrawElementsInstanced(GL_TRIANGLES, part.indexBuffer.getVertexCount(), part.indexBuffer.indexType, 0L, states.size());
			if (!checkedDriver) {
				checkedDriver = true;
				final int error = glGetError();
				if (error != GL_NO_ERROR) {
					throw new IllegalStateException("OpenGL error " + error + " on the first instanced draw");
				}
			}
			return true;
		} finally {
			glBindVertexArray(previousArray);
			glBindBuffer(GL_ARRAY_BUFFER, previousBuffer);
		}
	}

	/** A failed upload of the same length can leave the old buffer size unchanged. Never draw stale poses. */
	private static void upload(List<VertexAttributeState> states, VertexAttributeState material) {
		final ByteBuffer data = glMapBufferRange(GL_ARRAY_BUFFER, 0L, (long) STRIDE * states.size(), GL_MAP_WRITE_BIT | GL_MAP_INVALIDATE_BUFFER_BIT);
		if (data == null) {
			throw new IllegalStateException("Could not map vehicle instance stream");
		}
		try {
			data.order(ByteOrder.nativeOrder());
			for (final VertexAttributeState state : states) {
				put(data, state.matrix4f.data, state.color, state.overlayUV, state.lightmapUV, material);
			}
		} finally {
			if (!glUnmapBuffer(GL_ARRAY_BUFFER)) {
				throw new IllegalStateException("Invalidated vehicle instance upload");
			}
		}
	}

	/** Exactly VertexAttributeState.apply followed by material overrides. MTR already swapped the UV halves. */
	static void put(ByteBuffer target, Matrix4f matrix, int color, int overlay, int light, VertexAttributeState material) {
		matrix.get(target);
		target.position(target.position() + COLOR_OFFSET);
		final int rgba = material.color == null ? color : material.color;
		target.put((byte) (rgba >>> 24)).put((byte) (rgba >>> 16)).put((byte) (rgba >>> 8)).put((byte) rgba);
		putUV(target, overlay);
		putUV(target, material.lightmapUV == null ? light : material.lightmapUV);
	}

	private static void putUV(ByteBuffer target, int uv) {
		target.putShort((short) (uv >>> 16)).putShort((short) uv);
	}

	private static void vertexAttribute(VertexAttributeType type, VertexAttributeMapping mapping) {
		type.toggleAttributeArray(true);
		type.setupAttributePointer(mapping.strideVertex, mapping.pointers.get(type));
	}

	private static void instanceAttribute(VertexAttributeType type, int offset) {
		type.toggleAttributeArray(true);
		type.setupAttributePointer(STRIDE, offset);
		for (int i = 0; i < type.span; i++) {
			if (GL.getCapabilities().OpenGL33) {
				glVertexAttribDivisor(type.location + i, 1);
			} else {
				ARBInstancedArrays.glVertexAttribDivisorARB(type.location + i, 1);
			}
		}
	}

	void close() {
		checkedProgram = 0;
		if (array != 0) {
			glDeleteVertexArrays(array);
			array = 0;
		}
		if (buffer != 0) {
			glDeleteBuffers(buffer);
			buffer = 0;
		}
	}
}
