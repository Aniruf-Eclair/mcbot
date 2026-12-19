package mcbot.aniruf.perception.threat;

import static mcbot.aniruf.perception.threat.constant.ThreatLimits.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.perception.threat.domain.ThreatParam;
import mcbot.aniruf.perception.threat.domain.ThreatResult;
import mcbot.aniruf.perception.threat.domain.ThreatResult.Assessment;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionCombat;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;

/** One instance per sensing session. Server-thread updates only. No native calls or world scans. */
public final class ThreatAssessment {
    @InfoParam(REFERENCE)
    private AnirufRef owner;
    @InfoParam(SAMPLE_TICK)
    private long latest = -1;
    @InfoParam(PREVIOUS)
    private long previousFrame = -1;
    @InfoParam(PREVIOUS)
    private final LinkedHashMap<EntityRef, History> history = new LinkedHashMap<>();

    @RequiredArgsConstructor
    private static final class History {
        @InfoParam(SAMPLE_TICK) final long tick;
        @InfoParam(RISK) final double score;
        @InfoParam(RESULT) final Assessment assessment;
        @InfoParam(PRIORITY) final double vigilance;
        @InfoParam(DURATION) final double halfLife;
        @InfoParam(RISK) final double peak;
        @InfoParam(DURATION) final long streak;
        @InfoParam(DURATION) final long longest;
        @InfoParam(QUANTITY) final int relocks;
        @InfoParam(STATUS) boolean released;

        @InfoMethod({MethodTag.MEMORY, MethodTag.ASSESSMENT})
        double residual(@InfoParam(SAMPLE_TICK) long now) {
            return vigilance * Math.pow(.5, (now - tick) / halfLife);
        }
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.ASSESSMENT})
    public ThreatResult assess(@InfoParam(EVIDENCE) ThreatParam input) {
        var binding = input.getBinding();
        long now = input.getTick();
        if (binding != owner || now < latest) {
            history.clear();
            latest = previousFrame = -1;
        }
        if (now > latest) {
            previousFrame = latest;
            latest = now;
            history.values().removeIf(h -> now - h.tick >= EXPIRY_HALF_LIVES * h.halfLife);
        }
        owner = binding;
        var vision = input.getVision();
        var details = new HashMap<EntityRef, VisionContact>();
        for (var row : vision.supplement().getContacts()) {
            if (row.isCentral() && !row.isBlocked()) details.put(row.getEntity(), row);
        }
        var results = new HashMap<EntityRef, Assessment>();
        var vigilance = new HashMap<EntityRef, Integer>();
        for (var hit : vision.entityHits()) {
            var ref = hit.entity();
            if (ref.uuid().equals(binding.uuid()) || !ref.dimensionKey().equals(binding.dimensionKey())) continue;
            var row = details.get(ref);
            boolean locked = row != null && Boolean.TRUE.equals(row.getTargetingObserver());
            var prev = history.get(ref);
            if (!locked && !Boolean.TRUE.equals(hit.hostileToObserver())) {
                if (prev != null && now > prev.tick) {
                    // Never move the decay anchor on a benign read, or on a missing contact.
                    if (Boolean.FALSE.equals(hit.hostileToObserver())) prev.released = true;
                    double residual = prev.residual(now);
                    if (residual >= .01) vigilance.put(ref, percent(residual));
                }
                continue;
            }
            if (prev == null || prev.tick != now) {
                prev = measure(input, hit, row, prev);
                history.remove(ref);
                history.put(ref, prev);
                if (history.size() > HISTORY_SIZE) history.remove(history.keySet().iterator().next());
            }
            results.put(ref, prev.assessment);
        }
        return new ThreatResult(Map.copyOf(results), Map.copyOf(vigilance));
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.ASSESSMENT})
    private History measure(@InfoParam(EVIDENCE) ThreatParam input, @InfoParam(SUBJECT) VisionEntityHit hit,
            @InfoParam(DETAIL) VisionContact row, @InfoParam(PREVIOUS) History prev) {
        var facts = row == null ? null : row.getCombat();
        var self = input.getVision().supplement().getObserverDefense();
        Double reach = facts == null ? null : facts.getMeleeReach();
        Double distance = facts == null ? null : facts.getMeleeDistance();
        if (!known(reach) || !known(distance)) reach = null;
        var closing = closing(input, row);
        boolean ranged = facts != null && Boolean.TRUE.equals(facts.getRangedCapable());
        boolean locked = row != null && Boolean.TRUE.equals(row.getTargetingObserver());
        boolean angry = facts != null && Boolean.TRUE.equals(facts.getAngryAtObserver());
        // Unknown or ranged reach leaves a broad proximity cue; never claim out-of-range safety.
        double proximity = 1 / (1 + Math.max(0, value(hit.distance(), 6) - closing * REACTION_TICKS) / 6);
        if (reach != null) {
            double center = reach + closing * REACTION_TICKS;
            double melee = 1 / (1 + Math.exp((distance - center) / TRANSITION_BLOCKS));
            proximity = ranged ? Math.max(proximity, melee) : melee;
        }
        double intent = locked ? 1 : angry ? .75 : .6;
        double activity = facts == null ? 0 : Boolean.TRUE.equals(facts.getSwinging()) ? 1
                : ranged && Boolean.TRUE.equals(facts.getUsingItem()) ? .65 : 0;
        double urgency = .27 * intent + .62 * proximity + .11 * activity;
        double potential = potential(facts, self);
        double certainty = .25 + (locked || angry ? .1 : 0) + (reach != null && !ranged ? .25 : 0)
                + (facts != null && known(facts.getAttackDamage()) && !ranged ? .2 : 0)
                + (self != null && known(self.getHealth()) && known(self.getArmor()) ? .2 : 0);
        long now = input.getTick();
        long elapsed = prev == null ? 0 : now - prev.tick;
        boolean continuous = prev != null && !prev.released && prev.tick == previousFrame && elapsed <= HISTORY_TICKS;
        double raw = urgency * (.5 + .5 * potential);
        double score = raw;
        if (continuous) {
            double retained = raw > prev.score ? Math.pow(1 - RISE, elapsed) : Math.pow(.5, elapsed / CURRENT_HALF_LIFE);
            score += (prev.score - raw) * retained;
        }

        // Duration counts elapsed ticks between confirmed samples. Missing observations break a
        // streak, but only an observed release followed by a fresh lock counts as another episode.
        long streak = continuous ? Math.min(SUSTAINED_TICKS, prev.streak + elapsed) : 0;
        long longest = prev == null ? 0 : Math.max(streak, prev.longest);
        int relocks = prev == null ? 0 : Math.min(MAX_RELOCKS, prev.relocks + (prev.released ? 1 : 0));
        double peak = prev == null ? raw : Math.max(raw, prev.peak);
        double strength = Math.max(0, Math.min(1, (peak - .30) / .40));
        double exposure = Math.min(1, (double) longest / SUSTAINED_TICKS + (double) relocks / MAX_RELOCKS);
        double halfLife = BASE_HALF_LIFE + (MAX_HALF_LIFE - BASE_HALF_LIFE) * strength * exposure;
        // Do not feed the smoothed current score back into the slow curve.
        double vigilance = prev == null ? raw : Math.max(raw, prev.residual(now));
        return new History(now, score, new Assessment(percent(score), percent(potential),
                percent(urgency), percent(certainty), reach, ranged ? Boolean.TRUE : null),
                vigilance, halfLife, peak, streak, longest, relocks);
    }

    // Relative pressure, not a simulation of the game's damage pipeline.
    @InfoMethod({MethodTag.COMBAT, MethodTag.ASSESSMENT})
    private static double potential(@InfoParam(EVIDENCE) VisionCombat facts,
            @InfoParam(SOURCE) VisionCombat.Defense self) {
        double damage = facts == null ? 4 : value(facts.getAttackDamage(), 4) + value(facts.getEnchantmentBonus(), 0);
        if (facts != null) {
            damage *= .75 + .25 * Math.min(1, value(facts.getAttackStrength(), 1));
            damage *= .8 + .2 * Math.min(2, value(facts.getAttackSpeed(), 2) / 2);
        }
        double health = self == null ? 20 : value(self.getHealth(), 20) + value(self.getAbsorption(), 0);
        double defense = self == null ? 1 : (1 + value(self.getArmor(), 0) / 25)
                * (1 + .2 * Math.max(0, self.getResistanceLevel() == null ? 0 : self.getResistanceLevel()));
        double pressure = 1 - Math.exp(-3 * damage / (Math.max(1, health) * defense));
        var target = facts == null ? null : facts.getDefense();
        double resilience = target == null ? .5 : 1 - Math.exp(-(value(target.getHealth(), 10)
                + value(target.getAbsorption(), 0) + value(target.getArmor(), 0)) / 20);
        return .85 * pressure + .15 * resilience;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private static double closing(@InfoParam(EVIDENCE) ThreatParam input, @InfoParam(DETAIL) VisionContact row) {
        var vision = input.getVision();
        var observer = vision.supplement().getObserverVelocity();
        if (row == null || !continuous(observer) || !continuous(row.getVelocity())) return 0;
        var v = row.getVelocity();
        var center = row.getCenter();
        double x = vision.eye().x() - center.x(), y = vision.eye().y() - center.y(), z = vision.eye().z() - center.z();
        double length = Math.sqrt(x * x + y * y + z * z);
        if (!(length > .01 && Double.isFinite(length))) return 0;
        return Math.max(0, ((v.x() - observer.x()) * x + (v.y() - observer.y()) * y
                + (v.z() - observer.z()) * z) / length);
    }

    @InfoMethod(MethodTag.MOVEMENT)
    private static boolean continuous(@InfoParam(VELOCITY) VecCoords v) {
        return v != null && v.x() * v.x() + v.y() * v.y() + v.z() * v.z() <= 1.5 * 1.5;
    }

    private static boolean known(Double value) {
        return value != null && Double.isFinite(value) && value >= 0;
    }

    private static double value(Double value, double fallback) {
        return known(value) ? Math.min(value, 1e6) : fallback;
    }

    private static int percent(double unit) {
        return (int) Math.round(Math.max(0, Math.min(1, unit)) * 100);
    }
}
