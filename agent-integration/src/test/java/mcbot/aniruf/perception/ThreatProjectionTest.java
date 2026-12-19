package mcbot.aniruf.perception;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.attention.focus.AttentionFocus;
import mcbot.common.domain.VecCoords;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.api.entity.vision.domain.VisionCombat;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import org.junit.Test;

public class ThreatProjectionTest extends ObservationFixture {
    private boolean hostile = true;
    private boolean absent;

    @Override protected VisionQueryResult observe(VisionQueryParam param) {
        var eye = VecCoords.of(0, 2.6, 0);
        if (absent) return new VisionQueryResult(eye, 0, 0, Optional.empty(), List.of());
        var near = new VisionEntityHit(ref(4), 5, VecCoords.of(0, 2.6, 5), hostile);
        var far = new VisionEntityHit(ref(5), 6, VecCoords.of(0, 2.6, 6), hostile);
        var view = new VisionQueryResult(eye, 0, 0, Optional.empty(), List.of(near, far));
        view.supplement().setObserverVelocity(VecCoords.of(0, 0, 0));
        view.supplement().setObserverDefense(new VisionCombat.Defense(20d, 20d, 0d, 0d, 0, false, false, false));
        view.supplement().setContacts(List.of(contact(near, 0), contact(far, -.5)));
        return view;
    }

    private VisionContact contact(VisionEntityHit hit, double velocity) {
        var detail = new VisionContact(hit.entity(), hit.hitPos(), false, false, true);
        detail.setVelocity(VecCoords.of(0, 0, velocity));
        detail.setTargetingObserver(hostile);
        var combat = new VisionCombat();
        combat.setMeleeDistance(hit.distance());
        combat.setMeleeReach(2d);
        combat.setAttackDamage(5d);
        detail.setCombat(combat);
        return detail;
    }

    @Test public void disappearanceAndBenignReappearanceOnlyReorderRealHits() throws Exception {
        var tool = new PerceptionMcpController(queue, queries);
        var focus = new AttentionFocus();
        var method = Arrays.stream(tool.getClass().getDeclaredMethods())
                .filter(m -> m.getName().equals("perception")).findFirst().orElseThrow();
        for (long now : new long[]{1, 10, 41, 400}) {
            hostile = now == 1;
            absent = now == 10;
            var pending = tool.perception(List.of(PerceptionSection.visible, PerceptionSection.threats),
                    12d, null, null, null, null);
            for (long tick = now; !pending.isDone() && tick < now + 8; tick++) queue.tick(tick);
            var result = pending.getNow(null);
            assertNotNull(result);
            var order = focus.project(method, null, result, note -> {
                if (!hostile) fail("No threat may be appended after release");
            });
            if (hostile) continue;
            assertTrue(result.getThreats().getObserved().isEmpty());
            var rows = result.getVisibleEntities();
            assertTrue(rows.stream().allMatch(row -> row.getRisk() == null));
            assertFalse(ModJson.stringify(result).contains("vigilance"));
            if (absent) {
                assertTrue(rows.isEmpty());
            } else if (now == 41) {
                assertEquals(22, (int) rows.get(1).getVigilance());
                assertEquals(List.of(1, 0), order.get(PerceptionResult.class.getDeclaredField("visibleEntities")));
            } else {
                assertNull(rows.get(1).getVigilance());
                assertTrue(order.isEmpty());
            }
        }
    }

    @Test public void approachingThreatWinsWithoutChangingTheOriginalVisualRows() throws Exception {
        var tool = new PerceptionMcpController(queue, queries);
        var pending = tool.perception(List.of(PerceptionSection.visible, PerceptionSection.threats),
                12d, null, null, null, null);
        for (long tick = 1; !pending.isDone() && tick < 10; tick++) queue.tick(tick);
        var result = pending.getNow(null);
        assertNotNull(result);
        var method = Arrays.stream(tool.getClass().getDeclaredMethods())
                .filter(m -> m.getName().equals("perception")).findFirst().orElseThrow();
        var order = new AttentionFocus().project(method, null, result, note -> {});
        assertEquals(List.of(1, 0), order.get(PerceptionResult.class.getDeclaredField("visibleEntities")));
        var rows = result.getVisibleEntities();
        assertEquals(5d, rows.get(0).getDistance(), 0);
        assertEquals(44, (int) rows.get(1).getRisk());
        assertTrue(rows.get(1).getRisk() > rows.get(0).getRisk());
        var top = result.getThreats().getObserved().get(0);
        assertEquals(rows.get(1).getReferenceId(), top.getReferenceId());
        assertEquals(rows.get(1).getRisk(), top.getAssessment().getScore());
        assertFalse(ModJson.stringify(result).contains("attack_damage"));
    }
}
