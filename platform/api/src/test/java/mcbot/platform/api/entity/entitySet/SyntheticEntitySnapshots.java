package mcbot.platform.api.entity.entitySet;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;

/** Builds detached {@link EntitySnapshot}s for clustering tests (no Minecraft). */
final class SyntheticEntitySnapshots {
    static final String OVERWORLD = "minecraft:overworld";

    private SyntheticEntitySnapshots() {}

    static EntitySnapshot at(UUID uuid, double x, double y, double z) {
        return at(uuid, OVERWORLD, x, y, z, VecCoords.of(0, 0, 0));
    }

    static EntitySnapshot at(UUID uuid, double x, double y, double z, VecCoords velocity) {
        return at(uuid, OVERWORLD, x, y, z, velocity);
    }

    static EntitySnapshot at(
            UUID uuid, String dimension, double x, double y, double z, VecCoords velocity) {
        var ref = new EntityRef(uuid, dimension);
        var position = VecCoords.of(x, y, z);
        var block = new Coords((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        var placement = new EntityPlacement(position, block, 0L, 0);
        var identity = new EntityIdentity(uuid, "synthetic", "minecraft:marker");
        var kinematics = new EntityKinematics(velocity, true, false, false);
        return new EntitySnapshot(
                ref, true, placement, identity, kinematics, java.util.Optional.empty(), java.util.Optional.empty());
    }

    static List<EntitySnapshot> pile(double centerX, double centerY, double centerZ, int count, double spread) {
        var list = new ArrayList<EntitySnapshot>(count);
        for (int i = 0; i < count; i++) {
            double angle = (2.0 * Math.PI * i) / Math.max(count, 1);
            double r = spread * (0.35 + (i % 5) * 0.12);
            double x = centerX + Math.cos(angle) * r;
            double z = centerZ + Math.sin(angle) * r;
            double y = centerY + (i % 3) * 0.2;
            list.add(at(UUID.randomUUID(), x, y, z));
        }
        return list;
    }

    static List<EntitySnapshot> lineAlongX(double y, double z, double startX, double step, int count) {
        var list = new ArrayList<EntitySnapshot>(count);
        for (int i = 0; i < count; i++)
            list.add(at(UUID.randomUUID(), startX + i * step, y, z));
        return list;
    }
}