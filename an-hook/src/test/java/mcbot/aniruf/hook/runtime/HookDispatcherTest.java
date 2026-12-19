package mcbot.aniruf.hook.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import mcbot.common.aniruf.AnirufParam;
import mcbot.aniruf.hook.exception.HookException;
import mcbot.aniruf.hook.runtime.domain.HookSignalResult;
import org.junit.Test;

public class HookDispatcherTest {
    private static final class SampleParam extends AnirufParam {}

    private static final class OtherParam extends AnirufParam {}

    private static final class TrackingHook extends AbstractHook<SampleParam> {
        final List<Long> detectTicks = new ArrayList<>();
        boolean nextDetect;
        boolean throwOnDetect;
        HookDispatcher dispatcherForReentry;

        TrackingHook(String id, int cooldownFrames) {
            super(id, SampleParam.class, cooldownFrames);
        }

        @Override
        protected boolean detect(SampleParam input) {
            if (dispatcherForReentry != null) {
                dispatcherForReentry.dispatch(
                        "minecraft:overworld",
                        0L,
                        input,
                        () -> {
                            throw new AssertionError("sequence must not be consumed on reentry");
                        });
            }
            if (throwOnDetect) {
                throw new IllegalStateException("detect failed for " + getId());
            }
            detectTicks.add(input.getTimestamp());
            return nextDetect;
        }

        @Override
        protected void resetState() {
            detectTicks.clear();
            nextDetect = false;
            throwOnDetect = false;
        }
    }

    @Test
    public void sortsHooksByIdRegardlessOfRegistrationOrder() {
        TrackingHook zHook = new TrackingHook("z_hook", 0);
        TrackingHook aHook = new TrackingHook("a_hook", 0);
        zHook.nextDetect = true;
        aHook.nextDetect = true;

        HookDispatcher dispatcher = new HookDispatcher(List.of(zHook, aHook));
        AtomicLong sequence = new AtomicLong(1);
        List<HookSignalResult> signals =
                dispatcher.dispatch("minecraft:overworld", 10L, new SampleParam(), sequence::getAndIncrement);

        assertEquals(2, signals.size());
        assertEquals("a_hook", signals.get(0).getHookId());
        assertEquals("z_hook", signals.get(1).getHookId());
        assertEquals(1L, (long) signals.get(0).getSequence());
        assertEquals(2L, (long) signals.get(1).getSequence());
    }

    @Test
    public void rejectsDuplicateHookIdsAtConstruction() {
        TrackingHook first = new TrackingHook("dup", 0);
        TrackingHook second = new TrackingHook("dup", 0);
        try {
            new HookDispatcher(List.of(first, second));
            fail("expected HookException");
        } catch (HookException e) {
            assertEquals(HookException.INVALID_ARGUMENT, e.getCode());
        }
    }

    @Test
    public void duplicateBindingSampleFrameSkipsSecondEvaluation() {
        TrackingHook hook = new TrackingHook("only", 0);
        hook.nextDetect = true;
        HookDispatcher dispatcher = new HookDispatcher(List.of(hook));
        SampleParam input = new SampleParam();
        AtomicLong sequence = new AtomicLong(1);

        List<HookSignalResult> first =
                dispatcher.dispatch("minecraft:overworld", 42L, input, sequence::getAndIncrement);
        hook.nextDetect = true;
        List<HookSignalResult> second =
                dispatcher.dispatch("minecraft:overworld", 42L, input, sequence::getAndIncrement);

        assertEquals(1, first.size());
        assertTrue(second.isEmpty());
        assertEquals(1, hook.detectTicks.size());
        assertEquals(2L, sequence.get());
    }

    @Test
    public void recoveryRunsDuringCooldownWithoutPublishingOrConsumingSequence() {
        TrackingHook hook = new TrackingHook("cool", 5);
        hook.nextDetect = true;
        HookDispatcher dispatcher = new HookDispatcher(List.of(hook));
        SampleParam input = new SampleParam();
        AtomicLong sequence = new AtomicLong(1);

        dispatcher.dispatch("minecraft:overworld", 100L, input, sequence::getAndIncrement);

        hook.nextDetect = true;
        List<HookSignalResult> duringCooldown =
                dispatcher.dispatch("minecraft:overworld", 102L, input, sequence::getAndIncrement);
        assertTrue(duringCooldown.isEmpty());
        assertEquals(2, hook.detectTicks.size());
        assertEquals(2L, sequence.get());
    }

    @Test
    public void faultInOneHookAllowsOtherHookToPublish() {
        TrackingHook failing = new TrackingHook("broken", 0);
        TrackingHook healthy = new TrackingHook("healthy", 0);
        failing.throwOnDetect = true;
        healthy.nextDetect = true;

        HookDispatcher dispatcher = new HookDispatcher(List.of(failing, healthy));
        AtomicLong sequence = new AtomicLong(10);
        List<HookSignalResult> signals =
                dispatcher.dispatch("minecraft:overworld", 7L, new SampleParam(), sequence::getAndIncrement);

        assertEquals(1, signals.size());
        assertEquals("healthy", signals.get(0).getHookId());
        assertEquals(10L, (long) signals.get(0).getSequence());

        failing.throwOnDetect = false;
        failing.nextDetect = true;
        healthy.nextDetect = false;
        List<HookSignalResult> afterFault =
                dispatcher.dispatch("minecraft:overworld", 8L, new SampleParam(), sequence::getAndIncrement);
        assertTrue(afterFault.isEmpty());
    }

    @Test
    public void rejectsRecursiveDispatchFromDetect() {
        TrackingHook hook = new TrackingHook("reenter", 0);
        HookDispatcher dispatcher = new HookDispatcher(List.of(hook));
        hook.dispatcherForReentry = dispatcher;

        try {
            dispatcher.dispatch("minecraft:overworld", 1L, new SampleParam(), () -> 1L);
            fail("expected HookException");
        } catch (HookException e) {
            assertEquals(HookException.INVALID_STATE, e.getCode());
        }
    }

    @Test
    public void resetClearsCooldownQuarantineAndHookState() {
        TrackingHook failing = new TrackingHook("broken", 0);
        TrackingHook gated = new TrackingHook("gated", 5);
        failing.throwOnDetect = true;
        gated.nextDetect = true;

        HookDispatcher dispatcher = new HookDispatcher(List.of(failing, gated));
        SampleParam input = new SampleParam();
        AtomicLong sequence = new AtomicLong(1);

        dispatcher.dispatch("minecraft:overworld", 50L, input, sequence::getAndIncrement);

        gated.nextDetect = true;
        List<HookSignalResult> stillCooling =
                dispatcher.dispatch("minecraft:overworld", 52L, input, sequence::getAndIncrement);
        assertTrue(stillCooling.isEmpty());

        dispatcher.reset();

        failing.throwOnDetect = false;
        failing.nextDetect = true;
        gated.nextDetect = true;
        List<HookSignalResult> afterReset =
                dispatcher.dispatch("minecraft:overworld", 52L, input, sequence::getAndIncrement);
        assertEquals(2, afterReset.size());
        assertEquals("broken", afterReset.get(0).getHookId());
        assertEquals("gated", afterReset.get(1).getHookId());
    }

    @Test
    public void unpublishedDetectDoesNotConsumeSequence() {
        TrackingHook hook = new TrackingHook("quiet", 0);
        hook.nextDetect = false;
        HookDispatcher dispatcher = new HookDispatcher(List.of(hook));
        AtomicInteger sequenceCalls = new AtomicInteger();

        List<HookSignalResult> signals =
                dispatcher.dispatch(
                        "minecraft:overworld",
                        3L,
                        new SampleParam(),
                        () -> {
                            sequenceCalls.incrementAndGet();
                            return 99L;
                        });

        assertTrue(signals.isEmpty());
        assertEquals(0, sequenceCalls.get());
        assertEquals(1, hook.detectTicks.size());
    }

    @Test
    public void matchesExactInputTypeOnly() {
        TrackingHook hook = new TrackingHook("sample", 0);
        hook.nextDetect = true;
        HookDispatcher dispatcher = new HookDispatcher(List.of(hook));

        List<HookSignalResult> mismatch =
                dispatcher.dispatch("minecraft:overworld", 1L, new OtherParam(), () -> 1L);
        assertTrue(mismatch.isEmpty());
        assertTrue(hook.detectTicks.isEmpty());
    }

    @Test
    public void returnsImmutableSignalList() {
        TrackingHook hook = new TrackingHook("imm", 0);
        hook.nextDetect = true;
        HookDispatcher dispatcher = new HookDispatcher(List.of(hook));

        List<HookSignalResult> signals =
                dispatcher.dispatch("minecraft:overworld", 5L, new SampleParam(), () -> 1L);
        try {
            signals.add(new HookSignalResult());
            fail("expected unsupported operation");
        } catch (UnsupportedOperationException expected) {
            assertEquals(1, signals.size());
        }
    }
}