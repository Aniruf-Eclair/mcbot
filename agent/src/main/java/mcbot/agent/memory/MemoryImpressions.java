package mcbot.agent.memory;

import static mcbot.agent.memory.constant.ImpressionContentKinds.KINDS;
import static mcbot.agent.memory.constant.ImpressionLimits.*;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.List;
import java.util.regex.Pattern;
import mcbot.agent.memory.domain.ActionSource;
import mcbot.agent.memory.domain.ChatSource;
import mcbot.agent.memory.domain.ImpressionProvenance;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.domain.ObservationInformationKey;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.UsageMode;
import mcbot.agent.storage.ChatFiles;

/** Validate and serialize {@link MemoryImpression} parallel to segment summaries. */
public final class MemoryImpressions {
    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();
    private static final Type LIST = new TypeToken<List<MemoryImpression>>() {}.getType();
    private static final Pattern ARCHIVE_ID = Pattern.compile("h_[0-9a-f]{64}");
    private static final Pattern UNSAFE_TEXT = Pattern.compile("[\\p{Cc}\\p{Cf}]");

    private MemoryImpressions() {}

    public static boolean valid(MemoryImpression impression) {
        if (impression == null || !safeId(impression.getImpressionId())) return false;
        if (impression.getContentKind() == null || !KINDS.contains(impression.getContentKind())) return false;
        if (impression.getKnowledgeAttr() == null || impression.getEvidenceAvailability() == null) return false;
        if (impression.getSources() == null || impression.getSources().isEmpty()
                || impression.getSources().size() > MAX_SOURCES) {
            return false;
        }
        if (!validText(impression.getText()) || !validOptional(impression.getRegion(), MAX_REGION_CHARS)
                || !validOptional(impression.getRetentionReason(), MAX_REASON_CHARS)) {
            return false;
        }
        if (impression.getStructured() != null) {
            for (var entry : impression.getStructured().entrySet()) {
                if (entry.getKey() == null || entry.getKey().isBlank() || entry.getKey().length() > 64) return false;
                if (entry.getValue() != null && entry.getValue().length() > 256) return false;
            }
        }
        if (!validProvenance(impression.getProvenance())) return false;
        for (MemorySource source : impression.getSources()) {
            if (!validSource(source)) return false;
        }
        if (!consistentEvidence(impression)) return false;
        if (impression.getUsageMode() != null
                && impression.getUsageMode() == UsageMode.FACT
                && !ImpressionUsageModes.mayPresentAsFact(
                        impression.getUsageMode(), impression.getEvidenceAvailability())) {
            return false;
        }
        return true;
    }

    public static String encode(MemoryImpression impression) {
        return GSON.toJson(impression);
    }

    public static MemoryImpression decode(String json) {
        try {
            return GSON.fromJson(json, MemoryImpression.class);
        } catch (JsonSyntaxException invalid) {
            return null;
        }
    }

    public static List<MemoryImpression> decodeIndex(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<MemoryImpression> rows = GSON.fromJson(json, LIST);
            return rows == null ? List.of() : List.copyOf(rows);
        } catch (JsonSyntaxException invalid) {
            return List.of();
        }
    }

    public static String encodeIndex(List<MemoryImpression> impressions) {
        return GSON.toJson(impressions);
    }

    public static boolean fitsStorage(String json) {
        return json != null && json.getBytes(UTF_8).length <= ChatFiles.MAX_BYTES;
    }

    private static boolean consistentEvidence(MemoryImpression impression) {
        EvidenceAvailability availability = impression.getEvidenceAvailability();
        if (availability == EvidenceAvailability.LOST && impression.getUsageMode() == UsageMode.FACT) return false;
        return true;
    }

    private static boolean validProvenance(ImpressionProvenance provenance) {
        if (provenance == null) return true;
        if (provenance.getArchiveId() != null && !ARCHIVE_ID.matcher(provenance.getArchiveId()).matches()) return false;
        if (provenance.getBoundary() != null && provenance.getBoundary().length() > 128) return false;
        if (provenance.getRevision() != null && provenance.getRevision() < 0) return false;
        if (provenance.getSessionGeneration() != null && provenance.getSessionGeneration() < 0) return false;
        return true;
    }

    private static boolean validSource(MemorySource source) {
        if (source == null || source.getKind() == null) return false;
        return switch (source.getKind()) {
            case CHAT -> source.getAction() == null && source.getObservation() == null && validChat(source.getChat());
            case ACTION -> source.getChat() == null && source.getObservation() == null && validAction(source.getAction());
            case OBSERVATION -> source.getChat() == null && source.getAction() == null && validObservation(source.getObservation());
        };
    }

    private static boolean validChat(ChatSource chat) {
        if (chat == null || !safeId(chat.getEventId())) return false;
        if (chat.getScopeArchiveId() != null && !chat.getScopeArchiveId().isBlank()
                && !ARCHIVE_ID.matcher(chat.getScopeArchiveId()).matches()) {
            return false;
        }
        return true;
    }

    private static boolean validAction(ActionSource action) {
        if (action == null || !safeId(action.getOutcomeEventId())) return false;
        return action.getSequence() != null && action.getSequence() >= 1;
    }

    private static boolean validObservation(ObservationSource observation) {
        if (observation == null || observation.getBindingGeneration() == null || observation.getBindingGeneration() < 0) {
            return false;
        }
        if (!safeId(observation.getSampleId())) return false;
        if (observation.getObservedAt() == null || observation.getObservedAt() < 0) return false;
        if (observation.getScopeArchiveId() != null && !observation.getScopeArchiveId().isBlank()
                && !ARCHIVE_ID.matcher(observation.getScopeArchiveId()).matches()) {
            return false;
        }
        if (observation.getSourceRef() != null && !observation.getSourceRef().isBlank()) {
            return observation.getSourceRef().length() <= 512;
        }
        ObservationInformationKey key = observation.getInformationKey();
        if (key == null || key.getIdentity() == null || key.getDimension() == null || key.getDimension().isBlank()) {
            return false;
        }
        return key.getDimension().length() <= 64
                && validOptional(key.getAttribute(), 64)
                && validOptional(key.getRole(), 64);
    }

    private static boolean safeId(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_ID_CHARS && !UNSAFE_TEXT.matcher(value).find();
    }

    private static boolean validText(String text) {
        return text != null && !text.isBlank() && text.length() <= MAX_TEXT_CHARS && !UNSAFE_TEXT.matcher(text).find();
    }

    private static boolean validOptional(String value, int max) {
        return value == null || value.isBlank() || (value.length() <= max && !UNSAFE_TEXT.matcher(value).find());
    }
}