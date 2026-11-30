package org.mtr.aurelia.render.rail;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.render.batch.MaterialProperties;
import org.mtr.mapping.render.model.Face;
import org.mtr.mapping.render.model.Mesh;
import org.mtr.mapping.render.model.RawMesh;
import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mapping.render.tool.GlStateTracker;
import org.mtr.mapping.render.tool.Utilities;
import org.mtr.mapping.render.vertex.Vertex;
import org.mtr.mapping.render.vertex.VertexAttributeMapping;
import org.mtr.mapping.render.vertex.VertexAttributeSource;
import org.mtr.mapping.render.vertex.VertexAttributeType;
import org.mtr.mod.mixin.ObjModelAccessor;
import org.mtr.mod.resource.OptimizedModelWrapper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bakes rail pieces into one mesh per material, moved into place on the CPU, and uploads them the way MTR uploads OBJ
 * models ({@code RawMesh.upload}, one {@link VertexArray} per material). The one change from MTR's own layout is that each
 * vertex carries its light, because one buffer now holds pieces with different light. A material that forces its light
 * (MTR's bright and glowing shaders) has that light written into its vertices, since a per-vertex light replaces it.
 */
final class RailMeshBuilder {

	@Nullable
	private static VertexAttributeMapping mapping;

	private final Map<MaterialProperties, RawMesh> meshes = new LinkedHashMap<>();
	private final Vector3f position = new Vector3f();
	private final Vector3f normal = new Vector3f();
	private int vertexCount;

	/** The meshes of a rail model as MTR uploaded them: positioned, with normals (both upload paths make them in place). */
	static List<RawMesh> sourceMeshes(OptimizedModelWrapper optimizedModel) {
		final List<OptimizedModelWrapper.ObjModelWrapper> objModels = optimizedModel.getRailObjModels();
		if (objModels == null) {
			return Collections.emptyList();
		}
		final List<RawMesh> sourceMeshes = new ArrayList<>();
		final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		for (final OptimizedModelWrapper.ObjModelWrapper objModel : objModels) {
			if (objModel != null && objModel.objModel != null && seen.add(objModel.objModel)) {
				((ObjModelAccessor) (Object) objModel.objModel).getRawModel().iterateRawMeshList(sourceMeshes::add);
			}
		}
		return sourceMeshes;
	}

	static int vertexCount(List<RawMesh> sourceMeshes) {
		int count = 0;
		for (final RawMesh rawMesh : sourceMeshes) {
			count += rawMesh.vertices.size();
		}
		return count;
	}

	/** One rail model piece: every source mesh moved by {@code matrix} (relative to the cell's origin). */
	void addModel(List<RawMesh> sourceMeshes, Matrix4f matrix, int light) {
		for (final RawMesh source : sourceMeshes) {
			if (source.faces.isEmpty()) {
				continue;
			}
			final RawMesh target = meshFor(source.materialProperties);
			final int base = target.vertices.size();
			final int vertexLight = vertexLight(source.materialProperties, light);
			for (final Vertex sourceVertex : source.vertices) {
				final Vertex vertex = new Vertex();
				matrix.transformPosition(sourceVertex.position.getX(), sourceVertex.position.getY(), sourceVertex.position.getZ(), position);
				vertex.position = new org.mtr.mapping.holder.Vector3f(position.x, position.y, position.z);
				if (sourceVertex.normal == null) {
					normal.set(0, 1, 0);
				} else {
					matrix.transformDirection(sourceVertex.normal.getX(), sourceVertex.normal.getY(), sourceVertex.normal.getZ(), normal);
				}
				vertex.normal = new org.mtr.mapping.holder.Vector3f(normal.x, normal.y, normal.z);
				vertex.u = sourceVertex.u;
				vertex.v = sourceVertex.v;
				vertex.color = sourceVertex.color;
				vertex.light = vertexLight;
				target.vertices.add(vertex);
			}
			for (final Face face : source.faces) {
				final int[] indices = new int[face.vertices.length];
				for (int i = 0; i < indices.length; i++) {
					indices[i] = face.vertices[i] + base;
				}
				target.faces.add(new Face(indices));
			}
			vertexCount += source.vertices.size();
		}
	}

	/**
	 * One quad as {@code GraphicsHolder.drawTextureInWorld} draws it: corners 1 to 4 with the texture's (u1, v2), (u2, v2),
	 * (u2, v1), (u1, v1), facing up, two triangles.
	 */
	void addQuad(MaterialProperties materialProperties, float[] corners, float u1, float v1, float u2, float v2, int light) {
		final RawMesh target = meshFor(materialProperties);
		final int base = target.vertices.size();
		final int vertexLight = vertexLight(materialProperties, light);
		final float[] us = {u1, u2, u2, u1};
		final float[] vs = {v2, v2, v1, v1};
		for (int i = 0; i < 4; i++) {
			final Vertex vertex = new Vertex();
			vertex.position = new org.mtr.mapping.holder.Vector3f(corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]);
			vertex.normal = new org.mtr.mapping.holder.Vector3f(0, 1, 0);
			vertex.u = us[i];
			vertex.v = vs[i];
			vertex.color = -1;
			vertex.light = vertexLight;
			target.vertices.add(vertex);
		}
		target.faces.add(new Face(new int[]{base, base + 1, base + 2}));
		target.faces.add(new Face(new int[]{base + 2, base + 3, base}));
		vertexCount += 4;
	}

	int vertexCount() {
		return vertexCount;
	}

	/** Uploads what was added (render thread). Null when nothing was. */
	@Nullable
	Uploaded upload() {
		final List<Mesh> uploadedMeshes = new ArrayList<>();
		final List<VertexArray> vertexArrays = new ArrayList<>();
		GlStateTracker.capture();
		try {
			final VertexAttributeMapping vertexAttributeMapping = mapping();
			for (final RawMesh rawMesh : meshes.values()) {
				if (rawMesh.hasFaces()) {
					final Mesh mesh = rawMesh.upload(vertexAttributeMapping);
					uploadedMeshes.add(mesh);
					vertexArrays.add(new VertexArray(mesh, vertexAttributeMapping));
				}
			}
		} catch (RuntimeException e) {
			free(vertexArrays, uploadedMeshes);
			throw e;
		} finally {
			GlStateTracker.restore();
		}
		meshes.clear();
		return vertexArrays.isEmpty() ? null : new Uploaded(uploadedMeshes, vertexArrays, new OptimizedModel(vertexArrays), vertexCount);
	}

	private RawMesh meshFor(MaterialProperties materialProperties) {
		return meshes.computeIfAbsent(materialProperties, RawMesh::new);
	}

	/** MTR's per-draw light, as the vertex buffer holds it: the forced light of bright materials, else the piece's light. */
	private static int vertexLight(MaterialProperties materialProperties, int light) {
		if (materialProperties.vertexAttributeState != null && materialProperties.vertexAttributeState.lightmapUV != null) {
			// VertexAttributeState.apply sends (lightmapUV >>> 16, (short) lightmapUV); a packed vertex light is read low half first
			return Utilities.exchangeLightmapUVBits(materialProperties.vertexAttributeState.lightmapUV);
		}
		return light;
	}

	/** MTR's OBJ layout ({@code OptimizedModel.DEFAULT_MAPPING}) with the light in the vertex buffer instead of per draw. */
	private static VertexAttributeMapping mapping() {
		if (mapping == null) {
			mapping = new VertexAttributeMapping.Builder()
					.set(VertexAttributeType.POSITION, VertexAttributeSource.VERTEX_BUFFER)
					.set(VertexAttributeType.COLOR, VertexAttributeSource.GLOBAL)
					.set(VertexAttributeType.UV_TEXTURE, VertexAttributeSource.VERTEX_BUFFER)
					.set(VertexAttributeType.UV_OVERLAY, VertexAttributeSource.GLOBAL)
					.set(VertexAttributeType.UV_LIGHTMAP, VertexAttributeSource.VERTEX_BUFFER)
					.set(VertexAttributeType.NORMAL, VertexAttributeSource.VERTEX_BUFFER)
					.set(VertexAttributeType.MATRIX_MODEL, VertexAttributeSource.GLOBAL)
					.build();
		}
		return mapping;
	}

	/** The GPU side of one built cell. {@link OptimizedModel#close()} frees only the vertex arrays, so the meshes are kept to free their buffers. */
	static final class Uploaded {

		private final List<Mesh> meshes;
		private final List<VertexArray> vertexArrays;
		@Nullable
		final OptimizedModel model;
		final int vertexCount;

		private Uploaded(List<Mesh> meshes, List<VertexArray> vertexArrays, @Nullable OptimizedModel model, int vertexCount) {
			this.meshes = meshes;
			this.vertexArrays = vertexArrays;
			this.model = model;
			this.vertexCount = vertexCount;
		}

		/** Render thread, inside {@link #closeAll}. */
		private void close() {
			free(vertexArrays, meshes);
		}
	}

	/** Frees the GPU side of built cells, with the GL bindings saved around it once (render thread). */
	static void closeAll(List<Uploaded> uploadedList) {
		if (uploadedList.isEmpty()) {
			return;
		}
		GlStateTracker.capture();
		try {
			for (final Uploaded uploaded : uploadedList) {
				uploaded.close();
			}
		} finally {
			GlStateTracker.restore();
		}
	}

	private static void free(List<VertexArray> vertexArrays, List<Mesh> meshes) {
		for (final VertexArray vertexArray : vertexArrays) {
			vertexArray.close();
		}
		for (final Mesh mesh : meshes) {
			mesh.close();
		}
		vertexArrays.clear();
		meshes.clear();
	}
}
