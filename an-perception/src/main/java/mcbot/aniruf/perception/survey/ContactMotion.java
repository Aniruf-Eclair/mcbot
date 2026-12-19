package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.ENTITY_LIMIT;
import static mcbot.aniruf.perception.survey.constant.SurveyLimits.PASSIVE_INTERVAL;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionSupplement;

/** Two successive server-thread samples. A delayed survey retains only its own per-contact verdicts. */
final class ContactMotion {
    private static final double MIN_CLOSING = .02;
    private static final double MAX_STEP = 1.5;
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef owner;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private long tick, priorTick;
    @InfoParam(ParamTag.ORIGIN)
    private VecCoords eye, priorEye;
    @InfoParam({ParamTag.PREVIOUS, ParamTag.POSITION})
    private Map<EntityRef, VecCoords> prior = Map.of();
    @InfoParam({ParamTag.CURRENT, ParamTag.POSITION})
    private Map<EntityRef, VecCoords> current = Map.of();

    @InfoMethod({MethodTag.MEMORY, MethodTag.MOVEMENT})
    void expire(@InfoParam(ParamTag.REFERENCE) AnirufRef binding, @InfoParam(ParamTag.TIMESTAMP) long now) {
        if (binding != owner || now < tick || now - tick > PASSIVE_INTERVAL) {
            prior = current = Map.of();
            priorEye = eye = null;
            owner = null;
        }
    }

    @InfoMethod({MethodTag.CONTACT, MethodTag.MOVEMENT})
    static boolean continuous(@InfoParam(ParamTag.VELOCITY) VecCoords delta) {
        return Math.hypot(Math.hypot(delta.x(), delta.z()), delta.y()) <= MAX_STEP;
    }

    /** Repeated queries in one tick never constitute a second measurement. Missing entities break the chain. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.CONTACT, MethodTag.OBSERVATION})
    Map<EntityRef, Boolean> sample(@InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam(ParamTag.SAMPLE_TICK) long now, @InfoParam(ParamTag.ORIGIN) VecCoords origin,
            @InfoParam(ParamTag.EVIDENCE) VisionSupplement facts) {
        expire(binding, now);
        if (owner == null) owner = binding;
        else if (now > tick) {
            prior = current;
            priorTick = tick;
            priorEye = eye;
        }
        tick = now;
        eye = origin;
        current = new HashMap<>();
        var closing = new HashMap<EntityRef, Boolean>();
        for (var contact : facts.getContacts()) {
            if (current.size() >= ENTITY_LIMIT * 2) break;
            var ref = contact.getEntity();
            if (ref.uuid().equals(binding.uuid()) || !ref.dimensionKey().equals(binding.dimensionKey())) continue;
            var target = contact.getCenter();
            current.put(ref, target);
            var previous = prior.get(ref);
            if (previous == null || contact.isCentral()) continue;
            // Server player packets can update position without leaving a nonzero velocity on this tick.
            long gap = now - priorTick;
            double maxTravel = Math.min(3., MAX_STEP * gap);
            if (SurveyDirectionFilter.distance(eye, priorEye) > maxTravel
                    || SurveyDirectionFilter.distance(target, previous) > maxTravel) {
                closing.put(ref, null); // A discontinuity cannot establish a trend.
                continue;
            }
            double before = horizontal(priorEye, previous);
            double threshold = before - MIN_CLOSING * gap;
            // Hold the previous eye fixed to isolate the target's contribution. Also require a net approach.
            closing.put(ref, horizontal(priorEye, target) < threshold && horizontal(eye, target) < threshold);
        }
        return Collections.unmodifiableMap(closing);
    }

    @InfoMethod({MethodTag.CONTACT, MethodTag.MOVEMENT})
    private static double horizontal(@InfoParam(ParamTag.ORIGIN) VecCoords origin,
            @InfoParam(ParamTag.POSITION) VecCoords target) {
        return Math.hypot(target.x() - origin.x(), target.z() - origin.z());
    }
}
