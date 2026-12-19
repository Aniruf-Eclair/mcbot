# Entity vision（`entity/vision`）

简要说明 R0 观测者视野端口；权威目录见 [platform-development.md](platform-development.md)。

## 入口

- **契约**：`VisionRead#query(VisionQueryParam)` → `VisionQueryResult`
- **Forge**：`ForgeVisionRead`（`ForgePlatformContext#vision()`）
- **依赖**：`EntityRead` 解析眼位/yaw/pitch；`WorldRaycastRead` 做准心 pick 与 LOS 方块遮挡；`WorldEntitiesRead` 做锥体候选实体 AABB 枚举

## 参数要点

| 字段 | 含义 |
| --- | --- |
| `observer` | `EntityRef` 观测者 |
| `yawOverride` / `pitchOverride` / `eyeOverride` | 可选覆盖；全空则用 `EntitySnapshot#view`（无 view 则失败） |
| `maxRange` | 距离上限 |
| `halfHorizontalFov` / `halfVerticalFov` | 半角（度）；`null` 表示该轴不筛选 |
| `checkLineOfSight` | 实体命中前要求无方块遮挡 |
| `maxHits` | `entityHits` 上限 |
| `pickRay` | 为真时填充 `VisionPick`（准心首击方块或实体） |

## 结果

- 解析后的 `eye`、`yaw`、`pitch`
- `pick`：仅 `pickRay` 时非空；`VisionPickKind` = `MISS` / `BLOCK` / `ENTITY`
- `entityHits`：按距离升序的 `VisionEntityHit`（`EntityRef` + `hitPos`）

## 范围外

视野网格、地形结构采样、`interaction/` 清理、颜色采样 — 不在本阶段。