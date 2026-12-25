package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.ClientWorld;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.SoundCategory;
import org.mtr.mapping.mapper.AbstractSoundInstanceExtension;
import org.mtr.mapping.mapper.SoundHelper;
import org.mtr.mod.resource.CustomResourceTools;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Every sound the game knows, searchable: a press plays it, "Use it" puts its name in the announcer's field. */
final class SoundScreen extends AureliaFrame {

	private final BlockPos pos;
	private final TextFieldWidget field;
	private final List<String> sounds = new ArrayList<>();
	private PickList<String> list;
	private String chosen;

	SoundScreen(Screen parent, BlockPos pos, TextFieldWidget field) {
		super(Text.translatable("gui.aurelia.block.sound.title"), parent);
		this.pos = pos;
		this.field = field;
		chosen = field.getText();
		AbstractSoundInstanceExtension.iterateSoundIds(identifier -> sounds.add(identifier.data.toString()));
		sounds.sort(String::compareTo);
	}

	@Override
	protected int maxWidth() {
		return 340;
	}

	@Override
	protected int maxHeight() {
		return 300;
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
		return Text.translatable("gui.aurelia.block.sound.hint");
	}

	@Override
	protected void build() {
		list = addDrawableChild(new PickList<String>(body, accent(), value -> chosen = value).onPress((value, again) -> play(value)));
		list.set(sounds.stream().map(sound -> PickList.Row.of(sound, Text.literal(sound), null)).toList(), sounds.contains(chosen) ? chosen : null);
		list.search(searchText());
		foot(Text.translatable("gui.aurelia.block.sound.use"), true, () -> {
			field.setText(chosen);
			close();
		});
	}

	private void play(String sound) {
		final String id = CustomResourceTools.formatIdentifierString(sound);
		final ClientWorld world = MinecraftClient.getInstance().getWorldMapped();
		if (!id.isEmpty() && world != null && MinecraftClient.getInstance().getPlayerMapped() != null) {
			world.playSoundAtBlockCenter(pos, SoundHelper.createSoundEvent(new Identifier(id)), SoundCategory.BLOCKS, 1000000, 1, false);
		}
	}
}
