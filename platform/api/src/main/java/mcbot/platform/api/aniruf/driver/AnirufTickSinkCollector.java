package mcbot.platform.api.aniruf.driver;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.activity.AnirufActivitySink;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufMeleePressActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufUseActivityParam;
import mcbot.platform.api.aniruf.control.AnirufControlSink;
import mcbot.platform.api.aniruf.control.domain.AnirufControlOfferParam;
import mcbot.platform.api.aniruf.frame.AnirufActionFrame;

/** Mutable {@link AnirufTickSink} for one driver tick. */
public final class AnirufTickSinkCollector implements AnirufTickSink, AnirufControlSink, AnirufActivitySink {

    @InfoParam(ParamTag.EVIDENCE)
    private final AnirufActionFrame pulses = AnirufActionFrame.empty();
    @InfoParam(ParamTag.GOAL)
    private final List<AnirufControlOfferParam> controlOffers = new ArrayList<>();
    @InfoParam(ParamTag.COLLECTION)
    private final Set<String> revokedControlSources = new HashSet<>();
    @InfoParam(ParamTag.GOAL)
    private final List<AnirufDigActivityParam> digs = new ArrayList<>();
    @InfoParam(ParamTag.GOAL)
    private final List<AnirufMeleePressActivityParam> meleePresses = new ArrayList<>();
    @InfoParam(ParamTag.GOAL)
    private final List<AnirufUseActivityParam> uses = new ArrayList<>();
    @InfoParam(ParamTag.COLLECTION)
    private final List<Long> releases = new ArrayList<>();
    @InfoParam(ParamTag.COLLECTION)
    private final List<Long> cancels = new ArrayList<>();

    private AnirufTickSinkCollector() {}

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public static AnirufTickSinkCollector create() {
        return new AnirufTickSinkCollector();
    }

    /** Even a release, cancel or revoke is an explicit action this tick. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public boolean isEmpty() {
        return pulses.isEmpty() && controlOffers.isEmpty() && revokedControlSources.isEmpty()
                && digs.isEmpty() && meleePresses.isEmpty() && uses.isEmpty()
                && releases.isEmpty() && cancels.isEmpty();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public AnirufActionFrame pulses() {
        return pulses;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public AnirufControlSink control() {
        return this;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public AnirufActivitySink activity() {
        return this;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTENTION})
    @Override
    public void offer(@InfoParam(ParamTag.GOAL) AnirufControlOfferParam offer) {
        if (offer == null || offer.getSourceId() == null) {
            return;
        }
        if (revokedControlSources.remove(offer.getSourceId())) {
            // fresh offer replaces prior revoke in the same tick
        }
        controlOffers.add(offer);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public void revoke(@InfoParam(ParamTag.SOURCE) String sourceId) {
        if (sourceId == null) {
            return;
        }
        revokedControlSources.add(sourceId);
        controlOffers.removeIf(o -> sourceId.equals(o.getSourceId()));
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.DESTRUCTION, MethodTag.INTENTION})
    @Override
    public void dig(@InfoParam(ParamTag.GOAL) AnirufDigActivityParam param) {
        if (param != null) {
            digs.add(param);
        }
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.INTENTION})
    @Override
    public void meleePress(@InfoParam(ParamTag.GOAL) AnirufMeleePressActivityParam param) {
        if (param != null) {
            meleePresses.add(param);
        }
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION})
    @Override
    public void use(@InfoParam(ParamTag.GOAL) AnirufUseActivityParam param) {
        if (param != null) {
            uses.add(param);
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public void release(@InfoParam(ParamTag.IDENTITY) long requestId) {
        releases.add(requestId);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    @Override
    public void cancel(@InfoParam(ParamTag.IDENTITY) long requestId) {
        cancels.add(requestId);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public List<AnirufControlOfferParam> controlOffers() {
        List<AnirufControlOfferParam> filtered = new ArrayList<>();
        for (AnirufControlOfferParam offer : controlOffers) {
            if (!revokedControlSources.contains(offer.getSourceId())) {
                filtered.add(offer);
            }
        }
        return filtered;
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.DESTRUCTION, MethodTag.INTENTION})
    public List<AnirufDigActivityParam> digs() {
        return List.copyOf(digs);
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.INTENTION})
    public List<AnirufMeleePressActivityParam> meleePresses() {
        return List.copyOf(meleePresses);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION})
    public List<AnirufUseActivityParam> uses() {
        return List.copyOf(uses);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public List<Long> releases() {
        return List.copyOf(releases);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    public List<Long> cancels() {
        return List.copyOf(cancels);
    }
}
