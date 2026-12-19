package mcbot.agent.memory.enums;

/** Whether original evidence E can still be read after the impression leaves the active window. */
public enum EvidenceAvailability {
    RETRIEVABLE,
    IDENTITY_ONLY,
    LOST
}