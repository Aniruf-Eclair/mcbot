package mcbot.agent.catalog.enums;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Canonical agent LLM provider ids (aligned with backend / frontend). */
public enum AgentProvider {
    DS("ds"),
    CLAUDE("claude"),
    GOOGLE("google"),
    BAILIAN("bailian"),
    OPENAI("openai"),
    CODEX("codex");

    private static final List<AgentProvider> ORDER = List.of(values());

    private final String id;

    AgentProvider(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static List<AgentProvider> ordered() {
        return ORDER;
    }

    public static Optional<AgentProvider> fromId(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "deepseek" -> Optional.of(DS);
            case "qwen", "qw" -> Optional.of(BAILIAN);
            default -> ORDER.stream().filter(provider -> provider.id.equals(normalized)).findFirst();
        };
    }
}
