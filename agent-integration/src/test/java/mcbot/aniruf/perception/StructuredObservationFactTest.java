package mcbot.aniruf.perception;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Optional;
import mcbot.agent.integration.mcp.AgentToolExecutor;
import mcbot.agent.integration.mcp.ObservationFactProjection;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionCombat;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import org.junit.Test;

/** Active perception projection supplies structured facts without any renderer. */
public class StructuredObservationFactTest extends ObservationFixture implements VisionRead {
    private final PerceptionQueries threatQueries = new PerceptionQueries(new PostureQuery(entities, this),
            new VisionQuery(this), this::query, entities, this, this::inspect);
    private final PerceptionMcpController threatTools = new PerceptionMcpController(queue, threatQueries);

    @Test public void activeProjectionProvidesFactsWithoutImages() throws Exception {
        var pending = threatTools.perception(List.of(PerceptionSection.visible, PerceptionSection.threats),
                12d, null, null, null, null);
        for (long tick = 1; !pending.isDone() && tick < 10; tick++) queue.tick(tick);
        var result = pending.getNow(null);
        assertNotNull(result);
        var facts = ObservationFactProjection.fromActive(result);
        assertFalse(facts.isEmpty());
        assertTrue(facts.getRows().stream()
                .anyMatch(row -> row.getMode() == ThreatObservationMode.CURRENT_CONFIRMED));
    }

    @Test public void visibleOnlyRiskScoreAppearsWithoutThreatSection() throws Exception {
        var pending = threatTools.perception(List.of(PerceptionSection.visible), 12d, null, null, null, null);
        for (long tick = 1; !pending.isDone() && tick < 10; tick++) queue.tick(tick);
        var result = pending.getNow(null);
        assertNotNull(result);
        var facts = ObservationFactProjection.fromActive(result);
        assertTrue(facts.getRows().stream().anyMatch(row -> row.getMode() == ThreatObservationMode.CURRENT_CONFIRMED
                && row.getRisk() != null));
    }

    @Test public void executorCapturesStructuredFactsWithNullAgentVision() throws Exception {
        var pending = threatTools.perception(List.of(PerceptionSection.visible, PerceptionSection.threats),
                12d, null, null, null, null);
        for (long tick = 1; !pending.isDone() && tick < 12; tick++) queue.tick(tick);
        var result = pending.getNow(null);
        assertNotNull(result);
        var executor = AgentToolExecutor.withoutVision();
        executor.applyStructuredObservation(ObservationFactProjection.fromActive(result));
        assertNotNull(executor.structuredObservationPack());
        assertFalse(executor.structuredObservationPack().isEmpty());
    }

    @Override public VisionQueryResult query(VisionQueryParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(self.entity(), param.getObserver());
        if (param.getBlockRaySlice() != null || param.getEntityRayBudget() == null) {
            return observe(param);
        }
        assertTrue(param.getEntityRayBudget().tryAcquire());
        var point = VecCoords.of(1, 2.6, 0);
        var view = new VisionQueryResult(VecCoords.of(0, 2.6, 0), yaw == null ? 0f : yaw, pitch, Optional.empty(),
                List.of(new VisionEntityHit(seen, 1d, point, true)));
        var details = new VisionContact(seen, point, false, false, true);
        var combat = new VisionCombat();
        combat.setMeleeReach(2d);
        combat.setMeleeDistance(1d);
        combat.setAttackDamage(5d);
        details.setCombat(combat);
        details.setTargetingObserver(true);
        view.supplement().setContacts(List.of(details));
        view.supplement().setObserverVelocity(VecCoords.of(0, 0, 0));
        view.supplement().setObserverDefense(new VisionCombat.Defense(20d, 20d, 0d, 0d, 0, false, false, false));
        return view;
    }
}