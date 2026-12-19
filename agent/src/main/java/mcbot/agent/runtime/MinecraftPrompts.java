package mcbot.agent.runtime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.runtime.enums.PublicChatParseIssue;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.exception.AgentException;
import mcbot.agent.tool.ToolCatalog;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;

/** Minecraft system prompts assembled from separate classpath Markdown resources. */
public final class MinecraftPrompts {

    private static final PromptMarkdown ROLE = new PromptMarkdown("role");
    private static final PromptMarkdown SYSTEM = new PromptMarkdown("system", "output");
    private static final PromptMarkdown DEV = new PromptMarkdown("dev");
    private static final PromptMarkdown PUBLIC_CHAT = new PromptMarkdown("public-chat",
            "speech_examples", "no_tools", "with_tools", "skills", "observe", "no_observe",
            "command_allowed", "command_denied", "no_scripts", "no_command_scripts",
            "lua_enabled", "model_lua", "environment", "environment_answer_only",
            "answer_only", "continuation", "continuation_ungrounded_claim",
            "continuation_draft_reply",
            "image_available", "image_unavailable", "image_not_attached", "correction");
    private static final PromptMarkdown SUMMARY = new PromptMarkdown("summary");
    private static PublicChatRejectionCatalog publicChatRejectionCatalog;

    private MinecraftPrompts() {}

    private record PublicChatRejectionCatalog(String draftBody, Map<String, String> reasonSentences) {}

    static PublicChatRejectionCatalog parsePublicChatRejectionCatalog(String block) {
        var sentences = new LinkedHashMap<String, String>();
        var body = new StringBuilder();
        boolean catalog = false;
        for (String line : block.strip().split("\n", -1)) {
            int colon = line.indexOf(": ");
            if (colon > 0) {
                String key = line.substring(0, colon);
                if (key.matches("[A-Za-z][A-Za-z0-9_]*")) {
                    catalog = true;
                    sentences.put(key, line.substring(colon + 2));
                    continue;
                }
            }
            if (!catalog) {
                if (body.length() > 0) body.append('\n');
                body.append(line);
            }
        }
        if (sentences.isEmpty()) {
            throw AgentException.invalidArgument("Missing public chat rejection catalog");
        }
        return new PublicChatRejectionCatalog(body.toString().strip(), Map.copyOf(sentences));
    }

    private static PublicChatRejectionCatalog publicChatRejectionCatalog() {
        if (publicChatRejectionCatalog == null) {
            publicChatRejectionCatalog = parsePublicChatRejectionCatalog(
                    PUBLIC_CHAT.blocks().get("continuation_draft_reply"));
        }
        return publicChatRejectionCatalog;
    }

    static String publicChatRejectionReasonKey(
            PublicChatReplyFormat format,
            PublicChatParseIssue parseIssue,
            boolean rawStartsWithLt,
            boolean hasInternalOutput) {
        if (format == PublicChatReplyFormat.EMPTY) return "empty";
        if (format == PublicChatReplyFormat.BLOCKED) {
            return hasInternalOutput || rawStartsWithLt ? "blocked_tagged" : "blocked_plain";
        }
        if (format == PublicChatReplyFormat.MALFORMED && parseIssue != null) return parseIssue.name();
        return "malformed";
    }

    static String publicChatRejectionReasonSentence(String key) {
        var catalog = publicChatRejectionCatalog();
        return catalog.reasonSentences().getOrDefault(key, catalog.reasonSentences().get("malformed"));
    }

    private static ToolCapability promptCapability(ToolDefinition tool) {
        if (tool == null) return ToolCapability.NONE;
        return tool.getCapability() != ToolCapability.NONE ? tool.getCapability()
                : PublicActions.storedToolCapability(tool.getName());
    }

    static boolean hasObservation(List<ToolDefinition> tools) {
        return tools.stream().anyMatch(tool -> ToolCatalog.isPerception(promptCapability(tool)));
    }

    static String publicChatPrompt(List<ToolDefinition> tools, boolean luaEnabled) {
        return publicChatPrompt(tools, luaEnabled, false);
    }

    static String publicChatPrompt(List<ToolDefinition> tools, boolean luaEnabled, boolean imageChannel) {
        var blocks = PUBLIC_CHAT.blocks();
        boolean canObserve = hasObservation(tools);
        String access = blocks.get("speech_examples") + "\n" + blocks.get(tools.isEmpty() ? "no_tools" : "with_tools")
                + "\n" + blocks.get(canObserve ? "observe" : "no_observe")
                + "\n" + imagePrompt(imageChannel && canObserve);
        if (tools.stream().anyMatch(tool -> QuerySkills.READER.equals(tool.getName()))) {
            access += "\n" + blocks.get("skills");
        }
        if (tools.stream().anyMatch(tool -> tool.getContributionGroup() == Group.LUA)) {
            access += "\n" + blocks.get("model_lua");
        }
        boolean canRunCommand = tools.stream().anyMatch(tool -> ToolCatalog.isCommand(promptCapability(tool)));
        String commands = blocks.get(canRunCommand ? "command_allowed" : "command_denied");
        if (canRunCommand) {
            commands = replace(commands, "{{script_rule}}", blocks.get(luaEnabled ? "no_command_scripts" : "no_scripts"));
        }
        return publicChatPrompt(access, commands, luaEnabled);
    }

    static String environmentPrompt(List<ToolDefinition> tools, boolean luaEnabled, boolean imageChannel) {
        var blocks = PUBLIC_CHAT.blocks();
        boolean canObserve = hasObservation(tools);
        String access = blocks.get("speech_examples") + "\n" + blocks.get(tools.isEmpty() ? "no_tools" : "with_tools")
                + "\n" + blocks.get(canObserve ? "observe" : "no_observe")
                + "\n" + imagePrompt(imageChannel && canObserve);
        if (tools.stream().anyMatch(tool -> QuerySkills.READER.equals(tool.getName()))) {
            access += "\n" + blocks.get("skills");
        }
        if (tools.stream().anyMatch(tool -> tool.getContributionGroup() == Group.LUA)) {
            access += "\n" + blocks.get("model_lua");
        }
        boolean canRunCommand = tools.stream().anyMatch(tool -> ToolCatalog.isCommand(promptCapability(tool)));
        String commands = blocks.get(canRunCommand ? "command_allowed" : "command_denied");
        if (canRunCommand) {
            commands = replace(commands, "{{script_rule}}", blocks.get(luaEnabled ? "no_command_scripts" : "no_scripts"));
        }
        return environmentPrompt(access, commands, luaEnabled);
    }

    static String environmentAnswerPrompt(boolean imageChannel) {
        var blocks = PUBLIC_CHAT.blocks();
        return environmentPrompt(blocks.get("environment_answer_only") + "\n" + imagePrompt(imageChannel),
                blocks.get("command_denied"), false);
    }

    static String environmentCorrection(boolean imageChannel, String reasonKey) {
        return environmentAnswerPrompt(imageChannel) + PUBLIC_CHAT.blocks().get("correction").strip() + "\n打回原因: "
                + publicChatRejectionReasonSentence(reasonKey) + "\n";
    }

    private static String environmentPrompt(String access, String commands, boolean luaEnabled) {
        var blocks = PUBLIC_CHAT.blocks();
        String chat = replace(blocks.get("environment"), "{{tool_access}}", access);
        chat = replace(chat, "{{command_access}}", commands);
        if (luaEnabled) {
            chat += "\n" + replace(blocks.get("lua_enabled"), "{{max_scripts}}", Integer.toString(QueryLimits.MAX_PUBLIC_SCRIPTS));
        }
        return ROLE.text().strip() + "\n\n" + systemOutputSection() + "\n\n" + chat + "\n";
    }

    static String publicChatAnswerPrompt() {
        return publicChatAnswerPrompt(false);
    }

    static String publicChatAnswerPrompt(boolean imageChannel) {
        var blocks = PUBLIC_CHAT.blocks();
        return publicChatPrompt(blocks.get("answer_only") + "\n" + imagePrompt(imageChannel),
                blocks.get("command_denied"), false);
    }

    static String publicChatCorrection(boolean imageChannel) {
        return publicChatCorrection(imageChannel, "malformed");
    }

    static String publicChatCorrection(boolean imageChannel, String reasonKey) {
        return publicChatAnswerPrompt(imageChannel) + PUBLIC_CHAT.blocks().get("correction").strip() + "\n打回原因: "
                + publicChatRejectionReasonSentence(reasonKey) + "\n";
    }

    static String withoutImage(String system) {
        var blocks = PUBLIC_CHAT.blocks();
        return system.replace(blocks.get("image_available"), blocks.get("image_not_attached"));
    }

    private static String imagePrompt(boolean imageChannel) {
        return PUBLIC_CHAT.blocks().get(imageChannel ? "image_available" : "image_unavailable");
    }

    static String publicChatContinuation(String system) {
        return system + "\n" + PUBLIC_CHAT.blocks().get("continuation") + "\n";
    }

    static String publicChatUngroundedClaimContinuation(String system) {
        return system + "\n" + PUBLIC_CHAT.blocks().get("continuation_ungrounded_claim") + "\n";
    }

    static String publicChatDraftReplyContinuation(String system, String reasonKey) {
        var catalog = publicChatRejectionCatalog();
        return system + "\n" + catalog.draftBody() + "\n打回原因: "
                + publicChatRejectionReasonSentence(reasonKey) + "\n";
    }

    private static String publicChatPrompt(String access, String commands, boolean luaEnabled) {
        var blocks = PUBLIC_CHAT.blocks();
        String chat = replace(blocks.get("text"), "{{tool_access}}", access);
        chat = replace(chat, "{{command_access}}", commands);
        if (luaEnabled) {
            chat += "\n" + replace(blocks.get("lua_enabled"), "{{max_scripts}}", Integer.toString(QueryLimits.MAX_PUBLIC_SCRIPTS));
        }
        return ROLE.text().strip() + "\n\n" + systemOutputSection() + "\n\n" + chat + "\n";
    }

    private static String systemOutputSection() {
        return replace(SYSTEM.blocks().get("output"), "{{max_messages}}",
                Integer.toString(QueryLimits.MAX_PUBLIC_MESSAGES));
    }

    private static String systemRulesSection() {
        var blocks = SYSTEM.blocks();
        return blocks.get("text") + "\n\n" + systemOutputSection();
    }

    static String publicSummaryPrompt(int maxTokens) {
        return replace(SUMMARY.text(), "{{max_tokens}}", Integer.toString(maxTokens)) + "\n";
    }

    private static String replace(String text, String marker, String value) {
        if (!text.contains(marker)) {
            throw AgentException.invalidArgument("Missing prompt placeholder " + marker);
        }
        return text.replace(marker, value);
    }

    public static String minecraftSystemPrompt(AgentCatalogDocument catalog, String rolePromptOverride) {
        boolean devPrompt = catalog != null && catalog.isMinecraftDevPrompt();
        return minecraftSystemPrompt(devPrompt, rolePromptOverride);
    }

    public static String minecraftSystemPrompt(boolean devPrompt, String rolePromptOverride) {
        String override = rolePromptOverride == null ? "" : rolePromptOverride.trim();
        String role = override.isEmpty() ? ROLE.text().trim() : override;
        String system = role + "\n\n" + systemRulesSection();
        return devPrompt ? system + "\n\n" + DEV.text().trim() : system;
    }
}
