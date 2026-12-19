package mcbot.attention.observation;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.attention.observation.domain.PassiveVisualFocus;
import mcbot.attention.observation.enums.PassiveVisualReason;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Prioritizes positive observations and suppresses subjects whose visual evidence was already delivered. */
public final class PassiveVisualAttention {
    private static final int MAX_PRESENTED = 2 * SightWindow.MAX_CONTACTS;
    private static final int RESEND_INTERVAL = 20;
    private static final double CHANGED_POSITION = 1.25;
    private final Map<SubjectKey, PassiveVisualFocus> presented = new LinkedHashMap<>();
    private Object binding;

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public synchronized List<PassiveVisualFocus> select(@InfoParam(ParamTag.EVIDENCE) List<ObservedFrame> history,
            @InfoParam({ParamTag.IDENTITY, ParamTag.PARTICIPANT}) UUID speaker) {
        if (history.isEmpty()) return List.of();
        var latest = history.get(history.size() - 1);
        if (binding != latest.getBinding()) {
            binding = latest.getBinding();
            presented.clear();
        }
        var previous = history.size() < 2 ? null : history.get(history.size() - 2);
        return latest.getContacts().entrySet().stream().map(entry -> {
            var subject = entry.getKey();
            var contact = entry.getValue();
            var prior = previous == null ? null : previous.getContacts().get(subject);
            var reason = reason(subject, contact, prior, speaker);
            if (reason == null || !fresh(latest, subject, contact, previous, prior, reason)) return null;
            return new PassiveVisualFocus(latest, subject, reason);
        }).filter(Objects::nonNull).sorted(Comparator.comparing(PassiveVisualFocus::getReason)
                .thenComparingDouble(focus -> focus.getFrame().getContacts().get(focus.getSubject())
                        .getPosition().distanceTo(latest.getEye()))
                .thenComparing(focus -> focus.getSubject().getIdentity())).toList();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public synchronized void presented(@InfoParam(ParamTag.EVIDENCE) PassiveVisualFocus focus) {
        if (focus.getFrame().getBinding() != binding) return;
        presented.remove(focus.getSubject());
        presented.put(focus.getSubject(), focus);
        if (presented.size() > MAX_PRESENTED) presented.remove(presented.keySet().iterator().next());
    }

    private static PassiveVisualReason reason(SubjectKey subject, ObservedContact contact, ObservedContact prior,
            UUID speaker) {
        if (subject.getIdentity() == null || contact.getType() == null) return null;
        if (Boolean.TRUE.equals(contact.getThreat())) return PassiveVisualReason.THREAT;
        if (subject.getIdentity().equals(speaker) && "minecraft:player".equals(contact.getType()))
            return PassiveVisualReason.SPEAKER;
        if (prior != null && contact.getType().equals(prior.getType())
                && contact.getPosition().distanceTo(prior.getPosition()) >= CHANGED_POSITION)
            return PassiveVisualReason.CHANGED_POSITION;
        return null;
    }

    private boolean fresh(ObservedFrame latest, SubjectKey subject, ObservedContact contact,
            ObservedFrame previous, ObservedContact prior, PassiveVisualReason reason) {
        var last = presented.get(subject);
        if (last == null || reason.compareTo(last.getReason()) < 0) return true;
        if (reason == PassiveVisualReason.THREAT && prior != null && Boolean.FALSE.equals(prior.getThreat())
                && previous.getTick() > last.getFrame().getTick()) return true;
        var shown = last.getFrame().getContacts().get(subject);
        return latest.getTick() - last.getFrame().getTick() >= RESEND_INTERVAL
                && contact.getPosition().distanceTo(shown.getPosition()) >= CHANGED_POSITION;
    }
}
