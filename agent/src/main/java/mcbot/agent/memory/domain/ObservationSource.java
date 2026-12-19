package mcbot.agent.memory.domain;

import java.util.Map;
import lombok.Data;
import mcbot.common.basic.BasicParam;

/** World observation identity within a binding generation; does not imply retrievable sample bytes. */
@Data
public final class ObservationSource implements BasicParam {
    private final String scopeArchiveId;
    private final Long bindingGeneration;
    private final String sampleId;
    /** Legacy JSON; new cues use {@link #sourceRef} and leave this null. */
    private final ObservationInformationKey informationKey;
    private final Long observedAt;
    /** Opaque dedupe identity produced by integration; agent does not parse MC scope fields from it. */
    private final String sourceRef;
    /** Optional impression text; integration supplies world-neutral wording. */
    private final String memoryText;
    private final Map<String, String> memoryStructured;
    /** Optional impression region label (e.g. dimension name); not parsed for gameplay rules. */
    private final String memoryRegion;
    /** Impression {@link MemoryImpression#getContentKind()}; integration supplies for new opaque cues. */
    private final String memoryContentKind;
    /** Impression {@link MemoryImpression#getRetentionReason()}; integration supplies for new opaque cues. */
    private final String memoryRetentionReason;
}