package mcbot.forge.aniruf;

import mcbot.aniruf.perception.survey.SelfSurvey;
import mcbot.platform.api.aniruf.inventory.equipment.AnirufEquipmentAccess;
import mcbot.platform.api.aniruf.inventory.mainhand.AnirufMainHandAccess;
import mcbot.platform.api.aniruf.inventory.offhand.AnirufOffhandAccess;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.aniruf.perception.events.PerceptionMemory;
import mcbot.platform.api.world.environment.WorldEnvironmentRead;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.Getter;
import mcbot.aniruf.collision.CollisionQuery;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.reach.ReachQuery;
import mcbot.aniruf.status.StatusQuery;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.aniruf.navigation.explore.ExploreQuery;
import mcbot.aniruf.navigation.reachable.ReachableQuery;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.terrain.TerrainSampler;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.entities.WorldEntitiesRead;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.terrain.WorldTerrainRead;
import mcbot.task.scheduler.SessionTaskCoordinator;
import org.springframework.lang.Nullable;

/** One set of read operations per server. Submit each operation through the same session queue. */
@Getter
public final class ForgeAnirufQueries {
    private final AnirufQueryQueue queue;
    private final StatusQuery status;
    private final PostureQuery posture;
    private final CollisionQuery collision;
    private final VisionQuery vision;
    private final ReachQuery reach;
    private final PerceptionQueries perception;
    private final RouteQuery route;
    private final ReachableQuery reachable;
    private final ExploreQuery explore;

    public ForgeAnirufQueries(Supplier<Optional<AnirufRef>> bound, AnirufStatusRead statusRead,
            EntityRead entities, EntityDetailRead details, VisionRead visionRead, WorldEntitiesRead worldEntities,
            BlockRead blocks, WorldTerrainRead terrain, WorldCollisionRead collisions, WorldRaycastRead worldRaycast) {
        this(bound, statusRead, entities, details, visionRead, worldEntities, blocks, terrain, collisions, worldRaycast,
                null, null, null, null, null, null);
    }

    public ForgeAnirufQueries(Supplier<Optional<AnirufRef>> bound, AnirufStatusRead statusRead,
            EntityRead entities, EntityDetailRead details, VisionRead visionRead, WorldEntitiesRead worldEntities,
            BlockRead blocks, WorldTerrainRead terrain, WorldCollisionRead collisions, WorldRaycastRead worldRaycast,
            WorldEnvironmentRead climate, PerceptionMemory events, AnirufBackpackAccess backpack,
            AnirufMainHandAccess mainHand, AnirufOffhandAccess offhand, AnirufEquipmentAccess armor) {
        this(bound, statusRead, entities, details, visionRead, worldEntities, blocks, terrain, collisions, worldRaycast,
                climate, events, backpack, mainHand, offhand, armor, null);
    }

    public ForgeAnirufQueries(Supplier<Optional<AnirufRef>> bound, AnirufStatusRead statusRead,
            EntityRead entities, EntityDetailRead details, VisionRead visionRead, WorldEntitiesRead worldEntities,
            BlockRead blocks, WorldTerrainRead terrain, WorldCollisionRead collisions, WorldRaycastRead worldRaycast,
            WorldEnvironmentRead climate, PerceptionMemory events, AnirufBackpackAccess backpack,
            AnirufMainHandAccess mainHand, AnirufOffhandAccess offhand, AnirufEquipmentAccess armor,
            @Nullable SessionTaskCoordinator sessionTasks) {
        status = new StatusQuery(statusRead, details);
        posture = new PostureQuery(entities, details);
        collision = new CollisionQuery(posture, collisions);
        vision = new VisionQuery(visionRead);
        reach = new ReachQuery(vision);
        var self = backpack == null ? null : new SelfSurvey(status, backpack, mainHand, offhand, armor);
        perception = new PerceptionQueries(posture, vision, worldEntities, entities, details, blocks,
                worldRaycast, climate, events, self);
        var sampler = new TerrainSampler(posture, terrain, collisions);
        queue = sessionTasks == null ? new AnirufQueryQueue(bound, sampler)
                : new AnirufQueryQueue(bound, sampler, sessionTasks);
        route = new RouteQuery(sampler);
        reachable = new ReachableQuery(sampler);
        explore = new ExploreQuery(sampler);
    }
}
