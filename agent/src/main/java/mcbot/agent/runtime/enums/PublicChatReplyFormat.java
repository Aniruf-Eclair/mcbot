package mcbot.agent.runtime.enums;

/** Safe to log even when the final model content cannot be published. */
public enum PublicChatReplyFormat {
    TAGGED,
    PLAIN,
    SILENCE,
    EMPTY,
    INVALID_RECEIPT,
    MALFORMED,
    BLOCKED
}
