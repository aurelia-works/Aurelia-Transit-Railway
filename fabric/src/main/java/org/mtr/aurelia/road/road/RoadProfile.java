/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.road;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A road's cross-section (spec roads-v1 §2): its id (such as {@code city-17}), its group and its sections from left to
 * right. The reference line runs down the middle: through the centre of the middle column for odd widths, along the
 * block edge between the two middle columns for even widths. Built-in profiles live in {@link RoadProfiles} and are
 * checked by {@link ProfileValidator}; a profile made here may be invalid until it is validated.
 */
public record RoadProfile(String id, RoadGroup group, List<Section> sections) {
    public RoadProfile {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(group, "group");
        sections = List.copyOf(sections);
    }

    /**
     * This layout with each gutter between two lanes (the highway's central strip) made a {@link Band#BARRIER}, which stands a
     * block up. The same layout where it has none.
     */
    public RoadProfile withCentralBarrier() {
        List<Section> sections = new ArrayList<>(this.sections);
        boolean laneBefore = false;
        for (int i = 0; i < sections.size(); i++) {
            Section section = sections.get(i);
            if (section.band() == Band.GUTTER && laneBefore && laneAfter(i)) {
                sections.set(i, Section.of(Band.BARRIER, section.width()));
            }
            laneBefore |= section.band() == Band.LANE;
        }
        return new RoadProfile(this.id, this.group, sections);
    }

    private boolean laneAfter(int index) {
        for (int i = index + 1; i < this.sections.size(); i++) {
            if (this.sections.get(i).band() == Band.LANE) {
                return true;
            }
        }
        return false;
    }

    /**
     * The tracks of a rail median (brief 4), left to right, as lanes are: each {@link Band#TRACK} column's offset from the
     * reference line. Trains run both ways on each, so their direction is the side they are on. Empty for a road without one.
     */
    public List<Lane> tracks() {
        List<Lane> tracks = new ArrayList<>();
        int total = this.width();
        int start = 0;
        for (Section section : this.sections) {
            if (section.band() == Band.TRACK) {
                int offset = 2 * start + section.width() - total;
                tracks.add(new Lane(tracks.size(), offset, Lane.Direction.of(offset)));
            }
            start += section.width();
        }
        return List.copyOf(tracks);
    }

    /** Whether it has a rail median (brief 4). */
    public boolean railMedian() {
        return !this.tracks().isEmpty();
    }

    /** The total width in blocks. */
    public int width() {
        int width = 0;
        for (Section section : this.sections) {
            width += section.width();
        }
        return width;
    }

    /** True for odd widths: the reference line runs through a block centre. False for even widths: along a block edge. */
    public boolean referenceOnBlockCentre() {
        return this.width() % 2 == 1;
    }

    /**
     * The lanes, left to right. A lane's centre is {@code 2·start + width} half blocks from the road's left edge and
     * the reference line is {@code width()} half blocks from it, so the offset is the difference (exact).
     */
    public List<Lane> lanes() {
        List<Lane> lanes = new ArrayList<>();
        int total = this.width();
        int start = 0;
        for (Section section : this.sections) {
            if (section.band() == Band.LANE) {
                int offset = 2 * start + section.width() - total;
                lanes.add(new Lane(lanes.size(), offset, this.group.oneWay() ? Lane.Direction.FORWARD : Lane.Direction.of(offset)));
            }
            start += section.width();
        }
        return List.copyOf(lanes);
    }

    /**
     * This profile painted as a palette's country paints it ({@code PaletteFile}): dashed lines in {@code dash}, and the
     * lines that divide the two directions in {@code centre}: its centre line, and on a divided road the edge lines beside
     * the middle. A yellow centre line between two or more lanes each way is a solid double yellow, as on US streets.
     */
    public RoadProfile forCountry(Optional<LineMarking.Colour> centre, Optional<LineMarking.Dash> dash) {
        boolean wide = lanesEachWay() >= 2;
        List<Section> painted = new ArrayList<>(this.sections.size());
        for (int i = 0; i < this.sections.size(); i++) {
            Section section = this.sections.get(i);
            if (section.marking().isEmpty()) {
                painted.add(section);
                continue;
            }
            LineMarking marking = section.marking().get();
            if (dash.isPresent() && !marking.isSolid()) {
                marking = new LineMarking(marking.colour(), dash.get().mark(), dash.get().gap());
            }
            boolean dividing = section.band() == Band.CENTRE_LINE || section.band() == Band.EDGE && (median(i - 1, -1) || median(i + 1, 1));
            if (centre.isPresent() && dividing) {
                marking = section.band() == Band.CENTRE_LINE && centre.get() == LineMarking.Colour.YELLOW && wide
                        ? LineMarking.solid(LineMarking.Colour.DOUBLE_YELLOW)
                        : new LineMarking(centre.get(), marking.mark(), marking.gap());
            }
            painted.add(new Section(section.band(), section.width(), Optional.of(marking)));
        }
        return new RoadProfile(this.id, this.group, painted);
    }

    private int lanesEachWay() {
        int left = 0;
        int right = 0;
        for (Lane lane : lanes()) {
            if (lane.offsetHalfBlocks() < 0) {
                left++;
            } else if (lane.offsetHalfBlocks() > 0) {
                right++;
            }
        }
        return StrictMath.min(left, right);
    }

    /**
     * Whether the section at {@code index} divides the two directions: a central reservation or barrier, or a gutter with
     * an edge line on its far side too (a dual carriageway's narrow middle), found looking {@code step} away from the line.
     */
    private boolean median(int index, int step) {
        if (index < 0 || index >= this.sections.size()) {
            return false;
        }
        Band band = this.sections.get(index).band();
        if (band == Band.GUTTER) {
            int far = index + step;
            return far >= 0 && far < this.sections.size() && this.sections.get(far).band() == Band.EDGE;
        }
        return band == Band.CENTRAL_RESERVATION || band == Band.BARRIER;
    }
}
