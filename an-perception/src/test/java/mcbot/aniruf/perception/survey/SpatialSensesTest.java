package mcbot.aniruf.perception.survey;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.aniruf.perception.survey.domain.RecentView;
import mcbot.aniruf.perception.survey.domain.SpatialView;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionSupplement;
import org.junit.Test;

public class SpatialSensesTest {
    private final AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "world"));
    private final EntityRef other = new EntityRef(UUID.randomUUID(), "world");
    private final VecCoords origin = new VecCoords(0, 0, 0);
    private final SceneObservationFrame frame = new SceneObservationFrame(10L, origin, 0f, 0f);
    private final VisionSupplement facts = new VisionSupplement();

    private SpatialView contact(double distance, double motion, double ownMotion, boolean blocked) {
        var rear = new VisionContact(other, new VecCoords(0, 0, -distance), blocked, false, false);
        rear.setVelocity(new VecCoords(0, 0, motion));
        facts.setObserverVelocity(new VecCoords(0, 0, ownMotion));
        facts.setContacts(List.of(rear));
        return SpatialSenses.project(self, frame, facts, Map.of(), null, 12, Map.of());
    }

    @Test public void silentRearContactRequiresIndependentApproachAndAttenuatesThroughWalls() {
        var row = contact(3, .1, 0, false).getIntuition().get(0);
        assertEquals(RelativeDirection.BEHIND, row.getDirection());
        assertTrue(row.getApproaching());
        assertEquals("moderate", row.getStrength());
        assertEquals("weak", contact(3, .1, 0, true).getIntuition().get(0).getStrength());
        assertFalse(contact(3, 0, -.15, false).getIntuition().get(0).getApproaching());
        assertFalse(contact(3, .1, .2, false).getIntuition().get(0).getApproaching());
        assertNull(SpatialSenses.project(self, frame, facts, Map.of(), SurveyDirection.forward, 12, Map.of()));
        assertNull(contact(6.01, .2, 0, false));
        assertNull(contact(3, 8, 0, false).getIntuition().get(0).getApproaching());
    }

    @Test public void peripheralHasNoReferenceAndActivityRequiresConfirmedCentralHit() {
        var side = new VisionContact(other, new VecCoords(7, 0, 2.4), false, true, false);
        side.setActivity("swinging");
        var confirmed = Map.of(other, "approved");
        facts.setContacts(List.of(side));
        var peripheral = SpatialSenses.project(self, frame, facts, confirmed, null, 12, Map.of());
        assertEquals(1, peripheral.getPeripheral().size());
        assertTrue(peripheral.getMotion().isEmpty());
        assertTrue(peripheral.getIntuition().isEmpty());
        var center = new VisionContact(other, new VecCoords(0, 0, 2), false, false, true);
        center.setVelocity(origin);
        facts.setContacts(List.of(center));
        assertNull(SpatialSenses.project(self, frame, facts, confirmed, null, 12, Map.of()));
        center.setActivity("swinging");
        assertNull(SpatialSenses.project(self, frame, facts, Map.of(), null, 12, Map.of()));
        var motion = SpatialSenses.project(self, frame, facts, confirmed, null, 12, Map.of()).getMotion().get(0);
        assertEquals("swinging", motion.getActivity());
        assertEquals("approved", motion.getReferenceId());
        assertNull(motion.getTargetingObserver());
        center.setActivity(null);
        center.setTargetingObserver(true);
        assertTrue(SpatialSenses.project(self, frame, facts, confirmed, null, 12, Map.of()).getMotion().get(0).getTargetingObserver());
    }

    private final ContactMotion tracker = new ContactMotion();

    private Boolean measured(AnirufRef binding, EntityRef target, long tick, double eyeZ, double targetZ) {
        var eye = new VecCoords(0, 0, eyeZ);
        var contact = new VisionContact(target, new VecCoords(0, 0, targetZ), false, false, false);
        contact.setVelocity(origin);
        facts.setObserverVelocity(origin);
        facts.setContacts(List.of(contact));
        var trends = tracker.sample(binding, tick, eye, facts);
        var pose = new SceneObservationFrame(tick, eye, 0f, 0f);
        var view = SpatialSenses.project(binding, pose, facts, Map.of(), null, 12, trends);
        return view == null ? null : view.getIntuition().get(0).getApproaching();
    }

    @Test public void aStationaryVelocityFieldCannotHidePacketMotionOrAnAbruptStop() {
        assertFalse(measured(self, other, 10, 0, -5));
        assertFalse("same tick", measured(self, other, 10, 0, -4.8));
        assertTrue(measured(self, other, 14, 0, -4.1));
        assertFalse("stopped", measured(self, other, 15, 0, -4.1));
        assertFalse("only observer moves", measured(self, other, 16, -.5, -4.1));
        assertFalse("observer getting away faster", measured(self, other, 17, 0, -4));
        assertTrue(measured(self, other, 18, 0, -3.8));
    }

    @Test public void motionNeverBridgesMissingFramesTeleportsOrBindingChanges() {
        measured(self, other, 20, 0, -5.5);
        assertNull("discontinuous target", measured(self, other, 21, 0, -2));
        assertNull("discontinuous observer", measured(self, other, 22, 2, -1.8));
        assertFalse("late frame", measured(self, other, 27, 2, -1.5));
        assertFalse("clock reset", measured(self, other, 24, 2, -1.3));
        assertFalse("rebind", measured(new AnirufRef(self.entity()), other, 25, 2, -1.1));
        measured(self, other, 26, 2, -1);
        var different = new EntityRef(UUID.randomUUID(), "world");
        assertFalse("different target", measured(self, different, 27, 2, -.7));
        assertFalse("missed target", measured(self, other, 28, 2, -.5));
        assertNull("other dimension", measured(self, new EntityRef(other.uuid(), "other"), 29, 2, -.4));
        assertFalse("dimension change", measured(self, other, 30, 2, -.3));
        tracker.expire(null, 31);
        assertFalse("temporarily unbound", measured(self, other, 32, 2, -.1));
    }

    @Test public void bindingDimensionRollbackAndExpiryInvalidateHistoryWithoutInventingSightings() {
        var memory = new SightMemory();
        var sighting = new RecentView.Sighting(10L, "minecraft:sheep", RelativeDirection.AHEAD, 4.);
        memory.advance(self, 10);
        memory.remember(new EntityRef(other.uuid(), "other"), sighting);
        assertTrue(memory.recent().getSightings().isEmpty());
        memory.remember(other, sighting);
        memory.remember(contact(3, .2, 0, false));
        memory.advance(self, 50);
        assertEquals(List.of(sighting), memory.recent().getSightings());
        assertNotNull(memory.recent().getLastImpressions());
        memory.advance(self, 51);
        assertTrue(memory.recent().getSightings().isEmpty());
        assertNull(memory.recent().getLastImpressions());
        memory.advance(self, 10);
        memory.remember(other, sighting);
        memory.advance(new AnirufRef(self.entity()), 11);
        assertTrue(memory.recent().getSightings().isEmpty());
        memory.advance(self, 11);
        memory.remember(other, sighting);
        memory.advance(self, 9);
        assertTrue(memory.recent().getSightings().isEmpty());
    }
}
