package mcbot.aniruf.session;

import static org.junit.Assert.assertEquals;

import java.util.Optional;
import java.util.UUID;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseResult;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntityView;
import org.junit.Test;

/** Smoke test that the aniruf wrapper still drives motion pulse enrichment. */
public class AnirufSessionPulseEnrichmentTest {

    private static final AnirufRef SELF =
            new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));

    @Test
    public void enrich_delegatesToMotionSessionPulseEnrichment() {
        AnirufSessionPulseEnrichment enrichment = new AnirufSessionPulseEnrichment();
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        EntityView view = new EntityView(
                0f, 0f, VecCoords.of(0, 64, 0), Optional.empty(), Optional.empty());
        AnirufControlState control = AnirufControlState.active(1.0, 0.0, false, false, "test");

        enrichment.enrich(SELF, 1L, sink, control, view, requestId -> Optional.empty());

        CountingMotion motion = new CountingMotion();
        sink.pulses().commitPulses(
                new AnirufAccessPorts(SELF, motion, stubAttack(), (s, p) -> new AnirufUseResult()));
        assertEquals(2, motion.pulseCount);
    }

    private static AnirufAttackAccess stubAttack() {
        return new AnirufAttackAccess() {
            @Override
            public AnirufAttackEntityResult attackEntity(AnirufRef self, AnirufAttackEntityParam param) {
                return new AnirufAttackEntityResult();
            }

            @Override
            public AnirufBreakBlockResult breakBlock(AnirufRef self, AnirufBreakBlockParam param) {
                return new AnirufBreakBlockResult();
            }
        };
    }

    private static final class CountingMotion implements AnirufMotionAccess {
        int pulseCount;

        @Override
        public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            return new AnirufLocomotionResult();
        }

        @Override
        public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
            return new AnirufJumpResult();
        }

        @Override
        public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
            pulseCount++;
            return new AnirufLookResult();
        }

        @Override
        public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
            pulseCount++;
            return new AnirufBodyTurnResult();
        }
    }
}