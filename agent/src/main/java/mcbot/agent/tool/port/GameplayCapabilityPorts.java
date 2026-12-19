package mcbot.agent.tool.port;

/** Static registry for gameplay-backed agent tool semantics; installed at assembly/bootstrap. */
public final class GameplayCapabilityPorts {
    private static volatile ActionReceiptSemantics actionReceiptSemantics;
    private static volatile MoveRetryCapPort moveRetryCap;
    private static volatile PerceptionReceiptShape perceptionReceipt;

    private GameplayCapabilityPorts() {}

    public static void install(ActionReceiptSemantics semantics, MoveRetryCapPort retry,
            PerceptionReceiptShape perception) {
        actionReceiptSemantics = semantics;
        moveRetryCap = retry;
        perceptionReceipt = perception;
    }

    public static ActionReceiptSemantics actionReceiptSemantics() {
        return require(actionReceiptSemantics, "actionReceiptSemantics");
    }

    public static MoveRetryCapPort moveRetryCap() {
        return require(moveRetryCap, "moveRetryCap");
    }

    public static PerceptionReceiptShape perceptionReceipt() {
        return require(perceptionReceipt, "perceptionReceipt");
    }

    private static <T> T require(T port, String name) {
        if (port != null) return port;
        throw new IllegalStateException("GameplayCapabilityPorts." + name + " is not installed");
    }
}