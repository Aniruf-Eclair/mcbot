package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.events.enums.EvidenceCoverage.*;
import static mcbot.aniruf.perception.events.enums.WorldSector.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mcbot.aniruf.perception.events.EvidenceAssociation;
import mcbot.aniruf.perception.events.enums.EvidenceRange;
import mcbot.aniruf.perception.events.enums.WorldSector;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.survey.domain.PassiveVisionResult;
import mcbot.aniruf.perception.survey.enums.EvidenceStrength;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.server.ServerIdleWindow;
import org.junit.Test;

public class PassiveSensesTest {
    private static final VecCoords EYE = new VecCoords(0, 2.3, 0);
    private static final VecCoords FEET = new VecCoords(0, 0, 4);
    private static final long WORLD_TICK = 7_000;
    private final EntityRef target = ref(1);
    private final Session session = new Session();
    private final Window window = new Window();
    private final SightMemory memory = new SightMemory();
    private final List<PassiveFrame> legacy = new ArrayList<>();
    private final List<PassiveVisionResult> results = new ArrayList<>();
    private VisionQueryResult visible = result(List.of(), List.of());
    private int queries, entityReads;
    private boolean closeAfterQuery, closeAfterLegacy;
    private final PassiveSenses senses = new PassiveSenses(session, ref -> {
        entityReads++;
        return new EntitySnapshot(ref, true, new EntityPlacement(FEET, new Coords(0, 0, 4), WORLD_TICK, 5),
                new EntityIdentity(ref.uuid(), "Player", "minecraft:player"),
                new EntityKinematics(new VecCoords(0, 0, -.1), false, false, false), Optional.empty(), Optional.empty());
    }, request -> {
        queries++;
        assertSame(session.binding.entity(), request.getObserver());
        assertEquals(8, request.getMaxHits());
        assertEquals(64, request.getCandidateLimit().intValue());
        assertFalse(request.isPickRay());
        assertNull(request.getMaxBlockHits());
        if (closeAfterQuery) window.open = false;
        return visible;
    }, memory, frame -> {
        legacy.add(frame);
        if (closeAfterLegacy) window.open = false;
    }, results::add);

    @Test public void centerPublishesExactHitWhileLegacyRetainsBodyPositionAndWorldTime() {
        var point = new VecCoords(.012345, 2.0589, 3.983);
        var observedVelocity = new VecCoords(0, 0, -.025);
        var supplement = new VisionContact(target, point, false, false, true);
        supplement.setVelocity(observedVelocity);
        visible = result(List.of(new VisionEntityHit(target, 4, point, true)), List.of(supplement));
        var frame = sample(10);
        var center = frame.getCenter().getObservations().get(0);
        assertEquals(point, center.getHitPos());
        assertNotSame(point, center.getHitPos());
        assertEquals("minecraft:player", center.getType());
        assertTrue(center.getHostile());
        assertSame(observedVelocity, center.getVelocity());
        assertEquals(EvidenceRange.NEAR, center.getRange());
        assertSame(EYE, frame.getEyePosition());
        assertEquals(90f, frame.getYaw(), 0f);
        assertEquals(-12f, frame.getPitch(), 0f);
        assertEquals(10L, frame.getServerTick().longValue());
        assertEquals(10L, legacy.get(0).getTick().longValue());
        assertEquals(WORLD_TICK, legacy.get(0).getWorldTick().longValue());
        assertEquals(FEET, legacy.get(0).getContacts().get(0).getPosition());
        assertEquals(1, queries);
        assertEquals(1, entityReads);
        assertSame(frame, sample(11));
        assertEquals(1, queries);
        var next = sample(14);
        assertNotEquals(frame.getVersion(), next.getVersion());
        assertNotEquals(center.getObservationId(), next.getCenter().getObservations().get(0).getObservationId());
        assertEquals(center.getAssociationKey(), next.getCenter().getObservations().get(0).getAssociationKey());
    }

    @Test public void sideEvidenceUsesWorldSectorsAndKeepsUnknownApproachWithoutReadingEntities() {
        var side = new VisionContact(target, new VecCoords(3, EYE.y(), -3), false, true, false);
        side.setVelocity(new VecCoords(-.2, 0, .2));
        var above = contact(2, 0, 3, true);
        var down = contact(3, 0, -1, false);
        var here = contact(4, 0, 0, false);
        visible = result(List.of(), List.of(side, above, down, here));
        var result = sample(10);
        assertNull(legacy.get(0));
        assertEquals(0, entityReads);
        assertEquals(1, queries);
        assertEquals(COMPLETE, result.getCenter().getCoverage());
        assertTrue(result.getCenter().getObservations().isEmpty());
        var peripheral = result.getPeripheral().getObservations().get(0);
        assertEquals(NORTHEAST, peripheral.getSector());
        assertEquals(EvidenceRange.OUTER, peripheral.getRange());
        assertTrue(peripheral.getApproaching());
        assertEquals(EvidenceAssociation.key(session.binding, target), peripheral.getAssociationKey());
        var intuition = result.getIntuition().getObservations();
        assertEquals(List.of(UP, DOWN, HERE), intuition.stream().map(PassiveVisionResult.Impression::getSector).toList());
        assertEquals(EvidenceStrength.WEAK, intuition.get(0).getStrength());
        assertNull(intuition.get(0).getApproaching());
        assertThrows(UnsupportedOperationException.class, intuition::clear);
    }

    @Test public void distinguishesEmptySkippedPartialAndLegacyPriorityOverProjection() {
        var empty = sample(10);
        assertEquals(COMPLETE, empty.getCenter().getCoverage());
        assertEquals(COMPLETE, empty.getPeripheral().getCoverage());
        assertEquals(COMPLETE, empty.getIntuition().getCoverage());
        assertTrue(empty.getIntuition().getObservations().isEmpty());

        window.open = false;
        var skipped = sample(14);
        assertEquals(SKIPPED, skipped.getCenter().getCoverage());
        assertNull(skipped.getEyePosition());
        assertEquals(1, queries);
        assertSame(skipped, sample(14));
        window.open = true;
        var nativePartial = result(List.of(), List.of());
        nativePartial.supplement().setPartial(true);
        visible = nativePartial;
        var partial = sample(14);
        assertEquals(COMPLETE, partial.getCenter().getCoverage());
        assertEquals(PARTIAL, partial.getPeripheral().getCoverage());
        assertTrue(partial.getIntuition().isTruncated());

        visible = result(List.of(new VisionEntityHit(target, 4, FEET, null)), List.of(contact(2, 0, 2, true)));
        closeAfterLegacy = true;
        var projected = sample(18);
        assertEquals(1, legacy.get(2).getContacts().size());
        assertEquals(1, entityReads);
        assertEquals(PARTIAL, projected.getCenter().getCoverage());
        assertTrue(projected.getCenter().getObservations().isEmpty());
        assertEquals(PARTIAL, projected.getIntuition().getCoverage());
        closeAfterLegacy = false;
        window.open = true;
        closeAfterQuery = true;
        assertEquals(SKIPPED, sample(22).getCenter().getCoverage());
        assertEquals(1, entityReads);
        assertEquals(4, queries);
    }

    @Test public void perSourceCapsAndBindingIdentityBoundTheEvidence() {
        var hits = new ArrayList<VisionEntityHit>();
        var contacts = new ArrayList<VisionContact>();
        for (int i = 1; i <= 9; i++) {
            hits.add(new VisionEntityHit(ref(i), 4, FEET, null));
            contacts.add(new VisionContact(ref(10 + i), new VecCoords(3, EYE.y(), -3), false, true, false));
            contacts.add(contact(20 + i, 0, 2, true));
        }
        visible = result(hits, contacts);
        var crowded = sample(10);
        assertEquals(8, entityReads);
        assertEquals(1, queries);
        assertTrue(crowded.getCenter().isTruncated());
        assertTrue(crowded.getPeripheral().isTruncated());
        assertTrue(crowded.getIntuition().isTruncated());
        assertEquals(8, crowded.getCenter().getObservations().size());
        assertEquals(8, crowded.getPeripheral().getObservations().size());
        assertEquals(8, crowded.getIntuition().getObservations().size());
        assertTrue(crowded.getCenter().getObservations().stream().noneMatch(row -> row.getAssociationKey() == null));
        var rebound = new AnirufRef(session.binding.entity());
        session.binding = rebound;
        var reset = sample(11);
        assertSame(rebound, reset.getBinding());
        assertEquals(SKIPPED, reset.getCenter().getCoverage());
        assertTrue(memory.recent().getSightings().isEmpty());
        assertEquals(1, queries);
        visible = result(List.of(), List.of());
        assertEquals(COMPLETE, sample(2).getCenter().getCoverage());
        session.clear();
        assertNull(sample(3).getBinding());
        assertEquals(SKIPPED, sample(3).getPeripheral().getCoverage());
    }

    @Test public void sectorBoundaryAndVerticalSpecialCasesUseMinecraftWorldAxes() {
        double below = Math.toRadians(22.499), above = Math.toRadians(22.501);
        assertEquals(SOUTH, between(-Math.sin(below), Math.cos(below)));
        assertEquals(SOUTHWEST, between(-Math.sin(above), Math.cos(above)));
        assertEquals(WEST, between(-1, 0));
        assertEquals(EAST, between(1, 0));
        assertEquals(NORTH, between(0, -1));
    }

    private static WorldSector between(double x, double z) {
        return WorldSector.between(EYE, new VecCoords(x, EYE.y(), z));
    }

    private PassiveVisionResult sample(long tick) {
        window.tick = tick;
        senses.onIdle(window);
        return results.get(results.size() - 1);
    }

    private static VisionContact contact(int id, double x, double dy, boolean blocked) {
        return new VisionContact(ref(id), new VecCoords(x, EYE.y() + dy, 0), blocked, false, false);
    }

    private static EntityRef ref(int id) {
        return new EntityRef(new UUID(0, id), "world");
    }

    private static VisionQueryResult result(List<VisionEntityHit> hits, List<VisionContact> contacts) {
        var result = new VisionQueryResult(EYE, 90, -12, Optional.empty(), hits);
        result.supplement().setObserverVelocity(new VecCoords(0, 0, 0));
        result.supplement().setContacts(contacts);
        return result;
    }

    private static class Window implements ServerIdleWindow {
        long tick;
        boolean open = true;
        @Override public long tick() { return tick; }
        @Override public boolean hasTime() { return open; }
    }

    private static class Session implements AnirufSession {
        AnirufRef binding = new AnirufRef(ref(0));
        @Override public Optional<AnirufRef> bound() { return Optional.ofNullable(binding); }
        @Override public void bind(EntityRef controlledBody) { binding = new AnirufRef(controlledBody); }
        @Override public void clear() { binding = null; }
        @Override public void tick() { fail("Passive observation must never advance the session"); }
        @Override public void setTickDriver(AnirufTickDriver driver) { fail("Unexpected driver"); }
        @Override public AnirufTickDriver tickDriver() { return AnirufTickDrivers.noOp(); }
    }
}
