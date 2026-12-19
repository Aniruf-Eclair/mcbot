package mcbot.agent.testsupport;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.rules.ExternalResource;

/** JUnit class rule that installs gameplay capability ports once per forked test JVM. */
public final class GameplayCapabilityPortsRule extends ExternalResource {
    private static final AtomicBoolean INSTALLED = new AtomicBoolean();

    @Override
    protected void before() {
        if (INSTALLED.compareAndSet(false, true)) {
            GameplayCapabilityPortsTestSupport.ensureInstalled();
        }
    }
}