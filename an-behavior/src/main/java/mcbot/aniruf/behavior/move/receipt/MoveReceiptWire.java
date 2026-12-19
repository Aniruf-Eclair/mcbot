package mcbot.aniruf.behavior.move.receipt;

import java.util.HashSet;
import java.util.Set;
import mcbot.mcp.catalog.enums.ToolCapability;

/** MCP movement receipt vocabulary derived from {@link MoveReceiptVocabulary}. */
public final class MoveReceiptWire {
    public static final Set<String> OUTCOMES = wireCopy(MoveReceiptVocabulary.OUTCOMES);
    public static final Set<String> STAGES = wireCopy(MoveReceiptVocabulary.STAGES);
    public static final Set<String> STOP_REASONS = wireCopy(MoveReceiptVocabulary.STOP_REASONS);

    private MoveReceiptWire() {}

    public static boolean isMovement(ToolCapability capability) {
        return capability == ToolCapability.WALK || capability == ToolCapability.MOVE_TO;
    }

    public static boolean isWalk(ToolCapability capability) {
        return capability == ToolCapability.WALK;
    }

    public static boolean isMoveTo(ToolCapability capability) {
        return capability == ToolCapability.MOVE_TO;
    }

    private static Set<String> wireCopy(Set<String> canonical) {
        return Set.copyOf(new HashSet<>(canonical));
    }
}