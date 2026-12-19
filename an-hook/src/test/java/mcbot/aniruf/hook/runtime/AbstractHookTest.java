package mcbot.aniruf.hook.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Set;
import mcbot.common.aniruf.AnirufParam;
import mcbot.aniruf.hook.exception.HookException;
import mcbot.aniruf.hook.runtime.domain.HookSignalResult;
import org.junit.Test;

public class AbstractHookTest {
    private static final class SampleParam extends AnirufParam {
        private Integer value;

        Integer getValue() {
            return value;
        }

        void setValue(Integer value) {
            this.value = value;
        }
    }

    private static final class RecordingHook extends AbstractHook<SampleParam> {
        int detectCalls;
        int resetCalls;
        boolean nextDetect;

        RecordingHook(String id, int cooldownFrames) {
            super(id, SampleParam.class, cooldownFrames);
        }

        @Override
        protected boolean detect(SampleParam input) {
            detectCalls++;
            return nextDetect;
        }

        @Override
        protected void resetState() {
            resetCalls++;
        }
    }

    @Test
    public void evaluateAndResetDelegateToSubclass() {
        RecordingHook hook = new RecordingHook("test_hook", 3);
        SampleParam param = new SampleParam();
        param.setValue(1);

        hook.nextDetect = true;
        assertTrue(hook.evaluate(param));
        assertEquals(1, hook.detectCalls);

        hook.nextDetect = false;
        assertFalse(hook.evaluate(param));
        assertEquals(2, hook.detectCalls);

        hook.reset();
        assertEquals(1, hook.resetCalls);
    }

    @Test
    public void exposesReadOnlyMetadata() {
        RecordingHook hook = new RecordingHook("stable_id", 0);
        assertEquals("stable_id", hook.getId());
        assertEquals(SampleParam.class, hook.getInputType());
        assertEquals(0, hook.getCooldownFrames());
    }

    @Test
    public void rejectsEmptyHookId() {
        try {
            new RecordingHook("", 0);
            fail("expected HookException");
        } catch (HookException e) {
            assertEquals(HookException.INVALID_ARGUMENT, e.getCode());
        }
        try {
            new RecordingHook(null, 0);
            fail("expected HookException");
        } catch (HookException e) {
            assertEquals(HookException.INVALID_ARGUMENT, e.getCode());
        }
    }

    @Test
    public void rejectsNegativeCooldown() {
        try {
            new RecordingHook("id", -1);
            fail("expected HookException");
        } catch (HookException e) {
            assertEquals(HookException.INVALID_ARGUMENT, e.getCode());
        }
    }

    @Test
    public void noPublicDispatchMethodsOutsidePackageReaders() {
        Set<String> allowedPublicInstance = Set.of("getId", "getInputType", "getCooldownFrames");
        for (Method method : AbstractHook.class.getMethods()) {
            if (method.getDeclaringClass() == Object.class) {
                continue;
            }
            if (method.getDeclaringClass() != AbstractHook.class) {
                continue;
            }
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            if (!allowedPublicInstance.contains(method.getName())) {
                fail("unexpected public dispatch API: " + method);
            }
        }
    }

    @Test
    public void hookSignalResultIsFieldOnlyDto() {
        HookSignalResult result = new HookSignalResult();
        result.setHookId("low_air");
        result.setSampleTick(105L);
        result.setSequence(1L);
        result.setDimensionKey("minecraft:overworld");
        assertEquals("low_air", result.getHookId());
        assertEquals(Long.valueOf(105L), result.getSampleTick());
        assertEquals(Long.valueOf(1L), result.getSequence());
        assertEquals("minecraft:overworld", result.getDimensionKey());
        assertTrue(
                Arrays.stream(HookSignalResult.class.getDeclaredMethods())
                        .filter(m -> !m.isSynthetic())
                        .allMatch(
                                m ->
                                        m.getName().startsWith("get")
                                                || m.getName().startsWith("set")
                                                || m.getName().equals("equals")
                                                || m.getName().equals("hashCode")
                                                || m.getName().equals("canEqual")
                                                || m.getName().equals("toString")));
    }
}