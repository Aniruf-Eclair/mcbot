package mcbot.agent.runtime;

/** Internal rollback levels for vision delivery; default keeps tickets 1–5 behavior. */
public enum ObservationDeliveryRollback {
    /** Structured facts plus optional authorized images. */
    NONE,
    /** Structured facts and high-threat zero-wait; no image attachments. */
    ORDINARY_IMAGES,
    /** Legacy plain tool receipts without structured wire augmentation. */
    FULL;

    public boolean structuredWireEnabled() {
        return this != FULL;
    }

    public boolean perceptionReservePlaceholder() {
        return this != FULL;
    }

    public boolean observationImagesEnabled() {
        return this == NONE;
    }
}