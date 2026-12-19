package mcbot.agent.testsupport;

import mcbot.agent.tool.port.GameplayCapabilityPorts;

/** Installs gameplay capability ports for {@code :agent:test} without {@code agent-integration}. */
public final class GameplayCapabilityPortsTestSupport {
    private static final TestActionReceiptSemantics ACTION_RECEIPT_SEMANTICS = new TestActionReceiptSemantics();
    private static final TestMoveRetryCapPort MOVE_RETRY_CAP = new TestMoveRetryCapPort();
    private static final TestPerceptionReceiptShape PERCEPTION_SHAPE = new TestPerceptionReceiptShape();
    private static volatile boolean installed;

    private GameplayCapabilityPortsTestSupport() {}

    public static void ensureInstalled() {
        if (installed) return;
        synchronized (GameplayCapabilityPortsTestSupport.class) {
            if (!installed) {
                GameplayCapabilityPorts.install(ACTION_RECEIPT_SEMANTICS, MOVE_RETRY_CAP, PERCEPTION_SHAPE);
                installed = true;
            }
        }
    }
}