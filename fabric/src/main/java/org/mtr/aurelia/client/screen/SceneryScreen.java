package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockEyeCandy;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.packet.PacketUpdateEyeCandyConfig;
import org.mtr.mod.resource.ObjectResource;
import org.mtr.mod.screen.EyeCandyScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A scenery block: the model to show on the left, where it sits on the right. Every change shows in the world at once. */
public final class SceneryScreen extends AureliaFrame {

	private static final String[] AXES = {"x", "y", "z"};

	private final org.mtr.mapping.holder.BlockPos pos;
	private final ObjectImmutableList<ObjectResource> models = CustomResourceLoader.getObjects();
	private final TextFieldWidget[] move = new TextFieldWidget[3];
	private final TextFieldWidget[] turn = new TextFieldWidget[3];
	@Nullable
	private String model;
	private boolean bright;
	private PickList<String> list;

	public SceneryScreen(EyeCandyScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.scenery.title"), parent);
		pos = mtrScreen.atr$pos();
		final BlockEyeCandy.BlockEntity block = mtrScreen.atr$blockEntity();
		model = block.getModelId();
		bright = block.getFullBrightness();
		final float[] moved = {block.getTranslateX(), block.getTranslateY(), block.getTranslateZ()};
		final float[] turned = {block.getRotateX(), block.getRotateY(), block.getRotateZ()};
		for (int i = 0; i < 3; i++) {
			move[i] = number(String.valueOf(moved[i]));
			turn[i] = number(String.valueOf(Math.toDegrees(turned[i])));
		}
	}

	private TextFieldWidget number(String value) {
		return EditorRows.field(value, 10, text -> text.matches("[\\d.-]*"), text -> send());
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text searchHint() {
		return Text.translatable("gui.aurelia.kit.search");
	}

	@Override
	protected void searched(String text) {
		if (list != null) {
			list.search(text.toLowerCase(Locale.ROOT));
		}
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.block.scenery.hint");
	}

	@Override
	protected void build() {
		final int w = Math.max(120, Math.min(230, body.w() / 2));
		list = addDrawableChild(new PickList<String>(body.left(w), accent(), value -> {
			model = value.isEmpty() ? null : value;
			send();
		}));
		final List<PickList.Row<String>> rows = new ArrayList<>();
		rows.add(PickList.Row.of("", Text.translatable("gui.aurelia.block.scenery.none"), null));
		models.forEach(each -> rows.add(new PickList.Row<>(each.getId(), Text.literal(MtrBridge.displayName(each.getName())), null, 0xFF000000 | each.getColor(), PickList.State.NONE)));
		list.set(rows, model == null ? "" : model);
		list.search(searchText().toLowerCase(Locale.ROOT));

		final List<Option> options = new ArrayList<>();
		options.add(Option.heading("gui.aurelia.block.scenery.move"));
		for (int i = 0; i < 3; i++) {
			options.add(EditorRows.row("gui.aurelia.block.scenery." + AXES[i], move[i]).help("gui.aurelia.block.scenery.move.help"));
		}
		options.add(Option.heading("gui.aurelia.block.scenery.turn"));
		for (int i = 0; i < 3; i++) {
			options.add(EditorRows.row("gui.aurelia.block.scenery." + AXES[i], turn[i]).help("gui.aurelia.block.scenery.turn.help"));
		}
		options.add(Option.toggle("gui.aurelia.block.scenery.bright", () -> bright, () -> {
			bright = !bright;
			send();
		}).help("gui.aurelia.block.scenery.bright.help"));
		addDrawableChild(new OptionList(body.afterLeft(w + 6), accent()).set(options));
	}

	private void send() {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateEyeCandyConfig(pos, model,
				parse(move[0]), parse(move[1]), parse(move[2]),
				(float) Math.toRadians(parse(turn[0])), (float) Math.toRadians(parse(turn[1])), (float) Math.toRadians(parse(turn[2])),
				bright));
	}

	private static float parse(@Nullable TextFieldWidget field) {
		try {
			return field == null ? 0 : Float.parseFloat(field.getText());
		} catch (NumberFormatException ignored) {
			return 0;
		}
	}
}
