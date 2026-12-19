package mcbot.platform.api.aniruf.slice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;

/** Immutable frozen slice timeline; built via {@link AnirufSliceTimeline}. */
public final class AnirufSlicePlan {

    @InfoParam(ParamTag.COLLECTION)
    final List<Entry> entries;
    @InfoParam(ParamTag.CONSTRAINT)
    final int maxEndExclusive;

    AnirufSlicePlan(@InfoParam(ParamTag.COLLECTION) List<Entry> entries,
            @InfoParam(ParamTag.CONSTRAINT) int maxEndExclusive) {
        this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
        this.maxEndExclusive = maxEndExclusive;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public int maxEndExclusive() {
        return maxEndExclusive;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void contributeAt(int sliceTick,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self, AnirufTickSink sink) {
        for (Entry entry : entries) {
            if (sliceTick >= entry.startInclusive && sliceTick < entry.endExclusive) {
                entry.cell.contribute(self, sliceTick, sink);
            }
        }
    }

    static final class Entry {
        final int startInclusive;
        final int endExclusive;
        @InfoParam(ParamTag.POSITION)
        final AnirufSliceCell cell;

        Entry(int startInclusive, int endExclusive, @InfoParam(ParamTag.POSITION) AnirufSliceCell cell) {
            this.startInclusive = startInclusive;
            this.endExclusive = endExclusive;
            this.cell = cell;
        }
    }
}