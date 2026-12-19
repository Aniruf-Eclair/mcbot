package mcbot.attention.wake;

import mcbot.attention.wake.annotation.Wake;
import mcbot.attention.wake.enums.WakePriority;

/** Controller fixtures with {@code @Wake} declarations for registry and state-machine tests. */
final class WakeTestSources {
    private WakeTestSources() {}

    static class BasicController {
        @Wake(id = "test.default")
        public void defaultSource() {}

        @Wake(id = "test.gaze", priority = WakePriority.HIGH, cooldownTicks = 5, ttlTicks = 12)
        public void gaze() {}
    }

    static class ZeroLimitsController {
        @Wake(id = "test.zero", priority = WakePriority.URGENT, cooldownTicks = 0, ttlTicks = 0)
        public void zero() {}
    }

    static class PlainController {
        public void unannotated() {}
    }

    static class InheritedController extends BaseController {
        @Wake(id = "test.child")
        public void child() {}
    }

    static class BaseController {
        @Wake(id = "test.inherited")
        public void parent() {}
    }

    static class BlankIdController {
        @Wake(id = "   ")
        public void blank() {}
    }

    static class NegativeCooldownController {
        @Wake(id = "test.negative.cooldown", cooldownTicks = -1)
        public void invalid() {}
    }

    static class NegativeTtlController {
        @Wake(id = "test.negative.ttl", ttlTicks = -3)
        public void invalid() {}
    }

    static class DuplicateInClassController {
        @Wake(id = "test.duplicate")
        public void first() {}

        @Wake(id = "test.duplicate")
        public void second() {}
    }

    static class DuplicateOtherController {
        @Wake(id = "test.default")
        public void duplicate() {}
    }

    static class AttentionSources {
        @Wake(id = "test.plain")
        public void plain() {}

        @Wake(id = "test.cool", cooldownTicks = 10, ttlTicks = 20)
        public void cool() {}

        @Wake(id = "test.short", ttlTicks = 5)
        public void shortTtl() {}

        @Wake(id = "test.urgent", priority = WakePriority.URGENT)
        public void urgent() {}

        @Wake(id = "test.high", priority = WakePriority.HIGH, ttlTicks = 30)
        public void high() {}

        @Wake(id = "test.low", priority = WakePriority.LOW)
        public void low() {}
    }
}
