package mcbot.agent.context.domain;

import java.util.List;
import lombok.Data;
import mcbot.agent.context.ConversationWindow;
import mcbot.mcp.wire.ModJson;

/** Provider-neutral structured observation facts; filled by agent-integration, stored and budgeted in agent. */
@Data
public final class StructuredObservationPack {
    public static final String DELIVERY_STRUCTURED_FIRST = "structured_first";
    public static final String DELIVERY_ORDINARY = "ordinary";
    /** Conservative reservation for perception tool batches before facts are known. */
    public static final int RESERVE_TOKENS = 768;

    private final String delivery;
    private final Observation observation;
    private final List<ThreatRow> threats;
    private final SectionStatus change;
    private final SectionStatus task;
    private final SelfItemsSection selfItems;
    private final PredictionSection prediction;
    private final ImageAttachment image;

    public boolean structuredFirst() {
        return DELIVERY_STRUCTURED_FIRST.equals(delivery);
    }

    /** Existence is any delivered fact. Threat rows change priority and budget, not whether the pack is present. */
    public boolean isEmpty() {
        if (threats != null && !threats.isEmpty()) return false;
        if (prediction != null && prediction.getSubjects() != null && !prediction.getSubjects().isEmpty()) return false;
        if (selfItems != null && selfItems.getStatus() != null && !selfItems.getStatus().isBlank()
                && !"not_sampled".equals(selfItems.getStatus())) return false;
        if (observation == null) return true;
        return observation.getRenderClientWorldTick() == null && observation.getServerSequenceTick() == null
                && observation.getIntentServerWorldTick() == null;
    }

    public int estimateTokens() {
        return ConversationWindow.estimateTokens(toJson());
    }

    public String toJson() {
        return ModJson.stringify(this);
    }

    public static String reservationPlaceholder() {
        return new StructuredObservationPack(DELIVERY_STRUCTURED_FIRST, null, List.of(), null, null, null, null, null)
                .toJson();
    }

    @Data
    public static final class Observation {
        private final String key;
        private final String dimension;
        private final Long serverSequenceTick;
        private final Long renderClientWorldTick;
        private final Long intentServerWorldTick;
        private final List<Double> eyeWorldXyz;
        private final Double yawDeg;
        private final Double pitchDeg;
        private final List<Double> viewUnitWorldXyz;
    }

    @Data
    public static final class ThreatRow {
        private final Integer imageId;
        private final String mode;
        private final Integer riskScore;
        private final Double distanceBlocks;
        private final List<Double> deltaFromEyeWorld;
        private final List<Double> renderVelocityWorldBlocksPerClientTick;
        private final Long velocitySampleClientTick;
        private final String velocityQuality;
        private final String referenceId;
        private final String typeKey;
        private final Long sourceTick;
        private final Long intentServerTick;
        private final Boolean serverIntentThreat;
    }

    @Data
    public static final class SectionStatus {
        private final String status;
        private final String reason;
    }

    @Data
    public static final class SelfItemsSection {
        private final String status;
        private final String reason;
        private final Long sampleTick;
        private final Integer selectedHotbarSlot;
        private final List<ItemFact> items;
    }

    @Data
    public static final class ItemFact {
        private final Integer slot;
        private final String itemId;
        private final Integer count;
        private final String displayName;
        /** {@code unknown} for generic potion ids without specific effect evidence. */
        private final String effect;
    }

    @Data
    public static final class PredictionSection {
        /** Set when no sight history exists for any subject; per-subject reasons live on {@link #subjects}. */
        private final String status;
        private final String reason;
        private final List<SubjectForecast> subjects;
    }

    /** Motion forecast for one observed subject; correlation matches threat rows (reference or type+image). */
    @Data
    public static final class SubjectForecast {
        private final String referenceId;
        private final String typeKey;
        private final Integer imageId;
        private final List<Double> measuredPositionWorld;
        private final List<Double> measuredVelocityWorldBlocksPerClientTick;
        private final String status;
        private final String reason;
        private final Integer horizonTicks;
        private final List<Long> sourceClientTicks;
        private final Long sourceWorldTickFrom;
        private final Long sourceWorldTickTo;
        private final Long expiryWorldTick;
        private final String confidenceBasis;
        private final String verification;
        private final List<Double> displacementWorld;
    }

    @Data
    public static final class ImageAttachment {
        private final String status;
        private final String role;
        private final String observationKey;
    }
}