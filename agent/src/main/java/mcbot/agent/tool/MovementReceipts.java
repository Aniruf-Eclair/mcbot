package mcbot.agent.tool;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import mcbot.agent.tool.domain.MovementFacts;
import mcbot.agent.tool.domain.MovementReceipt;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.common.spatial.Vec3d;
import mcbot.agent.tool.port.GameplayCapabilityPorts;
import mcbot.mcp.catalog.enums.ToolCapability;

/** Movement wire vocabulary shared by live receipt validation and the public chat save codec. */
public final class MovementReceipts {
    private static final Gson JSON = new GsonBuilder().setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create();
    private static final Set<String> SUMMARY_FIELDS = Set.of("success", "outcome", "stage", "started",
            "actual_displacement", "requested_distance", "forward_progress", "stop_reason", "horizontal_contact",
            "remaining_distance");
    private static final Set<String> POSITION_FIELDS = Set.of("origin", "final_feet", "selected_target",
            "previous_target", "original_target");
    private static final double MAX_MAGNITUDE = 100_000_000;
    private static final int MAX_NUMBER_CHARS = 32;
    private static final double DISTANCE_PRECISION = 1000;
    private static volatile String moveToReservation;
    private static volatile String walkReservation;

    private MovementReceipts() {}

    public static String reservation(ToolCapability capability) {
        return ToolCatalog.isWalk(capability) ? walkReservation() : moveToReservation();
    }

    private static String moveToReservation() {
        String cached = moveToReservation;
        if (cached != null) return cached;
        synchronized (MovementReceipts.class) {
            if (moveToReservation == null) moveToReservation = reservation(false);
            return moveToReservation;
        }
    }

    private static String walkReservation() {
        String cached = walkReservation;
        if (cached != null) return cached;
        synchronized (MovementReceipts.class) {
            if (walkReservation == null) walkReservation = reservation(true);
            return walkReservation;
        }
    }

    private static String reservation(boolean walk) {
        var semantics = GameplayCapabilityPorts.actionReceiptSemantics();
        String outcome = longest(semantics.movementOutcomes());
        String reason = longest(semantics.movementStopReasons());
        var facts = new MovementFacts(false, outcome, longest(semantics.movementStages()), false, 99_999_999.999,
                99_999_999.999, -99_999_999.999,
                reason.length() >= outcome.length() ? reason : outcome, true, walk ? null : 0.0);
        var template = new MovementReceipt(facts, Vec3d.ZERO, Vec3d.ZERO,
                walk ? null : Vec3d.ZERO, walk ? null : Vec3d.ZERO, walk ? null : Vec3d.ZERO);
        // Keep full precision for coordinates and the measured distance to the original target.
        int preciseNumbers = walk ? 2 * 3 : 5 * 3 + 1;
        return project(template) + " ".repeat(preciseNumbers * (MAX_NUMBER_CHARS - "0.0".length()));
    }

    public static String projectSummary(MovementFacts facts) {
        return JSON.toJson(facts);
    }

    public static String project(MovementReceipt receipt) {
        JsonObject result = JSON.toJsonTree(receipt.getFacts()).getAsJsonObject();
        position(result, "origin", receipt.getOrigin());
        position(result, "final_feet", receipt.getFinalFeet());
        position(result, "selected_target", receipt.getSelectedTarget());
        position(result, "previous_target", receipt.getPreviousTarget());
        position(result, "original_target", receipt.getOriginalTarget());
        return JSON.toJson(result);
    }

    private static void position(JsonObject output, String field, Vec3d point) {
        if (point != null) output.add(field, JSON.toJsonTree(point));
    }

    public static MovementReceipt read(ToolCapability capability, String text) {
        return read(capability, text, false);
    }

    public static MovementFacts readSummary(ToolCapability capability, String text) {
        var receipt = read(capability, text, true);
        return receipt == null ? null : receipt.getFacts();
    }

    private static MovementReceipt read(ToolCapability capability,
            String text, boolean saved) {
        if (!ToolCatalog.isMovement(capability) || text == null) return null;
        try (var input = new JsonReader(new StringReader(text))) {
            input.beginObject();
            var keys = new HashSet<String>();
            Boolean success = null, started = null, contact = null;
            String outcome = null, stage = null, stopReason = null;
            Double actual = null, requested = null, progress = null, remaining = null;
            Vec3d origin = null, finalFeet = null, selected = null, previous = null, original = null;
            while (input.hasNext()) {
                String key = input.nextName();
                if (!keys.add(key)) return null;
                if (!SUMMARY_FIELDS.contains(key) && !POSITION_FIELDS.contains(key)) {
                    if (saved) return null;
                    input.skipValue();
                    continue;
                }
                if (saved && POSITION_FIELDS.contains(key)) return null;
                switch (key) {
                    case "success" -> success = input.nextBoolean();
                    case "outcome" -> outcome = string(input);
                    case "stage" -> stage = string(input);
                    case "started" -> started = input.nextBoolean();
                    case "actual_displacement" -> actual = distance(input, false);
                    case "requested_distance" -> requested = distance(input, false);
                    case "forward_progress" -> progress = distance(input, true);
                    case "remaining_distance" -> remaining = number(input);
                    case "stop_reason" -> stopReason = input.peek() == JsonToken.NULL ? absent(input) : string(input);
                    case "horizontal_contact" -> contact = input.nextBoolean();
                    case "origin" -> origin = position(input);
                    case "final_feet" -> finalFeet = position(input);
                    case "selected_target" -> selected = position(input);
                    case "previous_target" -> previous = position(input);
                    case "original_target" -> {
                        original = position(input);
                        if (original == null) return null;
                    }
                    default -> throw new IllegalStateException("Unrecognized movement field");
                }
            }
            input.endObject();
            if (input.peek() != JsonToken.END_DOCUMENT || success == null || started == null) return null;
            var facts = new MovementFacts(success, outcome, stage, started, actual, requested, progress, stopReason,
                    contact, remaining);
            if (!valid(capability, facts) || (origin == null) != (finalFeet == null)
                    || ToolCatalog.isWalk(capability) && (selected != null || previous != null)
                    || ToolCatalog.isMoveTo(capability) && progress != null && requested == null
                    || previous != null && (selected == null || previous.equals(selected))) return null;
            // Saved summaries deliberately omit world positions. A live partial trip needs the whole observation.
            if (!saved && (remaining == null) != (original == null)) return null;
            if (original != null && (origin == null || selected != null || origin.equals(finalFeet)
                    || original.equals(finalFeet) || original.equals(origin))) return null;
            return new MovementReceipt(facts, origin, finalFeet, selected, previous, original);
        } catch (IOException | IllegalStateException | NumberFormatException malformed) {
            return null;
        }
    }

    public static boolean valid(ToolCapability capability, MovementFacts facts) {
        return ToolCatalog.isMovement(capability)
                && GameplayCapabilityPorts.actionReceiptSemantics().validMovement(capability, facts);
    }

    public static PublicToolIssue issue(MovementFacts facts) {
        return GameplayCapabilityPorts.actionReceiptSemantics().movementIssue(facts);
    }

    private static Double distance(JsonReader input, boolean signed) throws IOException {
        if (input.peek() == JsonToken.NULL) {
            input.nextNull();
            return null;
        }
        double value = number(input);
        if (!signed && value < 0) throw new NumberFormatException("Invalid movement distance");
        return Math.round(value * DISTANCE_PRECISION) / DISTANCE_PRECISION;
    }

    private static Vec3d position(JsonReader input) throws IOException {
        if (input.peek() == JsonToken.NULL) {
            input.nextNull();
            return null;
        }
        input.beginObject();
        double[] coordinates = {Double.NaN, Double.NaN, Double.NaN};
        while (input.hasNext()) {
            int axis = switch (input.nextName()) {
                case "x" -> 0;
                case "y" -> 1;
                case "z" -> 2;
                default -> throw new IllegalStateException("Unrecognized position axis");
            };
            if (!Double.isNaN(coordinates[axis])) throw new IllegalStateException("Duplicate movement position axis");
            double value = number(input);
            // Signed zero denotes the same point, including in the landing replacement check.
            coordinates[axis] = value == 0 ? 0 : value;
        }
        input.endObject();
        for (double coordinate : coordinates) {
            if (Double.isNaN(coordinate)) throw new IllegalStateException("Incomplete movement position");
        }
        return new Vec3d(coordinates[0], coordinates[1], coordinates[2]);
    }

    private static double number(JsonReader input) throws IOException {
        if (input.peek() != JsonToken.NUMBER) throw new IllegalStateException("Movement evidence must be numeric");
        String number = input.nextString();
        if (number.length() > MAX_NUMBER_CHARS) throw new NumberFormatException("Movement evidence exceeds numeric precision");
        double value = Double.parseDouble(number);
        if (!bounded(value)) throw new NumberFormatException("Invalid movement evidence magnitude");
        return value;
    }

    private static boolean bounded(double value) {
        return Double.isFinite(value) && Math.abs(value) <= MAX_MAGNITUDE;
    }

    private static String absent(JsonReader input) throws IOException {
        input.nextNull();
        return null;
    }

    private static String string(JsonReader input) throws IOException {
        if (input.peek() != JsonToken.STRING) throw new IllegalStateException("Movement code must be a string");
        return input.nextString();
    }

    private static String longest(Set<String> codes) {
        return codes.stream().max(Comparator.comparingInt(String::length)).orElseThrow();
    }
}
