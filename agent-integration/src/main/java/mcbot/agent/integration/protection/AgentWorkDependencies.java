package mcbot.agent.integration.protection;

import mcbot.agent.AgentHost;
import mcbot.agent.protection.ContextWorkDependencies;
import mcbot.agent.protection.port.WorkDependencyRegister;

/** Bridges gameplay task reports to agent-side work protection leases. */
public final class AgentWorkDependencies {
    private AgentWorkDependencies() {}

    public static WorkDependencyRegister bind(AgentHost host) {
        return new ContextWorkDependencies(host.contextProtection());
    }
}