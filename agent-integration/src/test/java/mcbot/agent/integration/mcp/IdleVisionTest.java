package mcbot.agent.integration.mcp;

import mcbot.aniruf.perception.survey.PassiveSenses;
import mcbot.aniruf.perception.survey.SightMemory;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.threat.domain.ThreatResult.Assessment;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.server.ServerIdleWindow;
import org.junit.Test;

public class IdleVisionTest {
    private static final String WORLD = "minecraft:overworld";
    private static final VecCoords POINT = VecCoords.of(2, 64, 0);
    private final Thread server = Thread.currentThread();
    private final Session session = new Session();
    private final EntityRef sheep = new EntityRef(UUID.randomUUID(), WORLD);
    private final VisionEntityHit hit = new VisionEntityHit(sheep, 2., POINT, false);
    private List<VisionEntityHit> hits = List.of(hit);
    private long tick;
    private long offset = 100;
    private int queries;
    private int reads;
    private boolean available = true;
    private boolean expireInQuery;
    private boolean fail;
    private final IdleVision idle = new IdleVision();
    private final PassiveSenses senses = new PassiveSenses(session, this::read, this::query,
            new SightMemory(), idle::accept);

    @Test public void cappedPositiveSamplesWithoutToolCallsAndImmutablePublication() {
        hits = IntStream.range(0, 15).mapToObj(i -> new VisionEntityHit(
                new EntityRef(UUID.randomUUID(), WORLD), 2., POINT)).toList();
        sample(0);
        var original = idle.history.snapshot(session.body);
        assertEquals(8, original.get(0).getContacts().size());
        for (int t = 1; t <= 24; t++) sample(t);
        assertEquals(7, queries);
        assertEquals(56, reads);
        var frames = idle.history.snapshot(session.body);
        assertEquals(List.of(8L, 12L, 16L, 20L, 24L), frames.stream().map(f -> f.getTick()).toList());
        assertEquals(0L, original.get(0).getTick().longValue());
        assertThrows(UnsupportedOperationException.class, frames::clear);
        assertThrows(UnsupportedOperationException.class, frames.get(0).getContacts()::clear);
    }

    @Test public void noTimeMeansNoReadAndLossOfBudgetStopsFurtherWork() {
        available = false;
        sample(0);
        assertEquals(0, queries);
        available = true;
        expireInQuery = true;
        sample(0);
        assertEquals(1, queries);
        assertEquals(0, reads);
        assertTrue(idle.history.snapshot(session.body).isEmpty());
    }

    @Test public void rejectsSelfAndOtherDimensionsAndDoesNotFillInMissedSightings() {
        hits = List.of(new VisionEntityHit(session.body.entity(), 0., POINT),
                new VisionEntityHit(new EntityRef(sheep.uuid(), "minecraft:the_nether"), 2., POINT), hit);
        sample(0);
        assertEquals(1, reads);
        var contacts = idle.history.snapshot(session.body).get(0).getContacts();
        var contact = contacts.get(new SubjectKey(WORLD, sheep.uuid(), null));
        assertEquals("minecraft:sheep", contact.getType());
        assertEquals(Boolean.FALSE, contact.getThreat());
        hits = List.of();
        sample(4);
        assertTrue(idle.history.snapshot(session.body).isEmpty());
        hits = List.of(hit);
        sample(8);
        assertEquals(1, idle.history.snapshot(session.body).size());
        fail = true;
        sample(12);
        assertTrue(idle.history.snapshot(session.body).isEmpty());
    }

    @Test public void structuredPassiveFactsPreserveAssessmentVigilanceAndThreatModes() {
        var binding = session.body;
        var entity = sheep;
        var confirmed = new PassiveFrame.Contact(entity, "minecraft:zombie", POINT, true,
                new Assessment(44, 50, 60, 70, 2d, null), null, ThreatObservationMode.CURRENT_CONFIRMED);
        var vigilanceOnly = new PassiveFrame.Contact(
                new EntityRef(UUID.randomUUID(), WORLD), "minecraft:skeleton", POINT, false,
                null, 27, ThreatObservationMode.RESIDUAL_VIGILANCE);
        var unknownEntity = new EntityRef(UUID.randomUUID(), WORLD);
        var unknown = new PassiveFrame.Contact(unknownEntity, "minecraft:zombie", POINT, null,
                new Assessment(30, 40, 50, 20, null, true), null, ThreatObservationMode.CURRENT_CONFIRMED);
        idle.accept(new PassiveFrame(binding, 8L, 100L, POINT, List.of(confirmed, vigilanceOnly, unknown)));
        var facts = ObservationFactProjection.fromPassive(idle, binding, 100L);
        assertEquals(3, facts.getRows().size());
        var confirmedRow = facts.getRows().stream()
                .filter(row -> row.getMode() == ThreatObservationMode.CURRENT_CONFIRMED
                        && Integer.valueOf(44).equals(row.getRisk())).findFirst().orElseThrow();
        assertEquals(Integer.valueOf(44), confirmedRow.getRisk());
        var vigilanceRow = facts.getRows().stream()
                .filter(row -> row.getMode() == ThreatObservationMode.RESIDUAL_VIGILANCE).findFirst().orElseThrow();
        assertEquals(Integer.valueOf(27), vigilanceRow.getVigilance());
        var limitedReach = facts.getRows().stream()
                .filter(row -> row.getTypeKey().equals("minecraft:zombie")
                        && Integer.valueOf(30).equals(row.getRisk())).findFirst().orElseThrow();
        assertEquals(ThreatObservationMode.CURRENT_CONFIRMED, limitedReach.getMode());
        assertTrue(limitedReach.getRangedReachUnknown());
        var contacts = idle.history.snapshot(binding).get(0).getContacts();
        assertEquals(Boolean.TRUE, contacts.get(new SubjectKey(WORLD, entity.uuid(), null)).getThreat());
        var skeletonKey = new SubjectKey(WORLD, vigilanceOnly.getEntity().uuid(), null);
        assertEquals(Integer.valueOf(27), contacts.get(skeletonKey).getVigilance());
        assertFalse(Boolean.TRUE.equals(contacts.get(skeletonKey).getThreat()));
    }

    @Test public void lateServerIntentRecheckUsesItsOwnTickWithoutRewritingEarlierObservation() {
        var binding = session.body;
        var entity = sheep;
        idle.accept(new PassiveFrame(binding, 4L, 40L, POINT,
                List.of(new PassiveFrame.Contact(entity, "minecraft:zombie", POINT, true, null, null,
                        ThreatObservationMode.CURRENT_CONFIRMED))));
        var before = ObservationFactProjection.fromPassive(idle, binding, 40L);
        assertEquals(ThreatObservationMode.CURRENT_CONFIRMED, before.getRows().get(0).getMode());
        assertEquals(Long.valueOf(40L), before.getRows().get(0).getSourceTick());
        assertNull(before.getRows().get(0).getServerIntentThreat());
        var mark = new VisionCaptureMark(1, entity, "minecraft:zombie", 10, 10, POINT);
        mark.setThreat(Boolean.TRUE);
        var late = ObservationFactProjection.lateIntentRecheck(55L, mark);
        assertEquals(ThreatObservationMode.LATE_SERVER_INTENT_RECHECK, late.getMode());
        assertEquals(Long.valueOf(55L), late.getIntentServerTick());
        assertEquals(Boolean.TRUE, late.getServerIntentThreat());
        var after = ObservationFactProjection.fromPassive(idle, binding, 40L);
        assertEquals(before.getRows().get(0).getSourceTick(), after.getRows().get(0).getSourceTick());
        assertNull(after.getRows().get(0).getServerIntentThreat());
    }

    @Test public void passiveFactsRejectStaleOrForeignBindings() {
        var binding = session.body;
        var other = new AnirufRef(new EntityRef(UUID.randomUUID(), WORLD));
        idle.accept(new PassiveFrame(binding, 8L, 100L, POINT, List.of(
                new PassiveFrame.Contact(sheep, "minecraft:husk", POINT, true, null, null,
                        ThreatObservationMode.CURRENT_CONFIRMED))));
        var fresh = ObservationFactProjection.fromPassive(idle, binding, 100L);
        assertEquals(1, fresh.getRows().size());
        assertEquals("minecraft:husk", fresh.getRows().get(0).getTypeKey());
        var stale = ObservationFactProjection.fromPassive(idle, binding, 100L + mcbot.attention.observation.SightWindow.INTERVAL + 1);
        assertTrue(stale.isEmpty());
        assertEquals("stale", stale.getReason());
        assertTrue(stale.getRows().stream().noneMatch(row -> "minecraft:husk".equals(row.getTypeKey())));
        var foreign = ObservationFactProjection.fromPassive(idle, other, 100L);
        assertTrue(foreign.isEmpty());
        assertEquals("binding_mismatch", foreign.getReason());
        var unbound = ObservationFactProjection.fromPassive(idle, null, 100L);
        assertTrue(unbound.isEmpty());
        assertEquals("unbound", unbound.getReason());
    }

    @Test public void gapsWorldClockJumpsAndRebindingEvenSameUuidBreakContinuity() {
        sample(0);
        sample(4);
        assertEquals(2, idle.history.snapshot(session.body).size());
        sample(12);
        assertEquals(1, idle.history.snapshot(session.body).size());
        offset++;
        sample(16);
        assertEquals(1, idle.history.snapshot(session.body).size());
        var old = session.body;
        session.bind(old.entity());
        assertTrue(idle.history.snapshot(session.body).isEmpty());
        sample(20);
        assertEquals(1, idle.history.snapshot(session.body).size());
        assertTrue(idle.history.snapshot(old).isEmpty());
        session.clear();
        sample(24);
        assertEquals(5, queries);
    }

    private void sample(long time) {
        tick = time;
        senses.onIdle(new ServerIdleWindow() {
            @Override public long tick() { return time; }
            @Override public boolean hasTime() { return available; }
        });
    }

    private VisionQueryResult query(VisionQueryParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(session.body.entity(), param.getObserver());
        assertTrue(param.isCheckLineOfSight());
        assertFalse(param.isPickRay());
        assertNull(param.getMaxBlockHits());
        assertEquals(8, param.getMaxHits());
        assertEquals(Integer.valueOf(64), param.getCandidateLimit());
        assertEquals(75f, param.getMargin().getHalfHorizontalFov(), 0);
        assertEquals(16., param.getMaxRange(), 0.);
        queries++;
        if (fail) throw new IllegalStateException();
        if (expireInQuery) available = false;
        var rays = param.getEntityRayBudget();
        if (available) for (int i = 0; i < 12; i++) assertTrue(rays.tryAcquire());
        assertFalse(rays.tryAcquire());
        return new VisionQueryResult(VecCoords.of(0, 65, 0), 0, 0, Optional.empty(), hits);
    }

    private EntitySnapshot read(EntityRef ref) {
        assertSame(server, Thread.currentThread());
        reads++;
        return new EntitySnapshot(ref, true,
                new EntityPlacement(POINT, new Coords(2, 64, 0), tick + offset, 1),
                new EntityIdentity(ref.uuid(), "", "minecraft:sheep"),
                new EntityKinematics(VecCoords.of(0, 0, 0), true, false, false),
                Optional.empty(), Optional.empty());
    }

    private static final class Session implements AnirufSession {
        private AnirufRef body = new AnirufRef(new EntityRef(UUID.randomUUID(), WORLD));

        @Override public Optional<AnirufRef> bound() { return Optional.ofNullable(body); }
        @Override public void bind(EntityRef entity) { body = new AnirufRef(entity); }
        @Override public void clear() { body = null; }
        @Override public void tick() { throw new AssertionError(); }
        @Override public void setTickDriver(AnirufTickDriver driver) { throw new AssertionError(); }
        @Override public AnirufTickDriver tickDriver() { throw new AssertionError(); }
    }
}
