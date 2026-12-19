package mcbot.aniruf.perception.common;

import mcbot.aniruf.perception.survey.SelfSurvey;
import mcbot.aniruf.perception.events.PerceptionMemory;
import mcbot.aniruf.perception.environment.LandscapeQuery;
import mcbot.platform.api.world.environment.WorldEnvironmentRead;
import lombok.AccessLevel;
import lombok.Getter;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.survey.PerceptionSurvey;
import mcbot.aniruf.perception.survey.SightMemory;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.drop.DropQuery;
import mcbot.aniruf.perception.environment.EnvironmentQuery;
import mcbot.aniruf.perception.group.GroupQuery;
import mcbot.aniruf.perception.nearby.NearbyQuery;
import mcbot.aniruf.perception.nearby.NearbyScan;
import mcbot.aniruf.perception.scene.SceneQuery;
import mcbot.aniruf.perception.visible.VisibleQuery;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.world.entities.WorldEntitiesRead;
import mcbot.platform.api.world.raycast.WorldRaycastRead;

/** Per-session operations. Submit each to the existing Aniruf query queue. */
@Getter
public final class PerceptionQueries {
    private final SightMemory memory = new SightMemory();
    private final PostureQuery posture;
    private final VisibleQuery visible;
    private final NearbyQuery nearby;
    private final BlockQuery block;
    private final DropQuery drop;
    private final GroupQuery group;
    private final EnvironmentQuery environment;
    private final SceneQuery scene;
    private final LandscapeQuery landscape;
    private final PerceptionMemory events;
    private final SelfSurvey self;
    @Getter(AccessLevel.NONE)
    private final WorldRaycastRead rays;

    public PerceptionQueries(PostureQuery posture, VisionQuery vision, WorldEntitiesRead world,
            EntityRead entities, EntityDetailRead details, BlockRead blocks) {
        this(posture, vision, world, entities, details, blocks, null);
    }

    public PerceptionQueries(PostureQuery posture, VisionQuery vision, WorldEntitiesRead world,
            EntityRead entities, EntityDetailRead details, BlockRead blocks, WorldRaycastRead rays) {
        this(posture, vision, world, entities, details, blocks, rays, null, null);
    }

    public PerceptionQueries(PostureQuery posture, VisionQuery vision, WorldEntitiesRead world,
            EntityRead entities, EntityDetailRead details, BlockRead blocks, WorldRaycastRead rays,
            WorldEnvironmentRead climate, PerceptionMemory events) {
        this(posture, vision, world, entities, details, blocks, rays, climate, events, null);
    }

    public PerceptionQueries(PostureQuery posture, VisionQuery vision, WorldEntitiesRead world,
            EntityRead entities, EntityDetailRead details, BlockRead blocks, WorldRaycastRead rays,
            WorldEnvironmentRead climate, PerceptionMemory events, SelfSurvey self) {
        this.self = self;
        this.events = events;
        this.rays = rays;
        this.posture = posture;
        var scan = new NearbyScan(posture, world);
        visible = new VisibleQuery(vision);
        nearby = new NearbyQuery(scan, entities);
        block = new BlockQuery(blocks, vision);
        drop = new DropQuery(scan, details);
        group = new GroupQuery(nearby);
        environment = new EnvironmentQuery(posture, block);
        landscape = climate == null ? null : new LandscapeQuery(posture, block, rays, climate);
        scene = new SceneQuery(visible, nearby, block, drop, group, environment);
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    public AnirufQuery<PerceptionParam, PerceptionResult> survey(
            @InfoParam(ParamTag.REFERENCE) SceneReferenceResolver references) {
        return survey(references, null);
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    public AnirufQuery<PerceptionParam, PerceptionResult> survey(
            @InfoParam(ParamTag.REFERENCE) SceneReferenceResolver references,
            @InfoParam(ParamTag.EVIDENCE) LookAtResult pose) {
        return new PerceptionSurvey(this, references, rays, pose);
    }
}
