package mcbot.aniruf.motion.scheduler;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.motion.exception.MotionException;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;

/** Per-session arbitration of one tick's offers. Use from the session tick thread. */
public final class AnirufActionScheduler {
    @RequiredArgsConstructor
    private static final class Candidate {
        @InfoParam(ParamTag.GOAL)
        final ActionOffer offer;
        final EnumSet<ActionLane> lanes;
    }

    @InfoParam(ParamTag.COLLECTION)
    private final List<Candidate> offers = new ArrayList<>();
    @InfoParam(ParamTag.COLLECTION)
    private final Map<ActionLane, Long> incumbents = new EnumMap<>(ActionLane.class);

    /** Submits an offer for the next scheduler tick. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public void submit(@InfoParam(ParamTag.GOAL) ActionOffer offer) {
        submitTogether(offer);
    }

    /** Run the callback once only if every requested lane is granted in this frame. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public void submitTogether(@InfoParam(ParamTag.GOAL) ActionOffer offer, ActionLane... additional) {
        MotionException.required(offer, "offer");
        offers.add(new Candidate(offer, EnumSet.of(offer.lane(), additional)));
    }

    /** Removes the owner's pending offers and tie preference in all lanes. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void withdraw(@InfoParam(ParamTag.OWNER) long owner) {
        offers.removeIf(candidate -> candidate.offer.owner() == owner);
        incumbents.values().removeIf(incumbent -> incumbent == owner);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    void apply(AnirufTickSink sink) {
        MotionException.required(sink, "sink");
        if (offers.isEmpty()) {
            incumbents.clear();
            return;
        }

        Map<ActionLane, Candidate> winners = new EnumMap<>(ActionLane.class);
        while (true) {
            winners.clear();
            for (var candidate : offers) {
                for (var lane : candidate.lanes) {
                    var current = winners.get(lane);
                    if (current == null || outranks(candidate.offer, current.offer, incumbents.get(lane))) {
                        winners.put(lane, candidate);
                    }
                }
            }
            // Drop the highest-priority partially granted bundle and let other producers claim the freed lanes.
            Candidate partial = null;
            for (var candidate : winners.values()) {
                if (candidate.lanes.size() > 1 && !candidate.lanes.stream().allMatch(l -> winners.get(l) == candidate)
                        && (partial == null || candidate.offer.effectivePriority() > partial.offer.effectivePriority())) {
                    partial = candidate;
                }
            }
            if (partial == null) break;
            offers.remove(partial);
        }

        offers.clear();
        incumbents.clear();
        winners.forEach((lane, winner) -> incumbents.put(lane, winner.offer.owner()));
        winners.forEach((lane, winner) -> {
            if (lane == winner.offer.lane()) winner.offer.sink().accept(sink);
        });
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static boolean outranks(@InfoParam(ParamTag.GOAL) ActionOffer offer,
            @InfoParam(ParamTag.GOAL) ActionOffer winner, Long incumbent) {
        if (offer.effectivePriority() != winner.effectivePriority()) {
            return offer.effectivePriority() > winner.effectivePriority();
        }
        if (incumbent != null) {
            if (offer.owner() == incumbent) {
                return true;
            }
            if (winner.owner() == incumbent) {
                return false;
            }
        }
        return offer.owner() <= winner.owner();
    }
}