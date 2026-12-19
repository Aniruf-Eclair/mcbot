package mcbot.aniruf.slice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.aniruf.slice.domain.AnirufSliceLaunchParam;
import mcbot.aniruf.slice.domain.AnirufSliceLaunchResult;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.slice.AnirufSliceTimeline;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class AnirufSliceLaunchesTest {

    @Test
    public void launch_installsSlicePlayerDriver() {
        AtomicReference<AnirufTickDriver> driver = new AtomicReference<>(AnirufTickDrivers.noOp());
        AnirufSession session = new AnirufSession() {
            @Override
            public Optional<AnirufRef> bound() {
                return Optional.empty();
            }

            @Override
            public void bind(EntityRef controlledBody) {}

            @Override
            public void clear() {}

            @Override
            public void tick() {}

            @Override
            public void setTickDriver(AnirufTickDriver next) {
                driver.set(next);
            }

            @Override
            public AnirufTickDriver tickDriver() {
                return driver.get();
            }
        };

        var plan = new AnirufSliceTimeline()
                .forTicks(0, 2, (self, tick, sink) -> {})
                .freeze();
        AnirufSliceLaunchParam param = new AnirufSliceLaunchParam();
        param.setPlanLabel("test-plan");

        AnirufSliceLaunchResult result = AnirufSliceLaunches.launch(session, plan, param);

        assertNotNull(driver.get());
        assertTrue(result.isLaunched());
        assertEquals(Integer.valueOf(2), result.getDurationTicks());
        assertEquals("test-plan", result.getPlanLabel());
    }

    @Test(expected = mcbot.aniruf.exception.AnirufException.class)
    public void launch_requiresSession() {
        var plan = new AnirufSliceTimeline()
                .forTicks(0, 1, (s, t, sink) -> {})
                .freeze();
        AnirufSliceLaunches.launch(null, plan, null);
    }
}