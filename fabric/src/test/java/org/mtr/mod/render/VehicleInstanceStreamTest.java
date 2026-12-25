package org.mtr.mod.render;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.mtr.mapping.render.tool.Utilities;
import org.mtr.mapping.render.vertex.VertexAttributeState;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** MTR's global attributes are the oracle. Getting either UV pair backwards swaps block and sky light. */
class VehicleInstanceStreamTest {

	@Test
	void independentAnimatedMatricesAndLightDoNotBleedIntoTheNextCar() {
		final ByteBuffer bytes = ByteBuffer.allocateDirect(VehicleInstanceStream.STRIDE * 2).order(ByteOrder.nativeOrder());
		final Matrix4f body = new Matrix4f().translation(5, -2, 7).rotateY(0.75F);
		final Matrix4f bogie = new Matrix4f(body).translate(-1, 0, 4).rotateY(0.4F);
		VehicleInstanceStream.put(bytes, body, 0x12468ACE, 0x000B0012, 0x001000D0, new VertexAttributeState(null, null));
		VehicleInstanceStream.put(bytes, bogie, 0xDDDDDDFF, 0x00010003, 0x00200070, new VertexAttributeState(0xFFAA4411, 0x00F000F0));
		assertEquals(bytes.capacity(), bytes.position());
		bytes.flip();
		assertRecord(bytes, body, 0x12468ACE, 11, 18, 16, 208);
		assertRecord(bytes, bogie, 0xFFAA4411, 1, 3, 240, 240);
		assertEquals(0, bytes.remaining());
	}

	private static void assertRecord(ByteBuffer bytes, Matrix4f matrix, int rgba, int overlayX, int overlayY, int lightX, int lightY) {
		final FloatBuffer expected = FloatBuffer.allocate(16);
		Utilities.store(new org.mtr.mapping.holder.Matrix4f(matrix), expected);
		for (int i = 0; i < 16; i++) {
			assertEquals(expected.get(i), bytes.getFloat());
		}
		for (int shift = 24; shift >= 0; shift -= 8) {
			assertEquals(rgba >>> shift & 255, bytes.get() & 255);
		}
		assertEquals(overlayX, bytes.getShort());
		assertEquals(overlayY, bytes.getShort());
		assertEquals(lightX, bytes.getShort());
		assertEquals(lightY, bytes.getShort());
	}
}
