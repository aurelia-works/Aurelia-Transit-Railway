/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.preview;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Locale;
import java.util.Objects;

/**
 * The preview's settings a player keeps across restarts (task UI-1c), from the hub's Settings: whether faces are shown or
 * only outlines, how faces are drawn with a shader pack, whether the curve tool draws its tightest turn as a ring, and how
 * worn road paint is drawn. Kept in config/aurelia/roads/client.json beside the road choices,
 * and read as leniently: anything missing, unknown or unreadable stands for the default.
 */
public record PreviewChoices(boolean outlinesOnly, ShaderFaces shaderFaces, boolean rings, PaintWearLevel paintWear) {
    /** Faces shown, drawn as Auto says: what a new player starts with. */
    public static final PreviewChoices DEFAULT = new PreviewChoices(false, ShaderFaces.AUTO, true, PaintWearLevel.LIGHT);

    /**
     * How the faces are drawn with a shader pack (owner, 2026-10-15). Stratos draws them two ways, as the pack's basic
     * geometry and as a translucent entity, so every pack shows at least one (F-4); BSL and Bliss show both, so their faces
     * look more solid than intended.
     */
    public enum ShaderFaces {
        /** Once with the packs known to show both draws (BSL and Bliss, by the pack's file name), twice with any other. */
        AUTO,
        /** Both draws, whatever the pack. */
        BOTH,
        /** One draw only, the translucent entity's, whatever the pack. */
        ONE;

        /** The packs Auto draws once with, as words in their file names (lower case). */
        static final String[] DRAWN_ONCE = {"bsl", "bliss"};

        /** Whether the faces are drawn once with the pack whose file name is {@code packName}; twice otherwise. */
        public boolean once(String packName) {
            return switch (this) {
                case BOTH -> false;
                case ONE -> true;
                case AUTO -> {
                    String name = packName == null ? "" : packName.toLowerCase(Locale.ROOT);
                    for (String known : DRAWN_ONCE) {
                        if (name.contains(known)) {
                            yield true;
                        }
                    }
                    yield false;
                }
            };
        }
    }

    /** How worn road paint is drawn ({@code PaintWear}): its wear from 0 to 1. */
    public enum PaintWearLevel {
        NONE(0F),
        LIGHT(0.4F),
        WORN(0.8F);

        private final float wear;

        PaintWearLevel(float wear) {
            this.wear = wear;
        }

        public float wear() {
            return this.wear;
        }
    }

    /** Choices from before paint wear: lightly worn, the default. */
    /** Choices from before the rings and paint wear: rings shown, lightly worn. */
    public PreviewChoices(boolean outlinesOnly, ShaderFaces shaderFaces) {
        this(outlinesOnly, shaderFaces, true, PaintWearLevel.LIGHT);
    }

    /** Choices from before paint wear: lightly worn. */
    public PreviewChoices(boolean outlinesOnly, ShaderFaces shaderFaces, boolean rings) {
        this(outlinesOnly, shaderFaces, rings, PaintWearLevel.LIGHT);
    }

    /** Choices from before the rings: they are shown. */
    public PreviewChoices(boolean outlinesOnly, ShaderFaces shaderFaces, PaintWearLevel paintWear) {
        this(outlinesOnly, shaderFaces, true, paintWear);
    }

    public PreviewChoices {
        Objects.requireNonNull(shaderFaces, "shaderFaces");
        Objects.requireNonNull(paintWear, "paintWear");
    }

    public PreviewChoices withOutlinesOnly(boolean outlinesOnly) {
        return new PreviewChoices(outlinesOnly, this.shaderFaces, this.rings, this.paintWear);
    }

    public PreviewChoices withShaderFaces(ShaderFaces shaderFaces) {
        return new PreviewChoices(this.outlinesOnly, shaderFaces, this.rings, this.paintWear);
    }


    /** Adds the choices to the file's JSON {@code object}: {@code "faces": "shown"} or {@code "outlines_only"}, and {@code "shaderFaces"}. */
    public void writeTo(JsonObject object) {
        object.addProperty("faces", this.outlinesOnly ? "outlines_only" : "shown");
        object.addProperty("shaderFaces", this.shaderFaces.name().toLowerCase(Locale.ROOT));
        if (!this.rings) { // written only when hidden, so the file with the rings shown is as it was before them
            object.addProperty("rings", "hidden");
        }
        if (this.paintWear != DEFAULT.paintWear) { // written only when changed, so a file at the default is as it was before
            object.addProperty("paintWear", this.paintWear.name().toLowerCase(Locale.ROOT));
        }
    }

    /** The choices in {@code text}, each one missing or unreadable taken from {@link #DEFAULT}; all of it if {@code text} isn't a JSON object. */
    public static PreviewChoices fromJson(String text) {
        JsonObject object;
        try {
            JsonElement parsed = JsonParser.parseString(text);
            if (!parsed.isJsonObject()) {
                return DEFAULT;
            }
            object = parsed.getAsJsonObject();
        } catch (RuntimeException e) {
            return DEFAULT;
        }
        String faces = string(object, "faces");
        String shaderFaces = string(object, "shaderFaces");
        ShaderFaces drawn = DEFAULT.shaderFaces;
        if (shaderFaces != null) {
            for (ShaderFaces value : ShaderFaces.values()) {
                if (value.name().equalsIgnoreCase(shaderFaces)) {
                    drawn = value;
                }
            }
        }
        String paintWear = string(object, "paintWear");
        PaintWearLevel worn = DEFAULT.paintWear;
        if (paintWear != null) {
            for (PaintWearLevel value : PaintWearLevel.values()) {
                if (value.name().equalsIgnoreCase(paintWear)) {
                    worn = value;
                }
            }
        }
        return new PreviewChoices("outlines_only".equals(faces), drawn, !"hidden".equals(string(object, "rings")), worn);
    }

    private static String string(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value instanceof JsonPrimitive primitive && primitive.isString() ? primitive.getAsString() : null;
    }
}
