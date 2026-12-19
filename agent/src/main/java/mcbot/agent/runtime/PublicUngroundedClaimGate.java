package mcbot.agent.runtime;

import java.util.List;
import java.util.regex.Pattern;
import mcbot.mcp.catalog.domain.ToolDefinition;

/**
 * Detects speech that asserts an external action is underway, imminent, or complete when this round
 * recorded no tool calls. Morphology only — not a domain verb list.
 */
final class PublicUngroundedClaimGate {

    private static final Pattern IMMINENT = Pattern.compile("(我)?这就");
    private static final Pattern ZHENG_PROGRESSIVE =
            Pattern.compile("正(?!在)(?!还)(?!常)(?!好)(?!如)[\\u4e00-\\u9fff]{1,14}");
    private static final Pattern STAGED_ACTION = Pattern.compile("先(?!是|前|后|入|关|点|例|提|说|讲|生|行|导|决|须|需|去商量|不说)");

    private PublicUngroundedClaimGate() {}

    static boolean toolsOffered(List<ToolDefinition> tools) {
        if (tools == null || tools.isEmpty()) return false;
        for (ToolDefinition tool : tools) {
            if (tool != null) return true;
        }
        return false;
    }

    static boolean blocksZeroToolTurn(boolean toolCallsThisTurn, boolean toolsOffered, String speech) {
        if (toolCallsThisTurn || !toolsOffered) return false;
        return isUngroundedActionClaim(speech);
    }

    static boolean isUngroundedActionClaim(String speech) {
        if (speech == null) return false;
        String text = speech.strip();
        if (text.isEmpty()) return false;
        if (!hasActionClaimMorphology(text)) return false;
        if (isExemptClaim(text)) return false;
        return true;
    }

    private static boolean hasActionClaimMorphology(String text) {
        if (text.contains("来了来了")) return true;
        if (text.contains("正在")) return true;
        if (text.contains("已经") || text.contains("我已")) return true;
        if (IMMINENT.matcher(text).find()) return true;
        if (ZHENG_PROGRESSIVE.matcher(text).find()) return true;
        if (STAGED_ACTION.matcher(text).find()) return true;
        return false;
    }

    private static boolean isExemptClaim(String text) {
        if (text.endsWith("？") || text.endsWith("?")) return true;
        if (text.contains("喊一声") || text.contains("你说一声") || text.contains("叫我一声")) return true;
        if (text.contains("刚才想") && (text.contains("结果我") || text.contains("结果还在"))) return true;
        return false;
    }
}