package mcbot.agent.integration.behavior;

import mcbot.agent.integration.perception.IntegrationPerceptionReceiptShape;
import mcbot.agent.tool.port.GameplayCapabilityPorts;

/** Installs gameplay-backed ports for {@code mod/agent} tool semantics. */
public final class GameplayCapabilityWiring {
    private static final IntegrationActionReceiptSemantics MOVEMENT_SEMANTICS = new IntegrationActionReceiptSemantics();
    private static final IntegrationMoveRetryCapPort MOVE_RETRY_CAP = new IntegrationMoveRetryCapPort();
    private static final IntegrationPerceptionReceiptShape PERCEPTION_SHAPE = new IntegrationPerceptionReceiptShape();

    private GameplayCapabilityWiring() {}

    public static void install() {
        GameplayCapabilityPorts.install(MOVEMENT_SEMANTICS, MOVE_RETRY_CAP, PERCEPTION_SHAPE);
    }
}