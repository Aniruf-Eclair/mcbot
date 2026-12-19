package mcbot.common.information.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Semantic roles of individual values. Consumers decide how to use each combination. */
@Getter
@RequiredArgsConstructor
public enum ParamTag {
    // Identity and relationships
    IDENTITY("Identity", "身份标识"),
    REFERENCE("Reference", "引用标识"),
    NAME("Name", "名称"),
    TYPE("Type", "类型"),
    CATEGORY("Category", "分类"),
    SUBJECT("Subject", "主体"),
    TARGET("Target", "目标对象"),
    SOURCE("Source", "来源"),
    OWNER("Owner", "所属者"),
    PARTICIPANT("Participant", "参与者"),
    RELATION("Relationship", "关联关系"),
    GROUP("Group", "所属群体"),

    // Space and motion
    POSITION("Position", "位置"),
    ORIGIN("Origin", "起点"),
    DESTINATION("Destination", "目的地"),
    DIMENSION("Dimension", "维度"),
    DIRECTION("Direction", "方向"),
    ORIENTATION("Orientation", "朝向"),
    DISTANCE("Distance", "距离"),
    VELOCITY("Velocity", "速度"),
    ACCELERATION("Acceleration", "加速度"),
    TRAJECTORY("Trajectory", "运动轨迹"),
    RANGE("Range", "范围"),
    AREA("Area", "区域"),
    VISIBILITY("Visibility", "可见性"),
    REACHABILITY("Reachability", "可达性"),
    OBSTRUCTION("Obstruction", "障碍"),

    // Time and change
    TIMESTAMP("Timestamp", "时间戳"),
    SAMPLE_TICK("Sample tick", "采样游戏刻"),
    DURATION("Duration", "持续时间"),
    INTERVAL("Interval", "时间间隔"),
    FREQUENCY("Frequency", "频率"),
    DEADLINE("Deadline", "截止时间"),
    PREVIOUS("Previous value", "先前值"),
    CURRENT("Current value", "当前值"),
    EXPECTED("Expected value", "预期值"),
    DELTA("Change", "变化量"),
    TREND("Trend", "变化趋势"),

    // State and estimates
    HEALTH("Health", "生命值"),
    HUNGER("Hunger", "饥饿程度"),
    OXYGEN("Oxygen", "氧气"),
    QUANTITY("Quantity", "数量"),
    CAPACITY("Capacity", "容量"),
    DURABILITY("Durability", "耐久度"),
    COST("Cost", "代价"),
    BENEFIT("Benefit", "收益"),
    RISK("Risk", "风险"),
    THREAT("Threat", "威胁"),
    PROBABILITY("Probability", "概率"),
    CONFIDENCE("Confidence", "置信度"),

    // Tasks and decisions
    GOAL("Goal", "任务目标"),
    PURPOSE("Purpose", "目的"),
    PREFERENCE("Preference", "偏好"),
    EXPLORATION("Exploration", "探索"),
    PRIORITY("Priority", "优先级"),
    URGENCY("Urgency", "紧迫程度"),
    CONSTRAINT("Constraint", "约束"),
    CONDITION("Condition", "条件"),
    STATUS("Status", "状态"),
    PROGRESS("Progress", "进度"),
    RESULT("Result", "结果"),
    REASON("Reason", "原因"),
    FAILURE("Failure", "失败信息"),

    // Content structure and quality
    SUMMARY("Summary", "摘要"),
    DETAIL("Detail", "详情"),
    COLLECTION("Collection", "集合"),
    EVIDENCE("Evidence", "证据"),
    LIMITATION("Limitation", "信息局限"),
    TRUNCATED("Truncated", "已截断"),
    UNKNOWN("Unknown", "未知"),
    METADATA("Metadata", "元数据"),
    DIAGNOSTIC("Diagnostics", "诊断信息"),

    SATURATION("Food saturation", "食物饱和度"),
    ARMOR("Armor", "护甲值"),

    // Measurement points for POSITION and axes for ORIENTATION. Frame and unit are explicit.
    ENTITY_ORIGIN("Entity origin", "实体原点"),
    BOUNDING_BOX_CENTER("Bounding box center", "碰撞箱中心"),
    EYE("Eye position", "眼睛位置"),
    BLOCK_CELL("Block cell", "所在方块"),
    YAW("Yaw", "偏航角"),
    PITCH("Pitch", "俯仰角"),
    HEAD_YAW("Head yaw", "头部偏航角"),
    BODY_YAW("Body yaw", "身体偏航角");

    private final String englishName;
    private final String chineseName;

    /** A numeric attribute needs an explicit qualifier to distinguish its readings. */
    public ParamTagKind getKind() {
        return switch (this) {
            case IDENTITY, REFERENCE, DIMENSION -> ParamTagKind.IDENTITY;
            case HEALTH, HUNGER, SATURATION, OXYGEN, ARMOR, DURABILITY -> ParamTagKind.ATTRIBUTE;
            case CURRENT, CAPACITY, PREVIOUS, EXPECTED, DELTA, TREND -> ParamTagKind.QUALIFIER;
            case ENTITY_ORIGIN, BOUNDING_BOX_CENTER, EYE, BLOCK_CELL, YAW, PITCH, HEAD_YAW, BODY_YAW ->
                    ParamTagKind.SPATIAL_ROLE;
            case SUBJECT, TARGET, SOURCE, OWNER, PARTICIPANT, RELATION, GROUP, ORIGIN, DESTINATION ->
                    ParamTagKind.RELATION;
            case SUMMARY, DETAIL, COLLECTION, EVIDENCE, METADATA, DIAGNOSTIC -> ParamTagKind.STRUCTURE;
            case NAME, TYPE, CATEGORY, POSITION, DIRECTION, ORIENTATION, DISTANCE, VELOCITY, ACCELERATION,
                    TRAJECTORY, RANGE, AREA, VISIBILITY, REACHABILITY, OBSTRUCTION, TIMESTAMP, SAMPLE_TICK,
                    DURATION, INTERVAL, FREQUENCY, DEADLINE, QUANTITY, COST, BENEFIT, RISK, THREAT,
                    PROBABILITY, CONFIDENCE, GOAL, PURPOSE, PREFERENCE, EXPLORATION, PRIORITY, URGENCY,
                    CONSTRAINT, CONDITION, STATUS, PROGRESS, RESULT, REASON, FAILURE, LIMITATION, TRUNCATED,
                    UNKNOWN -> ParamTagKind.CONTEXT;
        };
    }
}
