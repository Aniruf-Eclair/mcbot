package mcbot.agent.integration.mcp;

import java.util.ArrayList;
import java.util.List;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.context.domain.StructuredObservationPack.ImageAttachment;
import mcbot.agent.context.domain.StructuredObservationPack.Observation;
import mcbot.agent.context.domain.StructuredObservationPack.PredictionSection;
import mcbot.agent.context.domain.StructuredObservationPack.SectionStatus;
import mcbot.agent.context.domain.StructuredObservationPack.ThreatRow;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.attention.information.domain.VisualSample;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Projects agent-integration evidence into the agent-neutral structured pack. */
public final class StructuredObservationPackBridge {
    private static final SectionStatus CHANGE_UNAVAILABLE =
            new SectionStatus("not_available", "no_aligned_continuous_samples");
    private static final SectionStatus NOT_SAMPLED = new SectionStatus("not_sampled", null);
    private static final StructuredObservationPack.SelfItemsSection SELF_NOT_SAMPLED =
            new StructuredObservationPack.SelfItemsSection("not_sampled", null, null, null, List.of());
    private static final PredictionSection PREDICTION_UNAVAILABLE =
            ObservationPredictionProjection.NO_HISTORY.structured();

    private StructuredObservationPackBridge() {}

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static StructuredObservationPack fromSnapshot(@InfoParam(ParamTag.EVIDENCE) ObservationFactProjection.Snapshot snapshot,
            @InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.STATUS) boolean structuredFirst,
            @InfoParam(ParamTag.STATUS) ImageAttachment image) {
        return fromSnapshot(snapshot, sample, structuredFirst, image, null, null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static StructuredObservationPack fromSnapshot(@InfoParam(ParamTag.EVIDENCE) ObservationFactProjection.Snapshot snapshot,
            @InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.STATUS) boolean structuredFirst,
            @InfoParam(ParamTag.STATUS) ImageAttachment image,
            @InfoParam(ParamTag.EVIDENCE) ObservationLoadoutProjection.Snapshot loadout) {
        return fromSnapshot(snapshot, sample, structuredFirst, image, loadout, null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static StructuredObservationPack fromSnapshot(@InfoParam(ParamTag.EVIDENCE) ObservationFactProjection.Snapshot snapshot,
            @InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.STATUS) boolean structuredFirst,
            @InfoParam(ParamTag.STATUS) ImageAttachment image,
            @InfoParam(ParamTag.EVIDENCE) ObservationLoadoutProjection.Snapshot loadout,
            @InfoParam(ParamTag.EVIDENCE) ObservationPredictionProjection.Snapshot prediction) {
        if (!worthDelivering(snapshot, sample, loadout, prediction)) return null;
        String delivery = structuredFirst ? StructuredObservationPack.DELIVERY_STRUCTURED_FIRST
                : StructuredObservationPack.DELIVERY_ORDINARY;
        var observation = snapshot == null ? headerFromSample(sample) : observationHeader(snapshot, sample);
        var threats = snapshot == null || snapshot.getRows() == null ? List.<ThreatRow>of() : threatRows(snapshot);
        var selfItems = loadout == null ? SELF_NOT_SAMPLED : loadout.structured();
        var forecast = prediction == null ? PREDICTION_UNAVAILABLE : prediction.structured();
        return new StructuredObservationPack(delivery, observation, threats, CHANGE_UNAVAILABLE, NOT_SAMPLED,
                selfItems, forecast, image);
    }

    /** Threat rows raise priority. A forecast, a sampled loadout, or a real frame clock is enough to send. */
    private static boolean worthDelivering(ObservationFactProjection.Snapshot snapshot, VisualSample sample,
            ObservationLoadoutProjection.Snapshot loadout, ObservationPredictionProjection.Snapshot prediction) {
        if (snapshot != null && snapshot.getRows() != null && !snapshot.getRows().isEmpty()) return true;
        if (hasForecast(prediction)) return true;
        if (loadoutSaysSomething(loadout)) return true;
        return hasRealTick(snapshot, sample);
    }

    private static boolean hasForecast(ObservationPredictionProjection.Snapshot prediction) {
        if (prediction == null || prediction.structured() == null || prediction.structured().getSubjects() == null) {
            return false;
        }
        return !prediction.structured().getSubjects().isEmpty();
    }

    /** {@code not_sampled} is the absence of a loadout, not a fact to deliver by itself. */
    private static boolean loadoutSaysSomething(ObservationLoadoutProjection.Snapshot loadout) {
        if (loadout == null || loadout.structured() == null || loadout.structured().getStatus() == null) return false;
        String status = loadout.structured().getStatus();
        return !status.isBlank() && !"not_sampled".equals(status);
    }

    private static boolean hasRealTick(ObservationFactProjection.Snapshot snapshot, VisualSample sample) {
        if (sample != null && sample.getTick() != null) return true;
        if (snapshot == null) return false;
        return snapshot.getObservationTick() != null || snapshot.getRenderClientWorldTick() != null
                || snapshot.getServerSequenceTick() != null || snapshot.getIntentServerWorldTick() != null;
    }

    private static Observation headerFromSample(VisualSample sample) {
        if (sample == null || sample.getTick() == null) return null;
        return new Observation(sample.getTick() + "-512x288", null, null, sample.getTick(), null, null, null, null,
                null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static StructuredObservationPack fromPassiveSnapshot(
            @InfoParam(ParamTag.EVIDENCE) ObservationFactProjection.Snapshot snapshot,
            @InfoParam(ParamTag.STATUS) boolean structuredFirst) {
        return fromSnapshot(snapshot, null, structuredFirst, notAttached(null));
    }

    private static Observation observationHeader(ObservationFactProjection.Snapshot snapshot, VisualSample sample) {
        String key = observationKey(snapshot, sample);
        Long renderClientTick = snapshot.getRenderClientWorldTick();
        if (sample != null && sample.getTick() != null) renderClientTick = sample.getTick();
        return new Observation(key, snapshot.getDimension(), snapshot.getServerSequenceTick(), renderClientTick,
                snapshot.getIntentServerWorldTick(), snapshot.getEyeWorldXyz(), snapshot.getYawDeg(),
                snapshot.getPitchDeg(), snapshot.getViewUnitWorldXyz());
    }

    private static String observationKey(ObservationFactProjection.Snapshot snapshot, VisualSample sample) {
        if (sample != null && sample.getTick() != null) return sample.getTick() + "-512x288";
        if (snapshot.getRenderClientWorldTick() != null) {
            return snapshot.getRenderClientWorldTick() + "-observation";
        }
        return snapshot.getObservationTick() == null ? null : snapshot.getObservationTick() + "-observation";
    }

    private static List<ThreatRow> threatRows(ObservationFactProjection.Snapshot snapshot) {
        var rows = new ArrayList<ThreatRow>();
        for (var row : snapshot.getRows()) {
            rows.add(new ThreatRow(row.getImageId(), modeName(row.getMode()), row.getRisk(), row.getDistanceBlocks(),
                    row.getDeltaFromEyeWorld(), row.getRenderVelocityWorldBlocksPerClientTick(),
                    row.getVelocitySampleClientTick(), row.getVelocityQuality(), row.getReferenceId(), row.getTypeKey(),
                    row.getSourceTick(), row.getIntentServerTick(), row.getServerIntentThreat()));
        }
        return List.copyOf(rows);
    }

    private static String modeName(ThreatObservationMode mode) {
        return mode == null ? null : mode.name();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public static ImageAttachment notAttached(@InfoParam(ParamTag.REFERENCE) String observationKey) {
        return new ImageAttachment("not_attached", null, observationKey);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public static ImageAttachment attachedReference(@InfoParam(ParamTag.REFERENCE) String observationKey) {
        return new ImageAttachment("attached", "reference_only", observationKey);
    }
}