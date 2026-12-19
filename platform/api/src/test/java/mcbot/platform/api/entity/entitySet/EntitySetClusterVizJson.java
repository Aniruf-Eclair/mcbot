package mcbot.platform.api.entity.entitySet;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.domain.EntitySet;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;

/** Writes clustering viz JSON under {@code mod/tools/entity-set-cluster-viz/output/}. */
final class EntitySetClusterVizJson {
    private EntitySetClusterVizJson() {}

    static Path outputDir() throws IOException {
        Path cwd = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path[] candidates = {
            cwd.resolve("../../../mod/tools/entity-set-cluster-viz/output"),
            cwd.resolve("../../tools/entity-set-cluster-viz/output"),
            cwd.resolve("mod/tools/entity-set-cluster-viz/output"),
        };
        for (Path candidate : candidates) {
            Path normalized = candidate.normalize();
            Path parent = normalized.getParent();
            if (parent != null && (Files.isDirectory(parent) || Files.isDirectory(normalized))) {
                Files.createDirectories(normalized);
                return normalized;
            }
        }
        Path fallback = cwd.resolve("build/entity-set-cluster-viz");
        Files.createDirectories(fallback);
        return fallback;
    }

    static void writeScenario(String name, List<EntitySnapshot> snapshots, EntitySetPartitionResult result)
            throws IOException {
        Path out = outputDir().resolve(name + ".json");
        Files.writeString(out, toScenarioJson(name, snapshots, result), StandardCharsets.UTF_8);
    }

    static void writeTrackerScenario(String name, List<TickFrame> frames) throws IOException {
        var sb = new StringBuilder(8192);
        sb.append("{\n  \"scenario\": ").append(q(name)).append(",\n  \"ticks\": [\n");
        for (int i = 0; i < frames.size(); i++) {
            if (i > 0) sb.append(",\n");
            TickFrame frame = frames.get(i);
            String inner = toScenarioJson("tick-" + frame.tick(), frame.snapshots(), frame.result());
            int start = inner.indexOf('{');
            String body = inner.substring(start + 1, inner.lastIndexOf('}')).trim();
            sb.append("    {\"tick\": ")
                    .append(frame.tick())
                    .append(", ")
                    .append(body)
                    .append("}");
        }
        sb.append("\n  ]\n}\n");
        Files.writeString(outputDir().resolve(name + ".json"), sb.toString(), StandardCharsets.UTF_8);
    }

    record TickFrame(int tick, List<EntitySnapshot> snapshots, EntitySetPartitionResult result) {}

    static String toScenarioJson(String name, List<EntitySnapshot> snapshots, EntitySetPartitionResult result) {
        Map<UUID, Integer> uuidToSet = new HashMap<>();
        for (EntitySet set : result.getSets())
            for (EntityRef member : set.members()) uuidToSet.put(member.uuid(), set.index());

        var sb = new StringBuilder(4096);
        sb.append("{\n  \"scenario\": ").append(q(name)).append(",\n");
        sb.append("  \"memberCount\": ").append(result.getMemberCount()).append(",\n");
        sb.append("  \"setCount\": ").append(result.getSets().size()).append(",\n");
        sb.append("  \"entities\": [\n");
        for (int i = 0; i < snapshots.size(); i++) {
            var s = snapshots.get(i);
            var p = s.placement().position();
            Integer setIndex = uuidToSet.get(s.ref().uuid());
            if (i > 0) sb.append(",\n");
            sb.append("    {\"id\": ")
                    .append(q(s.ref().uuid().toString()))
                    .append(", \"x\": ")
                    .append(p.x())
                    .append(", \"y\": ")
                    .append(p.y())
                    .append(", \"z\": ")
                    .append(p.z())
                    .append(", \"setIndex\": ")
                    .append(setIndex == null ? "null" : setIndex)
                    .append("}");
        }
        sb.append("\n  ],\n  \"sets\": [\n");
        for (int i = 0; i < result.getSets().size(); i++) {
            if (i > 0) sb.append(",\n");
            appendSet(sb, result.getSets().get(i), snapshots);
        }
        sb.append("\n  ]\n}\n");
        return sb.toString();
    }

    private static void appendSet(StringBuilder sb, EntitySet set, List<EntitySnapshot> snapshots) {
        var profile = set.profile();
        var center = profile.center();
        sb.append("    {\"index\": ")
                .append(set.index())
                .append(", \"memberCount\": ")
                .append(set.memberCount())
                .append(", \"centerX\": ")
                .append(center.x())
                .append(", \"centerY\": ")
                .append(center.y())
                .append(", \"centerZ\": ")
                .append(center.z())
                .append(", \"radius\": ")
                .append(profile.radius())
                .append(", \"cohesion\": ")
                .append(profile.cohesion());
        var rep = set.representative();
        if (rep.isPresent()) {
            UUID repUuid = rep.get().uuid();
            snapshots.stream()
                    .filter(s -> s.ref().uuid().equals(repUuid))
                    .findFirst()
                    .ifPresent(s -> {
                        var p = s.placement().position();
                        sb.append(", \"repX\": ")
                                .append(p.x())
                                .append(", \"repY\": ")
                                .append(p.y())
                                .append(", \"repZ\": ")
                                .append(p.z());
                    });
        }
        sb.append("}");
    }

    private static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}