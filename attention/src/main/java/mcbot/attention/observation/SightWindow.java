package mcbot.attention.observation;

import java.util.ArrayList;
import java.util.List;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** One server-thread writer. Query workers take an immutable snapshot without waiting for a tick. */
public final class SightWindow {
    public static final int INTERVAL = 4;
    public static final int MAX_CONTACTS = 8;
    private static final int CAPACITY = 5;
    private volatile List<ObservedFrame> recent = List.of();

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public void publish(@InfoParam(ParamTag.EVIDENCE) ObservedFrame frame) {
        var prior = recent;
        if (frame == null || frame.getBinding() == null || frame.getWorldTick() == null || frame.getTick() < 0
                || frame.getWorldTick() < 0 || frame.getContacts().size() > MAX_CONTACTS) {
            recent = List.of();
            return;
        }
        if (!prior.isEmpty()) {
            var last = prior.get(prior.size() - 1);
            long gap = frame.getTick() - last.getTick();
            if (last.getBinding() != frame.getBinding()) prior = List.of();
            else if (gap <= 0) return;
            else if (gap > INTERVAL + 2 || frame.getWorldTick() - last.getWorldTick() != gap) prior = List.of();
        }
        var next = new ArrayList<ObservedFrame>(CAPACITY);
        next.addAll(prior.subList(Math.max(0, prior.size() + 1 - CAPACITY), prior.size()));
        next.add(frame);
        recent = List.copyOf(next);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.MEMORY})
    public List<ObservedFrame> snapshot() {
        return recent;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.MEMORY})
    public List<ObservedFrame> snapshot(@InfoParam(ParamTag.SUBJECT) Object binding) {
        var rows = recent;
        return !rows.isEmpty() && rows.get(0).getBinding() == binding ? rows : List.of();
    }
}
