"""Local snapshot of mcbot EntityGroupWorker + SpatialClustering (RCON entity positions in)."""
from __future__ import annotations

import hashlib
import math
import uuid
from dataclasses import dataclass
from typing import Callable

COORDINATES_ONLY = 1
GROUP_DIRECTION_COHERENCE = 0.5
DIRECTION_PRECISION = 1e-9
POINT_MERGE_DISTANCE_SQUARED = 4.0
POINT_MERGE_ALIGNMENT = math.cos(math.radians(15))
ENTITY_GROUP_MEMBER_GAP = 3.0
ENTITY_GROUP_MEMBER_GAP_SQUARED = ENTITY_GROUP_MEMBER_GAP * ENTITY_GROUP_MEMBER_GAP
ENTITY_GROUP_LIMITS = (6, ENTITY_GROUP_MEMBER_GAP, 8.0, 2.0)  # maxPointsPerGroup, minGroupGap, minGroupGain, minPointGain
NEARBY_RANGE_SQ = 25.0
RANGE_SQ = 256.0
REPRESENTATIVE_CANDIDATES = 5


@dataclass(frozen=True)
class Sample:
    id: str
    x: float
    y: float
    z: float
    partition: int = 0

    def coordinate(self, axis: int) -> float:
        return (self.x, self.y, self.z)[axis]

    def distance_to(self, x: float, y: float, z: float) -> float:
        return math.hypot(self.x - x, self.y - y, self.z - z)


@dataclass(frozen=True)
class Point:
    representative: Sample
    members: list[Sample]
    coverage_radius: float


@dataclass(frozen=True)
class Group:
    points: list[Point]


def _validate_limits(max_points: int, min_group_gap: float, min_point_gain: float) -> None:
    if max_points < 1 or min_group_gap < 0 or min_point_gain < 0:
        raise ValueError("invalid limits")


def _dir_vec(dx: float, dy: float, dz: float) -> dict[str, float] | None:
    length = math.hypot(dx, dy, dz)
    if length == 0:
        return None
    return {"x": dx / length, "y": dy / length, "z": dz / length}


def _name_uuid_from_bytes(data: bytes) -> str:
    md5 = bytearray(hashlib.md5(data).digest())
    md5[6] = (md5[6] & 0x0F) | 0x30
    md5[8] = (md5[8] & 0x3F) | 0x80
    return str(uuid.UUID(bytes=bytes(md5)))


def _identify(prefix: str, member_ids: list[str]) -> str:
    joined = ",".join(sorted(member_ids))
    return prefix + _name_uuid_from_bytes(joined.encode("utf-8"))


@dataclass
class _Cut:
    axis: int
    boundary: float
    gap: float
    left_count: int


@dataclass
class _Cuts:
    median: _Cut | None
    largest: _Cut | None
    average_other_gap: float


@dataclass
class _Split:
    left: _Region
    right: _Region


@dataclass
class _Representative:
    sample: Sample
    error: float
    radius: float


class _Region:
    def __init__(self, axes: list[list[Sample]]) -> None:
        self.axes = axes
        self.representative: _Representative | None = None
        self.cuts: list[_Cuts] | None = None
        self.cached_best_split: _Split | None = None
        self.split_evaluated = False
        self.group_split_choice: tuple[_Split, float] | None = None
        self.group_split_evaluated = False

    @classmethod
    def sorted(cls, samples: list[Sample]) -> _Region:
        axes: list[list[Sample]] = []
        for axis in range(3):
            axes.append(sorted(samples, key=lambda s: (s.coordinate(axis), s.id)))
        return cls(axes)

    def size(self) -> int:
        return len(self.axes[0])

    def error(self) -> float:
        return self._representative().error

    def point(self) -> Point:
        choice = self._representative()
        return Point(choice.sample, list(self.axes[0]), choice.radius)

    def _separable_gap(self, options: _Cuts, minimum_gap: float) -> _Cut | None:
        gap = options.largest
        if gap is None or gap.left_count < 2 or self.size() - gap.left_count < 2:
            return None
        if gap.gap < minimum_gap or gap.gap <= 2 * options.average_other_gap:
            return None
        return gap

    def group_gap(self, minimum_gap: float) -> _Cut | None:
        strongest: _Cut | None = None
        for options in self._cuts():
            gap = self._separable_gap(options, minimum_gap)
            if gap is not None and (strongest is None or gap.gap > strongest.gap):
                strongest = gap
        return strongest

    def group_split(self, limits: tuple[int, float, float, float]) -> tuple[_Split, float] | None:
        if self.group_split_evaluated:
            return self.group_split_choice
        self.group_split_evaluated = True
        _, min_group_gap, min_group_gain, _ = limits
        if self.size() < 4:
            return None
        for options in self._cuts():
            gap = self._separable_gap(options, min_group_gap)
            if gap is not None:
                self._consider_group_split(self._split(gap), min_group_gain)
        if self.error() / self.size() >= min_group_gap:
            diffuse = self.best_split()
            if diffuse is not None and diffuse.left.size() >= 2 and diffuse.right.size() >= 2:
                self._consider_group_split(diffuse, min_group_gain)
        return self.group_split_choice

    def _consider_group_split(self, split: _Split, minimum_gain: float) -> None:
        gain = (self.error() - split.left.error() - split.right.error()) / math.sqrt(self.size())
        if gain > minimum_gain and (
            self.group_split_choice is None or gain > self.group_split_choice[1]
        ):
            self.group_split_choice = (split, gain)

    def best_split(self) -> _Split | None:
        if self.split_evaluated:
            return self.cached_best_split
        self.split_evaluated = True
        best_error = self.error()
        for options in self._cuts():
            if options.median is None:
                continue
            candidates = [options.median]
            if options.largest is not options.median:
                candidates.append(options.largest)
            for cut in candidates:
                candidate = self._split(cut)
                error = candidate.left.error() + candidate.right.error()
                if error < best_error:
                    best_error = error
                    self.cached_best_split = candidate
        return self.cached_best_split

    def _split(self, cut: _Cut) -> _Split:
        left: list[list[Sample]] = [[], [], []]
        right: list[list[Sample]] = [[], [], []]
        for axis in range(3):
            for sample in self.axes[axis]:
                (left[axis] if sample.coordinate(cut.axis) <= cut.boundary else right[axis]).append(sample)
        return _Split(_Region(left), _Region(right))

    def _cuts(self) -> list[_Cuts]:
        if self.cuts is not None:
            return self.cuts
        self.cuts = []
        for axis in range(3):
            ordered = self.axes[axis]
            median: _Cut | None = None
            largest: _Cut | None = None
            distinct_gaps = 0
            for i in range(1, len(ordered)):
                before = ordered[i - 1].coordinate(axis)
                gap = ordered[i].coordinate(axis) - before
                if gap <= 0:
                    continue
                distinct_gaps += 1
                cut = _Cut(axis, before, gap, i)
                if median is None or abs(self.size() - 2 * i) < abs(self.size() - 2 * median.left_count):
                    median = cut
                if largest is None or gap > largest.gap:
                    largest = cut
            span = ordered[-1].coordinate(axis) - ordered[0].coordinate(axis)
            other = (span - largest.gap) / (distinct_gaps - 1) if largest and distinct_gaps > 1 else 0.0
            self.cuts.append(_Cuts(median, largest, other))
        return self.cuts

    def _representative(self) -> _Representative:
        if self.representative is not None:
            return self.representative
        x = self._midpoint(0)
        y = self._midpoint(1)
        z = self._midpoint(2)
        closest: list[Sample] = []

        def order_key(s: Sample) -> tuple:
            return (s.distance_to(x, y, z), s.id)

        for sample in self.axes[0]:
            if any(s.x == sample.x and s.y == sample.y and s.z == sample.z for s in closest):
                continue
            closest.append(sample)
            closest.sort(key=order_key)
            if len(closest) > REPRESENTATIVE_CANDIDATES:
                closest.pop()
        rep: _Representative | None = None
        for candidate in closest:
            err = 0.0
            radius = 0.0
            for member in self.axes[0]:
                dist = member.distance_to(candidate.x, candidate.y, candidate.z)
                err += dist
                radius = max(radius, dist)
            if rep is None or err < rep.error:
                rep = _Representative(candidate, err, radius)
        assert rep is not None
        self.representative = rep
        return rep

    def _midpoint(self, axis: int) -> float:
        ordered = self.axes[axis]
        n = self.size()
        return (ordered[(n - 1) // 2].coordinate(axis) + ordered[n // 2].coordinate(axis)) / 2


def _sorted_partitions(samples: list[Sample]) -> list[_Region]:
    partitions: dict[int, list[Sample]] = {}
    for sample in samples:
        partitions.setdefault(sample.partition, []).append(sample)
    return [_Region.sorted(partitions[key]) for key in sorted(partitions)]


def _refine(region: _Region, max_points: int, min_point_gain: float) -> Group:
    minimum_gain = min_point_gain * math.sqrt(region.size())
    points: list[_Region] = [region]
    while len(points) < max_points:
        best: tuple[int, _Split, float] | None = None
        for idx, reg in enumerate(points):
            split = reg.best_split()
            if split is None:
                continue
            gain = reg.error() - split.left.error() - split.right.error()
            if gain > minimum_gain and (best is None or gain > best[2]):
                best = (idx, split, gain)
        if best is None:
            break
        idx, split, _ = best
        parent = points[idx]
        parent.cached_best_split = None
        parent.split_evaluated = False
        points[idx] = split.left
        points.insert(idx + 1, split.right)
    return Group([reg.point() for reg in points])


def _refine_groups(regions: list[_Region], max_points: int, min_point_gain: float) -> list[Group]:
    return [_refine(reg, max_points, min_point_gain) for reg in regions]


def refine_member_groups(members: list[Sample], limits: tuple[int, float, float, float]) -> list[Group]:
    partitions: dict[int, list[Sample]] = {}
    for sample in members:
        partitions.setdefault(sample.partition, []).append(sample)
    max_points = limits[0]
    min_point_gain = limits[3]
    return [_refine(_Region.sorted(partition), max_points, min_point_gain) for partition in partitions.values()]


def _spatial_cell(sample: Sample, cell_size: float) -> tuple[int, int, int]:
    return (
        math.floor(sample.x / cell_size),
        math.floor(sample.y / cell_size),
        math.floor(sample.z / cell_size),
    )


def connected_components(samples: list[Sample], max_gap: float) -> list[list[Sample]]:
    """≤max_gap 3D adjacency connected components. Grid buckets avoid O(n²) all-pairs."""
    if not samples:
        return []
    gap_sq = max_gap * max_gap
    cell = max_gap
    buckets: dict[tuple[int, int, int], list[int]] = {}
    for index, sample in enumerate(samples):
        buckets.setdefault(_spatial_cell(sample, cell), []).append(index)

    parent = list(range(len(samples)))

    def find(node: int) -> int:
        while parent[node] != node:
            parent[node] = parent[parent[node]]
            node = parent[node]
        return node

    def union(left: int, right: int) -> None:
        root_left = find(left)
        root_right = find(right)
        if root_left != root_right:
            parent[root_right] = root_left

    for index, sample in enumerate(samples):
        cx, cy, cz = _spatial_cell(sample, cell)
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    for other_index in buckets.get((cx + dx, cy + dy, cz + dz), []):
                        if other_index <= index:
                            continue
                        other = samples[other_index]
                        ddx = sample.x - other.x
                        ddy = sample.y - other.y
                        ddz = sample.z - other.z
                        if ddx * ddx + ddy * ddy + ddz * ddz <= gap_sq:
                            union(index, other_index)

    by_root: dict[int, list[Sample]] = {}
    for index, sample in enumerate(samples):
        by_root.setdefault(find(index), []).append(sample)
    return list(by_root.values())


def clusters_from_samples(samples: list[Sample]) -> list[Group]:
    clusters: list[Group] = []
    for component in connected_components(samples, ENTITY_GROUP_MEMBER_GAP):
        clusters.extend(refine_member_groups(component, ENTITY_GROUP_LIMITS))
    return clusters


class EntityGroupSticky:
  """Session-local memberships aligned with mod EntityGroupSticky."""

  def __init__(self) -> None:
      self._next_key = 1
      self._groups: dict[int, set[str]] = {}
      self._member_to_group: dict[str, int] = {}

  def initialized(self) -> bool:
      return bool(self._groups)

  def clear(self) -> None:
      self._groups.clear()
      self._member_to_group.clear()
      self._next_key = 1

  def absorb_clusters(self, clusters: list[Group]) -> None:
      self.clear()
      for cluster in clusters:
          members = {member.id for point in cluster.points for member in point.members}
          if not members:
              continue
          key = self._next_key
          self._next_key += 1
          self._groups[key] = members
          for member in members:
              self._member_to_group[member] = key

  def reconcile(self, samples: dict[str, Sample]) -> list[set[str]]:
      present = set(samples)
      for member in list(self._member_to_group):
          if member not in present:
              self._remove_member(member)
      orphans = self._detach_out_of_range(samples)
      orphans.update(member for member in present if member not in self._member_to_group)
      self._cluster_orphans(samples, orphans)
      self._merge_adjacent_groups(samples)
      return [set(members) for members in self._groups.values()]

  def _merge_adjacent_groups(self, samples: dict[str, Sample]) -> None:
      while True:
          keys = list(self._groups)
          merged = False
          for i, left_key in enumerate(keys):
              for right_key in keys[i + 1 :]:
                  left = self._groups.get(left_key)
                  right = self._groups.get(right_key)
                  if not left or not right:
                      continue
                  if _inter_group_distance_squared(left, right, samples) <= ENTITY_GROUP_MEMBER_GAP_SQUARED:
                      left.update(right)
                      for member in right:
                          self._member_to_group[member] = left_key
                      self._groups.pop(right_key, None)
                      merged = True
                      break
              if merged:
                  break
          if not merged:
              return

  def spatial_groups(self, samples: dict[str, Sample], memberships: list[set[str]]) -> list[Group]:
      clusters: list[Group] = []
      for members in memberships:
          member_samples = [samples[member] for member in members if member in samples]
          clusters.extend(refine_member_groups(member_samples, ENTITY_GROUP_LIMITS))
      return clusters

  def _remove_member(self, member: str) -> None:
      key = self._member_to_group.pop(member, None)
      if key is None:
          return
      group = self._groups.get(key)
      if not group:
          return
      group.discard(member)
      if not group:
          self._groups.pop(key, None)

  def _detach_out_of_range(self, samples: dict[str, Sample]) -> set[str]:
      orphans: set[str] = set()
      for members in self._groups.values():
          for member in list(members):
              position = samples.get(member)
              if position is None:
                  continue
              nearest = _min_member_distance(member, position, members, samples)
              if nearest != math.inf and nearest > ENTITY_GROUP_MEMBER_GAP_SQUARED:
                  members.discard(member)
                  self._member_to_group.pop(member, None)
                  orphans.add(member)
      empty = [key for key, members in self._groups.items() if not members]
      for key in empty:
          self._groups.pop(key)
      return orphans

  def _cluster_orphans(self, samples: dict[str, Sample], orphans: set[str]) -> None:
      if not orphans:
          return
      pending = list(orphans)
      for orphan in pending:
          if orphan not in orphans:
              continue
          orphan_sample = samples.get(orphan)
          if orphan_sample is None:
              continue
          best_key: int | None = None
          best_distance = ENTITY_GROUP_MEMBER_GAP_SQUARED
          for key, members in self._groups.items():
              distance = _min_distance_to_group(orphan_sample, members, samples)
              if distance <= ENTITY_GROUP_MEMBER_GAP_SQUARED and distance < best_distance:
                  best_distance = distance
                  best_key = key
          if best_key is not None:
              self._groups[best_key].add(orphan)
              self._member_to_group[orphan] = best_key
              orphans.discard(orphan)
      if not orphans:
          return
      orphan_samples = [samples[member] for member in orphans if member in samples]
      orphans.clear()
      for component in connected_components(orphan_samples, ENTITY_GROUP_MEMBER_GAP):
          members = {sample.id for sample in component}
          if not members:
              continue
          key = self._next_key
          self._next_key += 1
          self._groups[key] = members
          for member in members:
              self._member_to_group[member] = key


def _min_member_distance(member: str, position: Sample, members: set[str], samples: dict[str, Sample]) -> float:
    best = math.inf
    for other in members:
        if other == member:
            continue
        other_sample = samples.get(other)
        if other_sample is None:
            continue
        dx = position.x - other_sample.x
        dy = position.y - other_sample.y
        dz = position.z - other_sample.z
        best = min(best, dx * dx + dy * dy + dz * dz)
    return best


def _inter_group_distance_squared(
    left: set[str], right: set[str], samples: dict[str, Sample]
) -> float:
    best = math.inf
    for left_id in left:
        left_sample = samples.get(left_id)
        if left_sample is None:
            continue
        for right_id in right:
            right_sample = samples.get(right_id)
            if right_sample is None:
                continue
            dx = left_sample.x - right_sample.x
            dy = left_sample.y - right_sample.y
            dz = left_sample.z - right_sample.z
            best = min(best, dx * dx + dy * dy + dz * dz)
    return best


def _min_distance_to_group(orphan: Sample, members: set[str], samples: dict[str, Sample]) -> float:
    best = math.inf
    for member in members:
        other = samples.get(member)
        if other is None:
            continue
        dx = orphan.x - other.x
        dy = orphan.y - other.y
        dz = orphan.z - other.z
        best = min(best, dx * dx + dy * dy + dz * dz)
    return best


def spatial_group_adaptive(samples: list[Sample], limits: tuple[int, float, float, float]) -> list[Group]:
    max_points, min_gap, min_group_gain, min_point_gain = limits
    _validate_limits(max_points, min_gap, min_point_gain)
    regions = _sorted_partitions(samples)
    group_budget = max(len(regions), (len(samples) - 1).bit_length() + 1 if samples else 1)
    while len(regions) < group_budget:
        best: tuple[int, _Split, float] | None = None
        for i, reg in enumerate(regions):
            gs = reg.group_split(limits)
            if gs is None:
                continue
            split, gain = gs
            if best is None or gain > best[2]:
                best = (i, split, gain)
        if best is None:
            break
        i, split, _ = best
        regions[i] = split.left
        regions.insert(i + 1, split.right)
    return _refine_groups(regions, max_points, min_point_gain)


def _nearby_and_aligned(left: Sample, right: Sample, ox: float, oy: float, oz: float) -> bool:
    if left.partition == COORDINATES_ONLY or right.partition == COORDINATES_ONLY:
        return False
    dist_sq = (left.x - right.x) ** 2 + (left.y - right.y) ** 2 + (left.z - right.z) ** 2
    if dist_sq > POINT_MERGE_DISTANCE_SQUARED:
        return False
    ax, ay, az = left.x - ox, left.y - oy, left.z - oz
    bx, by, bz = right.x - ox, right.y - oy, right.z - oz
    la = math.hypot(ax, ay, az)
    lb = math.hypot(bx, by, bz)
    combined = la * lb
    if combined <= 0:
        return False
    dot = ax * bx + ay * by + az * bz
    return dot >= POINT_MERGE_ALIGNMENT * combined


def merge_points(group: Group, similar: Callable[[Sample, Sample], bool]) -> Group:
    if len(group.points) < 2:
        return group
    merged: list[list[Point]] = []
    for point in group.points:
        rep = point.representative
        match = None
        for bucket in merged:
            if all(similar(rep, c.representative) for c in bucket):
                match = bucket
                break
        if match is None:
            merged.append([point])
        else:
            match.append(point)
    if len(merged) == len(group.points):
        return group
    out: list[Point] = []
    for bucket in merged:
        if len(bucket) == 1:
            out.append(bucket[0])
            continue
        representative = max(bucket, key=lambda p: len(p.members)).representative
        members = [m for p in bucket for m in p.members]
        radius = max(m.distance_to(representative.x, representative.y, representative.z) for m in members)
        out.append(Point(representative, members, radius))
    return Group(out)


def compute_entity_groups(
    *,
    origin: tuple[float, float, float],
    hostiles: list[dict],
    players: list[dict],
    sticky: EntityGroupSticky | None = None,
) -> tuple[list[dict], dict]:
    """Mirror EntityGroupWorker sticky compute from RCON-style entity dicts."""
    ox, oy, oz = origin
    samples: dict[str, Sample] = {}
    types: dict[str, str] = {}
    locked: set[str] = set()

    def add_sample(eid: str, x: float, y: float, z: float, direction: bool) -> None:
        samples[eid] = Sample(eid, x, y, z, COORDINATES_ONLY if not direction else 0)

    for ent in hostiles:
        eid = str(ent["id"])
        pos = ent["position"]
        add_sample(eid, pos["x"], pos["y"], pos["z"], True)
        types[eid] = ent.get("type") or "unknown"
        if ent.get("targeting"):
            locked.add(eid)

    for pl in players:
        eid = str(pl.get("id") or pl.get("name"))
        pos = pl["position"]
        dx, dy, dz = pos["x"] - ox, pos["y"] - oy, pos["z"] - oz
        dist_sq = dx * dx + dy * dy + dz * dz
        direction = dist_sq <= RANGE_SQ
        if eid not in samples:
            add_sample(eid, pos["x"], pos["y"], pos["z"], direction)
        types.setdefault(eid, "minecraft:player")

    if not samples:
        summary = {
            "group_count": 0,
            "count": 0,
            "type_counts": {},
            "targeting_count": 0,
            "direction_sample_count": 0,
            "direction_strength": None,
            "direction_vector": None,
        }
        return [], summary

    groups_out: list[dict] = []
    type_counts_all: dict[str, int] = {}
    resultant = [0.0, 0.0, 0.0]
    direction_count = 0

    if sticky is None:
        clusters = clusters_from_samples(list(samples.values()))
    elif not sticky.initialized():
        clusters = clusters_from_samples(list(samples.values()))
        sticky.absorb_clusters(clusters)
    else:
        memberships = sticky.reconcile(samples)
        clusters = sticky.spatial_groups(samples, memberships)

    for cluster in clusters:

        def similar(a: Sample, b: Sample) -> bool:
            return _nearby_and_aligned(a, b, ox, oy, oz)

        merged = merge_points(cluster, similar)
        points_json: list[dict] = []
        group_count = 0
        targeting_count = 0
        group_type_counts: dict[str, int] = {}
        group_resultant = [0.0, 0.0, 0.0]
        group_dir_n = 0

        for point in merged.points:
            pt_types: dict[str, int] = {}
            pt_targeting = 0
            rep = point.representative
            directional = rep.partition != COORDINATES_ONLY
            for member in point.members:
                typ = types.get(member.id, "unknown")
                pt_types[typ] = pt_types.get(typ, 0) + 1
                group_type_counts[typ] = group_type_counts.get(typ, 0) + 1
                if member.id in locked:
                    pt_targeting += 1
                if directional:
                    dx, dy, dz = member.x - ox, member.y - oy, member.z - oz
                    dist = math.hypot(dx, dy, dz)
                    if dist > 0:
                        group_resultant[0] += dx / dist
                        group_resultant[1] += dy / dist
                        group_resultant[2] += dz / dist
                        group_dir_n += 1
                        resultant[0] += dx / dist
                        resultant[1] += dy / dist
                        resultant[2] += dz / dist
                        direction_count += 1
            pos = {"x": rep.x, "y": rep.y, "z": rep.z}
            pdir = _dir_vec(rep.x - ox, rep.y - oy, rep.z - oz) if directional else None
            member_ids = [m.id for m in point.members]
            points_json.append(
                {
                    "id": _identify("point_", member_ids),
                    "position": pos,
                    "direction_vector": pdir,
                    "coverage_radius": point.coverage_radius,
                    "count": len(point.members),
                    "type_counts": pt_types,
                    "targeting_count": pt_targeting,
                }
            )
            group_count += len(point.members)
            targeting_count += pt_targeting

        gdir = None
        glen = math.hypot(*group_resultant)
        if group_dir_n and glen > GROUP_DIRECTION_COHERENCE * group_dir_n:
            gdir = _dir_vec(*group_resultant)
        if gdir is not None and len(points_json) == 1:
            p0 = points_json[0]
            points_json[0] = {**p0, "direction_vector": None}

        all_member_ids = [m.id for p in merged.points for m in p.members]
        member_positions = [
            {"x": m.x, "y": m.y, "z": m.z}
            for p in merged.points
            for m in p.members
        ]
        groups_out.append(
            {
                "id": _identify("group_", all_member_ids),
                "count": group_count,
                "type_counts": group_type_counts,
                "targeting_count": targeting_count,
                "direction_vector": gdir,
                "points": points_json,
                "member_positions": member_positions,
            }
        )
        for typ, n in group_type_counts.items():
            type_counts_all[typ] = type_counts_all.get(typ, 0) + n

    rlen = math.hypot(*resultant)
    strength = None
    sdir = None
    if direction_count:
        strength = 0.0 if rlen <= DIRECTION_PRECISION * direction_count else min(1.0, rlen / direction_count)
        if strength and strength != 0:
            sdir = _dir_vec(*resultant)

    summary = {
        "group_count": len(groups_out),
        "count": len(samples),
        "type_counts": type_counts_all,
        "targeting_count": len(locked),
        "direction_sample_count": direction_count,
        "direction_strength": strength,
        "direction_vector": sdir,
    }
    return groups_out, summary