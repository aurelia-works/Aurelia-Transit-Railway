/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.client.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.road.road.tool.EditRoadsTool;
import org.mtr.aurelia.road.tool.HudModel;
import org.mtr.aurelia.road.tool.Question;
import org.mtr.aurelia.road.tool.Tool;
import org.mtr.aurelia.road.tool.ToolInput;
import org.mtr.aurelia.road.fabric.client.ui.HubIcon;

/**
 * The small window a tool's question shows in (task R-7; owner, 2026-10-09: "a small box"), over the game, which doesn't
 * pause. It is named after the tool and says which road it asks about. A question whose choices all have icons (Edit,
 * Rebuild, Rebuild in …, Bake, Delete) shows them as picture tiles; any other keeps its sentence. The first choice is the
 * green one and has the focus, so Enter takes it. A choice goes to the tool in hand ({@link ToolInput.Choose}); Cancel, or
 * Esc, picks the last choice, the way out.
 */
public final class QuestionScreen extends AureliaFrame {
    private final Question question;
    private boolean answered;

    public QuestionScreen(Question question) {
        super(text(question.title()), null);
        this.question = Objects.requireNonNull(question, "question");
    }

    @Override
    protected int maxWidth() {
        return 300;
    }

    @Override
    protected int maxHeight() {
        return 200;
    }

    @Override
    protected int accent() {
        return AureliaPalette.LINE_BUILD;
    }

    @Override
    protected Text board() {
        Optional<Tool> tool = StratosTools.session() == null ? Optional.empty() : StratosTools.session().active();
        return Text.translatable(tool.map(Tool::titleKey).orElse("stratos.tool.roads.edit"));
    }

    @Override
    protected Text closeText() {
        return text(this.question.wayOut().label());
    }

    @Override
    protected void build() {
        List<Question.Choice> choices = this.question.choices().subList(0, this.question.choices().size() - 1);
        String shortBody = this.question.body().key() + ".short";
        boolean tiles = I18n.hasTranslation(shortBody) && choices.stream().allMatch(choice -> icon(choice.id()).isPresent());

        List<Option> options = new ArrayList<>();
        // The road it asks about: its layout, and for a box of pictures how long it is.
        options.add(Option.info(() -> tiles
                ? text(this.question.title()).copy().append(Text.translatable("stratos.question.joined",
                        Text.translatable(shortBody, this.question.body().args().toArray())))
                : text(this.question.title())));
        if (!tiles) {
            options.add(Option.info(() -> text(this.question.body())).colour(AureliaPalette.TEXT_DIM));
        }
        for (Question.Choice choice : choices) {
            Option option = Option.action(() -> tiles ? shortLabel(choice.label()) : text(choice.label()), () -> choose(choice.id()));
            if (choice == choices.get(0)) {
                option.primary();
            }
            if (tiles) {
                HubIcon icon = icon(choice.id()).orElseThrow();
                option.picture(HubIcon.MEDIUM, HubIcon.MEDIUM, (graphics, x, y) -> icon.draw(graphics, x, y, HubIcon.MEDIUM,
                        icon.picture() ? 0xFFFFFFFF : AureliaPalette.TEXT)).tile();
                String tip = choice.label().key() + ".tip";
                if (I18n.hasTranslation(tip)) {
                    option.help(() -> Text.translatable(tip, choice.label().args().toArray()));
                }
            }
            options.add(option);
        }
        OptionList list = addDrawableChild(new OptionList(this.body, accent()).set(options));
        if (!list.children().isEmpty()) {
            setFocused(list);
            list.setFocused(list.children().get(0));
        }
    }

    private static Optional<HubIcon> icon(String choiceId) {
        return Optional.ofNullable(switch (choiceId) {
            case EditRoadsTool.EDIT -> HubIcon.EDIT;
            case EditRoadsTool.REBUILD -> HubIcon.REBUILD;
            case EditRoadsTool.REBUILD_IN -> HubIcon.REBUILD_IN;
            case EditRoadsTool.BAKE -> HubIcon.BAKE;
            case EditRoadsTool.DELETE -> HubIcon.DELETE;
            default -> null;
        });
    }

    /** A tile's short name ({@code <key>.short}), or its full one. */
    private static Text shortLabel(HudModel.Text label) {
        String key = label.key() + ".short";
        return I18n.hasTranslation(key) ? Text.translatable(key, label.args().toArray()) : text(label);
    }

    /** Sends {@code choice} to the tool in hand and closes the box (a tile, or the harness). */
    public void choose(String choice) {
        if (this.answered) {
            return;
        }
        this.answered = true;
        StratosTools.session().input(new ToolInput.Choose(choice));
        close();
    }

    /** Esc picks the way out, so the question doesn't open again. */
    @Override
    public void close() {
        if (!this.answered) {
            this.answered = true;
            StratosTools.session().input(new ToolInput.Choose(this.question.wayOut().id()));
        }
        super.close();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static Text text(HudModel.Text text) {
        return Text.translatable(text.key(), text.args().toArray());
    }
}
