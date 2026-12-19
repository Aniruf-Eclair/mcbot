package mcbot.agent.memory.enums;

/** Origin of a unified recall pool element (M3.1). Word-graph paths are out of MVP scope. */
public enum RecallSource {
    CHAT_SEGMENT_ITEM,
    CHAT_RAW_EXCERPT,
    CHAT_ACTION_OUTCOME,
    IMPRESSION_CHAT_QUOTE,
    IMPRESSION_OBSERVATION,
    IMPRESSION_ACTION
}