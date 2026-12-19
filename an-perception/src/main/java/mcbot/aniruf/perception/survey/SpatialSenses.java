package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.common.ObservationLimits.NEAR_RANGE;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import mcbot.aniruf.perception.events.enums.EvidenceRange;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.survey.domain.SpatialView.Impression;
import mcbot.aniruf.perception.survey.domain.SpatialView.Motion;
import mcbot.aniruf.perception.survey.domain.SpatialView;
import mcbot.aniruf.perception.survey.enums.EvidenceStrength;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.aniruf.query.QueryFrame;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionSupplement;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;

final class SpatialSenses {
    private SpatialSenses() {}

    /** A nearby-only query reuses its already bounded body samples. No additional entity search. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.CONTACT})
    static SpatialView nearby(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.EVIDENCE) NearbyResult around, @InfoParam(ParamTag.SUBJECT) EntitySnapshot self,
            WorldRaycastRead rays, ContactMotion movement) {
        if (rays == null || around.getSampleTick() != frame.tick() || self.view().isEmpty()) return null;
        var eye = self.view().get().eyePosition();
        var contacts = new ArrayList<VisionContact>();
        var facts = new VisionSupplement();
        var open = SurveyTiming.budget(frame);
        for (var entry : around.getEntities()) {
            var location = entry.getLocation();
            var snapshot = entry.getSnapshot();
            if (snapshot == null || !snapshot.alive() || !snapshot.ref().equals(location.getEntity())
                    || snapshot.vitals().isEmpty() || location.getDistance() > NEAR_RANGE) continue;
            if (!open.getAsBoolean() || !frame.tryAcquire(1)) {
                facts.setPartial(true);
                break;
            }
            var target = location.getPosition();
            var kind = rays.cast(new RaycastParam(frame.self().dimensionKey(), eye, target, null,
                    SurveyDirectionFilter.distance(eye, target) + 1e-6, true, false, false, frame.self().entity())).kind();
            if (kind == RaycastHitKind.UNLOADED) {
                facts.setPartial(true);
                continue;
            }
            var contact = new VisionContact(snapshot.ref(), target, kind != RaycastHitKind.MISS, false, false);
            contact.setVelocity(snapshot.kinematics().velocity());
            contacts.add(contact);
        }
        facts.setObserverVelocity(self.kinematics().velocity());
        facts.setContacts(contacts);
        return project(frame.self(), new SceneObservationFrame(frame.tick(), around.getOrigin(), around.getYaw(),
                around.getPitch()), facts, Map.of(), null, NEAR_RANGE,
                movement.sample(frame.self(), frame.tick(), around.getOrigin(), facts));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.CONTACT})
    static SpatialView project(@InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam(ParamTag.EVIDENCE) SceneObservationFrame frame,
            @InfoParam(ParamTag.EVIDENCE) VisionSupplement facts,
            @InfoParam(ParamTag.REFERENCE) Map<EntityRef, String> confirmed,
            @InfoParam(ParamTag.DIRECTION) SurveyDirection filter, @InfoParam(ParamTag.RANGE) double radius,
            @InfoParam(ParamTag.TREND) Map<EntityRef, Boolean> observedMotion) {
        return project(binding, frame, facts, confirmed, filter, radius, observedMotion, null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.CONTACT})
    static SpatialView project(@InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam(ParamTag.EVIDENCE) SceneObservationFrame frame,
            @InfoParam(ParamTag.EVIDENCE) VisionSupplement facts,
            @InfoParam(ParamTag.REFERENCE) Map<EntityRef, String> confirmed,
            @InfoParam(ParamTag.DIRECTION) SurveyDirection filter, @InfoParam(ParamTag.RANGE) double radius,
            @InfoParam(ParamTag.TREND) Map<EntityRef, Boolean> observedMotion,
            @InfoParam(ParamTag.EVIDENCE) PassiveVisionEvidence evidence) {
        var motion = new ArrayList<Motion>();
        var peripheral = new ArrayList<Impression>();
        var intuition = new ArrayList<Impression>();
        var seen = new HashSet<EntityRef>();
        for (var contact : facts.getContacts()) {
            var ref = contact.getEntity();
            if (ref.uuid().equals(binding.uuid()) || !binding.dimensionKey().equals(ref.dimensionKey())
                    || !seen.add(ref)) continue;
            if (contact.isCentral()) {
                var id = confirmed.get(ref);
                var velocity = contact.getVelocity();
                if (evidence != null && !contact.isBlocked()) evidence.centralVelocity(ref, velocity);
                boolean moving = velocity != null && (velocity.x() != 0 || velocity.y() != 0 || velocity.z() != 0);
                if (id != null && (moving || Boolean.TRUE.equals(contact.getTargetingObserver())
                        || contact.getActivity() != null)) {
                    motion.add(new Motion(id, measured(velocity), contact.getTargetingObserver(), contact.getActivity()));
                }
                continue;
            }
            var point = contact.getCenter();
            double d = SurveyDirectionFilter.distance(frame.getOrigin(), point);
            var direction = SurveyDirectionFilter.direction(frame, point);
            if (!(d <= radius) || direction == null || !SurveyDirectionFilter.matches(direction, filter)) continue;
            boolean seenPeripheral = contact.isPeripheral() && !contact.isBlocked();
            if (!seenPeripheral && d > NEAR_RANGE) continue;
            var range = EvidenceRange.at(d);
            var strength = contact.isBlocked() ? EvidenceStrength.WEAK
                    : range == EvidenceRange.CLOSE ? EvidenceStrength.STRONG : EvidenceStrength.MODERATE;
            var closing = observedMotion.containsKey(ref) ? observedMotion.get(ref)
                    : approaching(frame.getOrigin(), point, contact.getVelocity(), facts.getObserverVelocity());
            var measured = measured(contact.getVelocity());
            var impression = new Impression(direction, range.getLabel(), strength.getLabel(), closing);
            if (seenPeripheral) peripheral.add(impression);
            else intuition.add(impression);
            if (evidence != null) evidence.impression(ref, point, range, strength, closing, measured, seenPeripheral);
        }
        if (motion.isEmpty() && peripheral.isEmpty() && intuition.isEmpty() && !facts.isPartial()) return null;
        return new SpatialView(frame.getSampleTick(), List.copyOf(motion), List.copyOf(peripheral),
                List.copyOf(intuition), facts.isPartial());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    private static VecCoords measured(@InfoParam(ParamTag.VELOCITY) VecCoords v) {
        if (v == null) return null;
        return new VecCoords(Math.rint(v.x() * 1000) / 1000, Math.rint(v.y() * 1000) / 1000,
                Math.rint(v.z() * 1000) / 1000);
    }

    /** Horizontal closing alone is insufficient: the target itself must contribute to it. */
    @InfoMethod({MethodTag.CONTACT, MethodTag.MOVEMENT})
    private static Boolean approaching(@InfoParam(ParamTag.ORIGIN) VecCoords origin,
            @InfoParam(ParamTag.POSITION) VecCoords target, @InfoParam(ParamTag.VELOCITY) VecCoords velocity,
            @InfoParam({ParamTag.SOURCE, ParamTag.VELOCITY}) VecCoords observer) {
        if (velocity == null || observer == null || !ContactMotion.continuous(velocity)
                || !ContactMotion.continuous(observer)) return null;
        double dx = origin.x() - target.x(), dz = origin.z() - target.z();
        double length = Math.hypot(dx, dz);
        if (length < 0.01) return null;
        double toward = (velocity.x() * dx + velocity.z() * dz) / length;
        double away = (observer.x() * dx + observer.z() * dz) / length;
        return toward > 0.02 && toward - away > 0.02;
    }
}
