import assert from "node:assert/strict";
import test from "node:test";
import {prepareModelFiles} from "../src/app/utility/model-import.ts";

function train(parts) {
	const positions = new Float32Array([0, 0, 0, 1, 0, 0, 0, 1, 0]);
	const data = Buffer.from(positions.buffer).toString("base64");
	return new File([JSON.stringify({
		asset: {version: "2.0"},
		buffers: [{uri: "data:application/octet-stream;base64," + data, byteLength: positions.byteLength}],
		bufferViews: [{buffer: 0, byteLength: positions.byteLength}],
		accessors: [{bufferView: 0, componentType: 5126, count: 3, type: "VEC3", min: [0, 0, 0], max: [1, 1, 0]}],
		meshes: [{primitives: [{attributes: {POSITION: 0}}]}],
		nodes: parts.map(name => ({name, mesh: 0})),
	})], "Train.gltf");
}

test("distinct source textures cannot overwrite one upload key", async () => {
	const files = [new File(["red"], "Cab Door.PNG"), new File(["blue"], "cab_door.png")];
	await assert.rejects(prepareModelFiles(files), /cab_door\.png/);
});

test("generated OBJ and MTL cannot overwrite a selected pair", async () => {
	const pair = [new File(["body"], "Train.obj"), new File(["paint"], "Train.mtl")];
	assert.deepEqual((await prepareModelFiles(pair)).map(file => file.name), ["train.obj", "train.mtl"]);
	await assert.rejects(prepareModelFiles([...pair, train(["body"])]), /train\.obj/);
});

test("numbered names stay independently addressable alongside duplicate glTF nodes", async () => {
	for (const parts of [["Door", "door", "door_2"], ["door_2", "Door", "door"]]) {
		const [obj] = await prepareModelFiles([train(parts)]);
		const groups = (await obj.text()).match(/^g .+$/gm);
		assert.equal(groups.length, parts.length);
		assert.equal(new Set(groups).size, parts.length);
	}
});

test("a duplicate cannot claim a later mesh's explicit name", async () => {
	const [obj] = await prepareModelFiles([train(["Door", "door", "door_2"])]);
	assert.deepEqual((await obj.text()).match(/^g .+$/gm), ["g door", "g door_3", "g door_2"]);
});

test("strip connectors do not create zero-area OBJ faces or reset winding", async () => {
	const model = JSON.parse(await train(["body"]).text());
	const indices = Buffer.from([0, 1, 2, 2, 1, 0]);
	model.buffers.push({uri: "data:application/octet-stream;base64," + indices.toString("base64"), byteLength: indices.length});
	model.bufferViews.push({buffer: 1, byteLength: indices.length});
	model.accessors.push({bufferView: 1, componentType: 5121, count: indices.length, type: "SCALAR"});
	model.meshes[0].primitives[0] = {mode: 5, attributes: {POSITION: 0}, indices: 1};
	const [obj] = await prepareModelFiles([new File([JSON.stringify(model)], "body.gltf")]);
	assert.deepEqual((await obj.text()).match(/^f .+$/gm), ["f 1 2 3", "f 2 3 1"]);
});

test("mixed glTF keeps triangle strips and fans, including mirrored winding", async () => {
	const model = JSON.parse(await train(["body"]).text());
	const data = Buffer.concat([Buffer.from(new Float32Array([0,0,0, 1,0,0, 0,1,0, 1,1,0]).buffer), Buffer.from([0,1,3,2])]);
	model.buffers = [{uri: "data:application/octet-stream;base64," + data.toString("base64"), byteLength: data.length}];
	model.bufferViews.push({buffer: 0, byteLength: 48}, {buffer: 0, byteOffset: 48, byteLength: 4});
	model.accessors.push({...model.accessors[0], bufferView: 1, count: 4}, {bufferView: 2, componentType: 5121, count: 4, type: "SCALAR"});
	model.meshes[0].primitives.push({mode: 5, attributes: {POSITION: 1}}, {mode: 6, attributes: {POSITION: 1}, indices: 2});
	for (const scale of [1, -1]) {
		model.nodes[0].scale = [scale, 1, 1];
		const [obj] = await prepareModelFiles([new File([JSON.stringify(model)], "body.gltf")]);
		const faces = (await obj.text()).match(/^f .+$/gm);
		assert.deepEqual(faces, scale === 1
			? ["f 1 2 3", "f 4 5 6", "f 6 5 7", "f 8 9 11", "f 8 11 10"]
			: ["f 1 3 2", "f 4 6 5", "f 6 7 5", "f 8 11 9", "f 8 10 11"]);
	}
});
