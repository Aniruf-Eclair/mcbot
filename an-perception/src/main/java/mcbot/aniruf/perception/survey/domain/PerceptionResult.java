package mcbot.aniruf.perception.survey.domain;

import java.util.Map;
import mcbot.aniruf.perception.block.domain.BlockDetails;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.aniruf.status.domain.StatusResult;
import mcbot.platform.api.entity.EntityKinematics;
import lombok.With;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.aniruf.perception.environment.domain.LandscapeResult;
import mcbot.aniruf.perception.events.domain.RecentEventsResult;
import mcbot.platform.api.world.environment.domain.ClimateResult;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.LookOrientation;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.nearby.domain.EntityLocation;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

@Data
@RequiredArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public final class PerceptionResult extends AnirufResult {
    @InfoParam({ParamTag.CURRENT, ParamTag.CONSTRAINT})
    private final PerceptionParam applied;
    @InfoParam(ParamTag.DIAGNOSTIC)
    private final List<Issue> issues;
    @InfoParam(ParamTag.TRUNCATED)
    @With private final boolean truncated;
    @Setter(AccessLevel.NONE)
    @InfoEntity({MethodTag.POSTURE, MethodTag.OUTCOME})
    @InfoParam({ParamTag.EVIDENCE, ParamTag.ORIENTATION})
    private LookAtResult lookAt;
    @InfoEntity(MethodTag.SELF)
    @InfoParam(ParamTag.EVIDENCE)
    private final BodyView body;
    @InfoEntity(MethodTag.ENTITY)
    @InfoParam(value = ParamTag.EVIDENCE, sortable = true, filterable = true)
    private final List<EntityView> nearby;
    @InfoEntity({MethodTag.VISION, MethodTag.ENTITY})
    @InfoParam(value = {ParamTag.EVIDENCE, ParamTag.VISIBILITY}, sortable = true, filterable = true)
    private final List<VisibleEntityView> visibleEntities;
    @InfoEntity({MethodTag.VISION, MethodTag.BLOCK})
    @InfoParam(value = {ParamTag.EVIDENCE, ParamTag.VISIBILITY}, sortable = true, filterable = true)
    private final List<VisibleBlockView> visibleBlocks;
    @InfoEntity(MethodTag.BLOCK)
    @InfoParam(ParamTag.EVIDENCE)
    private final BlockSectionView block;

    // A deferred survey can sample nearby and vision on different ticks.
    @Getter(AccessLevel.NONE) @Setter(AccessLevel.NONE) @ToString.Exclude
    @InfoEntity(MethodTag.SELF)
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final transient AnirufRef binding;
    @Getter(AccessLevel.NONE) @Setter(AccessLevel.NONE) @ToString.Exclude
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final transient Long sampleTick;
    @Getter(AccessLevel.NONE) @Setter(AccessLevel.NONE) @ToString.Exclude
    @InfoEntity(MethodTag.SELF)
    @InfoParam(value = {ParamTag.POSITION, ParamTag.ENTITY_ORIGIN}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    private final transient VecCoords origin;
    @Getter(AccessLevel.NONE) @Setter(AccessLevel.NONE) @ToString.Exclude
    @InfoEntity(MethodTag.VISION)
    @InfoParam(value = {ParamTag.SAMPLE_TICK, ParamTag.CURRENT}, unit = InfoUnit.TICK)
    private final transient Long visionTick;
    @Getter(AccessLevel.NONE) @Setter(AccessLevel.NONE) @ToString.Exclude
    @InfoEntity(MethodTag.VISION)
    @InfoParam({ParamTag.ORIENTATION, ParamTag.EYE})
    private transient mcbot.platform.api.entity.EntityView camera;

    @Setter(AccessLevel.NONE)
    @InfoEntity({MethodTag.ENVIRONMENT, MethodTag.STRUCTURE})
    @InfoParam(ParamTag.SUMMARY)
    private SurroundingsView surroundings;

    @Setter(AccessLevel.NONE)
    @InfoEntity({MethodTag.VISION, MethodTag.CONTACT})
    @InfoParam(ParamTag.EVIDENCE)
    private SpatialView senses;

    @Setter(AccessLevel.NONE)
    @InfoEntity(MethodTag.MEMORY)
    @InfoParam(ParamTag.PREVIOUS)
    private RecentView recent;

    @Setter(AccessLevel.NONE)
    @InfoEntity(MethodTag.WEATHER)
    @InfoParam(ParamTag.EVIDENCE)
    private ClimateResult climate;

    @With @Setter(AccessLevel.NONE)
    @InfoEntity({MethodTag.TERRAIN, MethodTag.STRUCTURE})
    @InfoParam(ParamTag.SUMMARY)
    private LandscapeResult environment;

    @Setter(AccessLevel.NONE)
    @InfoEntity({MethodTag.MEMORY, MethodTag.EVENT})
    @InfoParam(ParamTag.PREVIOUS)
    private RecentEventsResult events;

    @Setter(AccessLevel.NONE)
    @InfoEntity(MethodTag.INVENTORY)
    @InfoParam(ParamTag.EVIDENCE)
    private LoadoutView.Inventory inventory;

    @Setter(AccessLevel.NONE)
    @InfoEntity(MethodTag.EQUIPMENT)
    @InfoParam(ParamTag.EVIDENCE)
    private LoadoutView.Equipment equipment;

    @Setter(AccessLevel.NONE)
    @InfoEntity(MethodTag.ITEM)
    @InfoParam(ParamTag.EVIDENCE)
    private ContactView.Drops drops;

    @With @Setter(AccessLevel.NONE)
    @InfoEntity(MethodTag.ENTITY_GROUP)
    @InfoParam(ParamTag.SUMMARY)
    private ContactView.Groups groups;

    @Setter(AccessLevel.NONE)
    @InfoEntity({MethodTag.VISION, MethodTag.ENTITY})
    @InfoParam(ParamTag.THREAT)
    private ContactView.Threats threats;

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public Long visionSampleTick() { return visionTick; }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public mcbot.platform.api.entity.EntityView visionCamera() { return camera; }

    @Data
    public static final class Issue {
        @InfoParam(ParamTag.NAME)
        private final String field;
        @InfoParam(ParamTag.REASON)
        private final String reason;
    }

    @Data
    public static final class BodyView {
        @InfoParam(ParamTag.DIMENSION)
        private final String dimensionKey;
        @InfoParam(ParamTag.POSITION)
        private final Vec3d feet;
        @InfoParam(ParamTag.ORIENTATION)
        private final Float yaw;
        @InfoParam(ParamTag.ORIENTATION)
        private final Float pitch;
        @InfoParam(ParamTag.POSITION)
        private final Cell belowFeet;
        @InfoParam(ParamTag.POSITION)
        private final Cell feetBlock;
        @InfoParam(ParamTag.POSITION)
        private final Cell head;
        @InfoParam(ParamTag.POSITION)
        private final Cell overhead;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long sampleTick;
        @InfoEntity(MethodTag.POSTURE)
        @InfoParam(ParamTag.STATUS)
        private final String pose;
        @InfoEntity(MethodTag.MOVEMENT)
        @InfoParam(ParamTag.EVIDENCE)
        private final EntityKinematics motion;
        @InfoEntity({MethodTag.VITAL, MethodTag.EFFECT})
        @InfoParam(ParamTag.EVIDENCE)
        private final StatusResult status;
        @InfoParam({ParamTag.QUANTITY, ParamTag.TRUNCATED})
        private final Integer effectsOmitted;
    }

    @Data
    public static final class Cell {
        @InfoParam(ParamTag.STATUS)
        private final TerrainStatus status;
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.STATUS)
        private final Boolean air;
    }

    @Data
    @RequiredArgsConstructor
    @AllArgsConstructor
    public static final class EntityView {
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(ParamTag.REFERENCE)
        private final String referenceId;
        @Getter(AccessLevel.NONE) @Setter(AccessLevel.NONE) @ToString.Exclude
        @InfoParam({ParamTag.POSITION, ParamTag.EVIDENCE})
        private transient EntityLocation location;
    }

    @Data
    @RequiredArgsConstructor
    @AllArgsConstructor
    public static final class VisibleEntityView {
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(ParamTag.VISIBILITY)
        private final Visibility visibility;
        @InfoParam(ParamTag.REFERENCE)
        private final String referenceId;
        @Getter(AccessLevel.NONE) @Setter(AccessLevel.NONE) @ToString.Exclude
        @InfoEntity({MethodTag.VISION, MethodTag.ENTITY, MethodTag.OBSERVATION})
        @InfoParam({ParamTag.VISIBILITY, ParamTag.EVIDENCE})
        private transient VisionEntityHit hit;
        @InfoEntity({MethodTag.COMBAT, MethodTag.ASSESSMENT})
        @InfoParam(ParamTag.RISK)
        private Integer risk;
        @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE})
        private LookOrientation look;

        /** Presentation hint only. Prior hostility must not appear as current evidence. */
        @ToString.Exclude
        @InfoEntity({MethodTag.COMBAT, MethodTag.ASSESSMENT})
        @InfoParam(ParamTag.PRIORITY)
        private transient Integer vigilance;
        @InfoParam(ParamTag.THREAT)
        private final ThreatObservationMode observationMode;
        @InfoParam(ParamTag.POSITION)
        private final VecCoords deltaFromEye;
        @InfoParam(ParamTag.VELOCITY)
        private final VecCoords measuredVelocity;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long velocitySampleClientTick;

        public VisibleEntityView(String typeKey, Double distance, RelativeDirection direction, Visibility visibility,
                                 String referenceId, VisionEntityHit hit, Integer risk) {
            this(typeKey, distance, direction, visibility, referenceId, hit, risk, null, null, null, null, null, null);
        }
    }

    @Data
    @RequiredArgsConstructor
    @AllArgsConstructor
    public static final class VisibleBlockView {
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(ParamTag.REFERENCE)
        private final String referenceId;
        @Getter(AccessLevel.NONE) @Setter(AccessLevel.NONE) @ToString.Exclude
        @InfoEntity({MethodTag.VISION, MethodTag.BLOCK, MethodTag.OBSERVATION})
        @InfoParam({ParamTag.VISIBILITY, ParamTag.EVIDENCE})
        private transient BlockRef block;
    }

    @Data
    public static final class BlockSectionView {
        @InfoParam(ParamTag.POSITION)
        private final Cell cell;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long sampleTick;
        @InfoParam(ParamTag.DETAIL)
        private final BlockDetails details;
        @InfoParam(ParamTag.VISIBILITY)
        private final Visibility visibility;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.POSITION)
        private final Map<InteractBlockFace, VecCoords> faces;
    }
}
