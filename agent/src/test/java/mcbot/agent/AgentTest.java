package mcbot.agent;

import mcbot.agent.testsupport.GameplayCapabilityPortsRule;
import org.junit.ClassRule;

/** Base fixture: installs gameplay capability ports once per test class JVM. */
public abstract class AgentTest {
    @ClassRule
    public static final GameplayCapabilityPortsRule GAMEPLAY_PORTS = new GameplayCapabilityPortsRule();
}