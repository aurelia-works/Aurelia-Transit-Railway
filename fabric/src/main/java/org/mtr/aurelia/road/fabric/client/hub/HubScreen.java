/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.client.hub;

import com.aureliatransit.architecture.client.StationStudioClient;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.TileGrid;
import org.mtr.aurelia.road.fabric.client.StratosClient;
import org.mtr.aurelia.road.fabric.client.editor.StratosEditorClient;
import org.mtr.aurelia.road.fabric.client.tool.StratosTools;
import org.mtr.aurelia.road.fabric.client.ui.HubIcon;
import org.mtr.aurelia.road.fabric.client.ui.RoadPicture;
import org.mtr.aurelia.road.fabric.net.StratosPermissions;
import org.mtr.aurelia.road.proto.Protocol;
import org.mtr.aurelia.road.road.RoadPlanParams;
import org.mtr.aurelia.road.road.RoadProfile;
import org.mtr.aurelia.road.road.RoadsModule;
import org.mtr.aurelia.road.road.palette.BuiltInPalettes;
import org.mtr.aurelia.road.road.palette.Palette;
import org.mtr.aurelia.road.road.tool.RoadSettings;
import org.mtr.aurelia.road.tool.Tool;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The road hub (G): pick a road tool and a layout, and go. The other stops of its line are the colours, the node aids, this
 * world's jobs and the settings pages. Choosing a tool takes it in hand and closes the hub; everything else keeps it open.
 * The hub key or Esc closes it, and it doesn't pause the game.
 */
public final class HubScreen extends AureliaFrame {
    /** A palette picture beside its name. */
    private static final int PICTURE_WIDTH = 28;
    private static final int PICTURE_HEIGHT = 20;
    /** About how wide a picture on the Tools page is, and the room for its name. */
    private static final int TILE = 78;
    private static final int TILE_NAME = 12;

    private enum View { BUILD, COLOURS, NODES, WORLD, SETTINGS }

    /** The Settings page shown last, so reopening Settings returns to it. */
    private static String lastSettingsPage = HubSettings.PREVIEW;

    private View view = View.BUILD;
    /** The world task This world is asking about (Protocol.TASK_*), or null. */
    private String confirming;
    private OptionList list;
    /** The Tools page's pictures, and what each says about itself. */
    private TileGrid tools;
    private final Map<TileGrid.Tile, Text> tips = new HashMap<>();

    public HubScreen() {
        super(Text.translatable("stratos.hub.title"), null);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    // ---- The frame ----

    @Override
    protected int accent() {
        return this.view == View.SETTINGS ? AureliaPalette.LINE_SETTINGS : AureliaPalette.LINE_BUILD;
    }

    @Override
    protected boolean helpBeside() {
        return this.view != View.BUILD;
    }

    @Override
    protected Text board() {
        return switch (this.view) {
            case BUILD -> Text.translatable("stratos.hub.roads_board");
            case COLOURS -> Text.translatable("stratos.hub.palette");
            case NODES -> Text.translatable("stratos.hub.nodes");
            case WORLD -> Text.translatable("stratos.hub.world");
            case SETTINGS -> page().title();
        };
    }

    @Override
    protected Text hint() {
        return switch (this.view) {
            case BUILD -> tools != null && tools.pointed() != null && tips.containsKey(tools.pointed()) ? tips.get(tools.pointed()) : Text.translatable("stratos.hub.hint");
            case COLOURS -> Text.translatable("stratos.hub.palette_own");
            case NODES -> Text.translatable("stratos.hub.nodes_key", StratosTools.NODES_KEY.getBoundKeyLocalizedText());
            case WORLD, SETTINGS -> Text.empty();
        };
    }

    @Override
    protected List<Line> lines() {
        List<Stop> roads = new ArrayList<>();
        roads.add(stop("stratos.hub.tools", View.BUILD));
        roads.add(stop("stratos.hub.palette", View.COLOURS));
        roads.add(stop("stratos.hub.nodes", View.NODES));
        if (StratosEditorClient.editingEnabled()) {
            roads.add(stop("stratos.hub.world", View.WORLD));
        }
        List<Stop> settings = HubSettings.pages().stream().map(page -> new Stop(page.title(),
                this.view == View.SETTINGS && page.id().equals(page().id()), () -> {
                    lastSettingsPage = page.id();
                    show(View.SETTINGS);
                })).toList();
        boolean inSettings = this.view == View.SETTINGS;
        return List.of(new Line(Text.translatable("stratos.module.roads"), AureliaPalette.LINE_BUILD, !inSettings, () -> show(View.BUILD), roads),
                new Line(Text.translatable("stratos.hub.settings"), AureliaPalette.LINE_SETTINGS, inSettings, () -> show(View.SETTINGS), settings));
    }

    private Stop stop(String key, View to) {
        return new Stop(Text.translatable(key), this.view == to, () -> show(to));
    }

    private void show(View next) {
        this.view = next;
        this.confirming = null;
        clearAndInit();
    }

    @Override
    protected void build() {
        this.list = null;
        this.tools = null;
        if (this.view == View.BUILD) {
            buildTools();
        } else {
            this.list = addDrawableChild(new OptionList(this.body, accent()).set(options()));
        }
    }

    private void refresh() {
        this.list.set(options());
    }

    private List<Option> options() {
        return switch (this.view) {
            case BUILD -> List.of();
            case COLOURS -> paletteOptions();
            case NODES -> nodeOptions();
            case WORLD -> worldOptions();
            case SETTINGS -> settingsOptions();
        };
    }

    // ---- Tools and layouts ----

    /** Every tool and every road as a picture: a press on a tool takes it in hand, a press on a road makes new roads that one. */
    private void buildTools() {
        RoadSettings settings = StratosTools.roadSettings();
        Tool active = StratosTools.session().active().orElse(null);
        int room = this.body.w() - 12;
        List<Tool> all = StratosTools.tools(RoadsModule.ID);
        // the tools fill the first row where they fit
        int columns = room / TILE >= all.size() - 1 && room / Math.max(1, all.size()) >= 58 ? all.size() : Math.max(2, room / TILE);
        int wide = room / columns - 2;
        int high = Math.min(56, wide * 5 / 8 + TILE_NAME);
        this.tips.clear();
        List<TileGrid.Tile> tiles = new ArrayList<>();
        tiles.add(TileGrid.Tile.heading(Text.translatable(all.isEmpty() ? "stratos.hub.no_tools" : "stratos.hub.pick_tool")));
        for (Tool tool : all) {
            HubIcon icon = HubIcon.forTool(tool.id());
            boolean big = high - TILE_NAME >= 2 * HubIcon.LARGE && wide >= 2 * HubIcon.LARGE;
            TileGrid.Tile tile = tile(Text.translatable(tool.titleKey()), wide, (graphics, box) -> {
                int size = big ? 2 * HubIcon.LARGE : HubIcon.LARGE;
                graphics.getMatrices().push();
                graphics.getMatrices().translate(box.x() + (box.w() - size) / 2F, box.y() + (box.h() - size) / 2F, 0);
                graphics.getMatrices().scale(size / (float) HubIcon.LARGE, size / (float) HubIcon.LARGE, 1);
                draw(graphics, icon, 0, 0, HubIcon.LARGE);
                graphics.getMatrices().pop();
            }, () -> tool == active, () -> chooseTool(tool.id()));
            if (I18n.hasTranslation(tool.titleKey() + ".tip")) {
                this.tips.put(tile, Text.translatable(tool.titleKey() + ".tip"));
            }
            tiles.add(tile);
        }
        tiles.add(TileGrid.Tile.heading(Text.translatable("stratos.hub.layout")));
        for (RoadProfile profile : StratosTools.layouts()) {
            String id = profile.id();
            String brief = "stratos.road.profile.short." + id;
            TileGrid.Tile tile = tile(Text.translatable(I18n.hasTranslation(brief) ? brief : "stratos.road.profile." + id), wide,
                    (graphics, box) -> RoadPicture.draw(graphics, profile, settings.palette(), box.x(), box.y(), box.w(), box.h()),
                    () -> settings.profile() == profile, () -> StratosTools.chooseLayout(id));
            this.tips.put(tile, Text.translatable("stratos.road.profile." + id).append(". ").append(Text.translatable("stratos.hub.layout_tip", profile.width())));
            tiles.add(tile);
        }
        this.tools = addDrawableChild(new TileGrid(this.body, accent(), high).set(tiles));
        if (StratosTools.toolActive()) {
            foot(Text.translatable("stratos.hub.put_away"), false, this::putToolAway);
        }
        foot(Text.translatable("screen.aurelia_transit_architecture.station_wrench.studio"), false, StationStudioClient::open);
    }

    /** A picture with its name under it. */
    private TileGrid.Tile tile(Text name, int wide, TileGrid.Painter picture, BooleanSupplier chosen, Runnable press) {
        return new TileGrid.Tile(name, wide, (graphics, box) -> {
            picture.draw(graphics, new Box(box.x() + 1, box.y() + 1, box.w() - 2, box.h() - TILE_NAME));
            String text = OptionList.fitted(this.textRenderer, name.getString(), box.w() - 4);
            graphics.drawText(this.textRenderer, text, box.x() + (box.w() - this.textRenderer.getWidth(text) + 1) / 2, box.bottom() - 10,
                    chosen.getAsBoolean() ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
        }, chosen, press);
    }

    private void chooseTool(String toolId) {
        StratosTools.select(toolId);
        close();
    }

    private void putToolAway() {
        StratosTools.leave();
        close();
    }

    // ---- Colours and node aids ----

    private List<Option> paletteOptions() {
        List<Option> options = new ArrayList<>();
        RoadSettings settings = StratosTools.roadSettings();
        for (Palette palette : settings.palettes().all()) {
            String id = palette.id();
            Option option = Option.action(() -> paletteName(palette), () -> {
                StratosTools.choosePalette(id);
                show(View.BUILD);
            }).picture(PICTURE_WIDTH, PICTURE_HEIGHT, (graphics, x, y) -> RoadPicture.draw(graphics, settings.profile(), palette, x, y,
                    PICTURE_WIDTH, PICTURE_HEIGHT)).chosen(() -> palette.id().equals(settings.palette().id())).help("stratos.hub.palette_tip");
            if (!BuiltInPalettes.isBuiltIn(id)) {
                option.detail("stratos.hub.yours");
            }
            options.add(option);
        }
        return options;
    }

    private List<Option> nodeOptions() {
        List<Option> options = new ArrayList<>();
        RoadSettings settings = StratosTools.roadSettings();
        for (RoadPlanParams.NodeAids aids : List.of(RoadPlanParams.NodeAids.TRACK, RoadPlanParams.NodeAids.WOOL,
                RoadPlanParams.NodeAids.PREORIENTED, RoadPlanParams.NodeAids.NONE)) {
            boolean usable = switch (aids) {
                case TRACK -> settings.trackAvailable();
                case PREORIENTED -> settings.mtrNodesAvailable();
                case WOOL, NONE -> true;
            };
            HubIcon icon = HubIcon.forNodeAids(aids);
            Option option = Option.action(() -> nodeAidsName(aids), () -> {
                StratosTools.chooseNodeAids(aids);
                show(View.BUILD);
            }).picture(HubIcon.SMALL, HubIcon.SMALL, (graphics, x, y) -> draw(graphics, icon, x, y, HubIcon.SMALL))
                    .chosen(() -> settings.nodeAids() == aids).enabled(() -> usable).help("stratos.hub.nodes_tip");
            if (!usable) {
                option.detail(aids == RoadPlanParams.NodeAids.TRACK ? "stratos.hub.nodes.track_unavailable" : "stratos.hub.nodes.mtr_unavailable");
            }
            options.add(option);
        }
        return options;
    }

    // ---- This world ----

    /** The jobs for every road in this world; or the question about the one just pressed. */
    private List<Option> worldOptions() {
        if (this.confirming != null) {
            return confirmOptions();
        }
        boolean blocks = StratosEditorClient.stratosBlocks();
        // P9: the world's driving side; the row offers the other one. It needs no Stratos blocks, so it is never greyed out.
        boolean keepsRight = StratosEditorClient.drivingSide() == RoadPlanParams.DrivingSide.RHT;
        return List.of(
                Option.info(() -> Text.translatable(blocks ? "stratos.hub.world.warning" : "stratos.hub.world.none"))
                        .colour(blocks ? AureliaPalette.CAUTION : AureliaPalette.TEXT_DIM),
                Option.heading("stratos.hub.world.jobs"),
                task("stratos.hub.world.bake", Protocol.TASK_BAKE_WORLD).enabled(() -> blocks),
                task("stratos.hub.world.redraw", Protocol.TASK_REDRAW_MARKINGS).enabled(() -> blocks),
                task(keepsRight ? "stratos.hub.world.drive_left" : "stratos.hub.world.drive_right",
                        keepsRight ? Protocol.TASK_DRIVE_LEFT : Protocol.TASK_DRIVE_RIGHT));
    }

    private Option task(String key, String task) {
        return Option.action(key, () -> {
            this.confirming = task;
            refresh();
        }).help(key + "_tip");
    }

    private List<Option> confirmOptions() {
        String base = switch (this.confirming) {
            case Protocol.TASK_BAKE_WORLD -> "stratos.hub.world.bake";
            case Protocol.TASK_REDRAW_MARKINGS -> "stratos.hub.world.redraw";
            case Protocol.TASK_DRIVE_LEFT -> "stratos.hub.world.drive_left";
            default -> "stratos.hub.world.drive_right";
        };
        List<Option> options = new ArrayList<>();
        options.add(Option.info(() -> Text.translatable(base + "_confirm")));
        options.add(Option.action(base + "_go", () -> confirm(this.confirming)).primary());
        options.add(Option.action("stratos.hub.world.cancel", () -> {
            this.confirming = null;
            refresh();
        }));
        // P9: the operator's override of a driving-side switch (every player's roads) is a second choice of its own
        if (Protocol.isDriveTask(this.confirming) && mayOverride()) {
            options.add(Option.action("stratos.hub.world.drive_all",
                    () -> confirm(Protocol.drivesRight(this.confirming) ? Protocol.TASK_DRIVE_RIGHT_ALL : Protocol.TASK_DRIVE_LEFT_ALL))
                    .help("stratos.hub.world.drive_all_tip"));
        }
        return options;
    }

    /**
     * Whether to offer the driving-side override: an operator (or the singleplayer world's owner, who holds every node) can use it.
     * Only what the hub shows: the server checks {@code stratos.admin} itself, so a client that sends it anyway is refused.
     */
    private boolean mayOverride() {
        return this.client != null && (this.client.isInSingleplayer() || this.client.player != null && this.client.player.hasPermissionLevel(StratosPermissions.ADMIN_LEVEL));
    }

    /** Sends the world task that was asked about and closes the hub. */
    private void confirm(String task) {
        this.confirming = null;
        StratosEditorClient.task(task);
        close();
    }

    // ---- Settings ----

    private static HubSettings.Page page() {
        List<HubSettings.Page> pages = HubSettings.pages();
        return pages.stream().filter(each -> each.id().equals(lastSettingsPage)).findFirst().orElse(pages.get(0));
    }

    private List<Option> settingsOptions() {
        HubSettings.Page page = page();
        List<Option> options = new ArrayList<>();
        page.rows().get().forEach(row -> options.add(option(row)));
        page.resetAll().ifPresent(reset -> options.add(Option.action("stratos.hub.settings.reset_all", () -> {
            reset.run();
            refresh();
        }).help("stratos.hub.settings.reset_all_tip")));
        return options;
    }

    /** One row of a settings page; values are read again after every change. */
    private Option option(HubSettings.Row row) {
        if (row instanceof HubSettings.Note note) {
            return Option.info(note::text).colour(AureliaPalette.TEXT_DIM);
        }
        if (row instanceof HubSettings.Choice choice) {
            return Option.segments(choice.label(), choice.options(), choice.chosen(), index -> {
                choice.choose().accept(index);
                refresh();
            }).help(() -> {
                int index = choice.chosen().getAsInt();
                return index < choice.optionTips().size() ? choice.optionTips().get(index) : choice.tip();
            });
        }
        if (row instanceof HubSettings.Toggle toggle) {
            return Option.toggle(toggle.label(), toggle.on(), () -> toggle.set().accept(!toggle.on().getAsBoolean())).help(toggle::tip);
        }
        if (row instanceof HubSettings.Stepper stepper) {
            // the middle segment is the value; left and right of it step down and up, also with the arrow keys
            return Option.segments(stepper.label(), List.of(Text.literal("\u2212"), stepper.value().get(), Text.literal("+")), () -> 1, index -> {
                (index == 0 ? stepper.down() : index == 2 ? stepper.up() : (Runnable) () -> { }).run();
                refresh();
            }).help(stepper::tip);
        }
        HubSettings.Measure measure = (HubSettings.Measure) row;
        return Option.action(measure::label, measure.press()).detail(() -> Text.translatable("stratos.hub.settings.measure_line",
                measure.button(), measure.status().get())).help(measure::tip);
    }

    // ---- Input ----

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (StratosClient.OPEN_HUB.matchesKey(keyCode, scanCode)) {
            close();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.confirming != null) {
            this.confirming = null;
            refresh();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static void draw(net.minecraft.client.gui.DrawContext graphics, HubIcon icon, int x, int y, int size) {
        icon.draw(graphics, x, y, size, icon.picture() ? 0xFFFFFFFF : AureliaPalette.TEXT);
    }

    /** How the hub names a palette: a built-in one by its lang key, any other by its file's name, else its id. */
    static Text paletteName(Palette palette) {
        return BuiltInPalettes.isBuiltIn(palette.id()) ? Text.translatable("stratos.palette." + palette.id())
                : Text.literal(palette.name().orElse(palette.id()));
    }

    static Text nodeAidsName(RoadPlanParams.NodeAids aids) {
        return Text.translatable(switch (aids) {
            case TRACK -> "stratos.tool.value.nodes_track";
            case WOOL -> "stratos.tool.value.nodes_wool";
            case PREORIENTED -> "stratos.tool.value.nodes_mtr";
            case NONE -> "stratos.tool.value.nodes_none";
        });
    }
}
