package mcbot.forge.world.entities;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.entities.WorldEntitiesRead;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryParam;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryValidation;
import mcbot.platform.api.world.entities.domain.WorldEntityRefEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.entity.EntityTypeTest;

public final class ForgeWorldEntitiesRead implements WorldEntitiesRead {
    private final Supplier<MinecraftServer> server;

    public ForgeWorldEntitiesRead(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    @Override
    public WorldEntitiesQueryResult query(@InfoParam(ParamTag.GOAL) WorldEntitiesQueryParam param) {
        return query(param, false);
    }

    /** Idle observation can stop native candidate traversal at the requested limit. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public WorldEntitiesQueryResult bounded(@InfoParam(ParamTag.GOAL) WorldEntitiesQueryParam param) {
        return query(param, true);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private WorldEntitiesQueryResult query(@InfoParam(ParamTag.GOAL) WorldEntitiesQueryParam param,
            @InfoParam(ParamTag.CONSTRAINT) boolean bounded) {
        try {
            WorldEntitiesQueryValidation.validate(param);
        } catch (IllegalArgumentException e) {
            throw ForgeException.invalidArgument(e.getMessage(), e);
        }
        ServerLevel level = ForgeEntityRefs.level(server.get(), param.getDimensionKey());
        if (level == null) {
            throw ForgeException.invalidState("Unknown dimension: " + param.getDimensionKey());
        }

        VecCoords min = param.getMin();
        VecCoords max = param.getMax();
        AABB aabb = new AABB(min.x(), min.y(), min.z(), max.x(), max.y(), max.z());

        Entity excludeNative = null;
        EntityRef exclude = param.getExclude();
        if (exclude != null) {
            excludeNative =
                    ForgeEntityRefs.resolve(server.get(), exclude).orElse(null);
        }

        Predicate<Entity> filter = param.isPickableOnly() ? Entity::isPickable : entity -> true;
        if (excludeNative != null) {
            Entity excluded = excludeNative;
            filter = filter.and(candidate -> candidate != excluded);
        }

        Integer limit = param.getLimit();
        List<Entity> candidates;
        if (bounded && limit != null && limit > 0) {
            candidates = new ArrayList<>();
            level.getEntities(EntityTypeTest.forClass(Entity.class), aabb, filter, candidates, limit);
        } else {
            candidates = level.getEntities(excludeNative, aabb, filter);
        }
        List<WorldEntityRefEntry> entries = new ArrayList<>();
        for (Entity candidate : candidates) {
            entries.add(toEntry(candidate));
            if (limit != null && entries.size() >= limit) {
                break;
            }
        }
        WorldEntitiesQueryResult result = new WorldEntitiesQueryResult();
        result.setEntries(List.copyOf(entries));
        return result;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private static WorldEntityRefEntry toEntry(@InfoParam(ParamTag.SUBJECT) Entity entity) {
        WorldEntityRefEntry entry = new WorldEntityRefEntry();
        entry.setEntity(ForgeEntityRefs.entityRef(entity));
        AABB box = entity.getBoundingBox();
        entry.setPosition(
                Optional.of(VecCoords.of(
                        (box.minX + box.maxX) * 0.5,
                        (box.minY + box.maxY) * 0.5,
                        (box.minZ + box.maxZ) * 0.5)));
        return entry;
    }
}