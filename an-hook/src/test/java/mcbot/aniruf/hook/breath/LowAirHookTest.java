package mcbot.aniruf.hook.breath;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import mcbot.aniruf.hook.breath.constant.LowAirHookIds;
import mcbot.aniruf.hook.breath.domain.LowAirParam;
import org.junit.Before;
import org.junit.Test;

public class LowAirHookTest {
    private static final class DetectingLowAirHook extends LowAirHook {
        boolean detectLowAir(LowAirParam param) {
            return detect(param);
        }

        void resetHook() {
            resetState();
        }
    }

    private DetectingLowAirHook hook;

    @Before
    public void setUp() {
        hook = new DetectingLowAirHook();
    }

    private static LowAirParam param(Integer air, Integer max) {
        LowAirParam p = new LowAirParam();
        p.setAirSupply(air);
        p.setMaxAirSupply(max);
        return p;
    }

    @Test
    public void exposesStableIdAndInputType() {
        assertEquals(LowAirHookIds.LOW_AIR, hook.getId());
        assertEquals(LowAirParam.class, hook.getInputType());
        assertEquals(0, hook.getCooldownFrames());
    }

    @Test
    public void readmeFullSequence_holdsLatchUntilResetThenReenters() {
        assertFalse(hook.detectLowAir(param(61, 300)));
        assertTrue(hook.detectLowAir(param(60, 300)));
        assertFalse(hook.detectLowAir(param(0, 300)));
        assertFalse(hook.detectLowAir(param(-2, 300)));
        assertFalse(hook.detectLowAir(param(null, 300)));
        assertFalse(hook.detectLowAir(param(119, 300)));
        assertFalse(hook.detectLowAir(param(120, 300)));
        assertTrue(hook.detectLowAir(param(0, 300)));
    }

    @Test
    public void firstValidSampleAlreadyLow_firesOnce() {
        assertTrue(hook.detectLowAir(param(0, 300)));
        assertFalse(hook.detectLowAir(param(0, 300)));
    }

    @Test
    public void skipsNonPositiveMaxWithoutEntering() {
        assertFalse(hook.detectLowAir(param(0, 0)));
        assertFalse(hook.detectLowAir(param(-1, 0)));
        assertFalse(hook.detectLowAir(param(10, -5)));
        assertFalse(hook.detectLowAir(param(0, null)));
    }

    @Test
    public void skipsMissingFieldsWithoutChangingLatch() {
        assertTrue(hook.detectLowAir(param(0, 300)));
        assertFalse(hook.detectLowAir(param(null, 300)));
        assertFalse(hook.detectLowAir(param(300, null)));
        assertFalse(hook.detectLowAir(new LowAirParam()));
        assertFalse(hook.detectLowAir(param(119, 300)));
    }

    @Test
    public void skipsAirAboveMax() {
        assertFalse(hook.detectLowAir(param(301, 300)));
        assertFalse(hook.detectLowAir(param(1000, 300)));
        assertTrue(hook.detectLowAir(param(0, 300)));
        assertFalse(hook.detectLowAir(param(400, 300)));
        assertFalse(hook.detectLowAir(param(0, 300)));
    }

    @Test
    public void integerExtremes_respectsScaledComparisons() {
        int max = Integer.MAX_VALUE / 8;
        int enterAir = max / 5;
        assertTrue(hook.detectLowAir(param(enterAir, max)));
        assertFalse(hook.detectLowAir(param(enterAir + 1, max)));
        hook.resetHook();
        int resetAir = (2 * max + 4) / 5;
        assertTrue(hook.detectLowAir(param(enterAir, max)));
        assertFalse(hook.detectLowAir(param(resetAir, max)));
        assertTrue(hook.detectLowAir(param(enterAir, max)));
    }

    @Test
    public void resetState_clearsLatchSoNextEnterFires() {
        assertTrue(hook.detectLowAir(param(0, 300)));
        assertFalse(hook.detectLowAir(param(1, 300)));
        hook.resetHook();
        assertTrue(hook.detectLowAir(param(0, 300)));
    }

    @Test
    public void resetViaRecovery_doesNotNotifyUntilReenter() {
        assertTrue(hook.detectLowAir(param(60, 300)));
        assertFalse(hook.detectLowAir(param(120, 300)));
        assertFalse(hook.detectLowAir(param(119, 300)));
        assertTrue(hook.detectLowAir(param(60, 300)));
    }
}