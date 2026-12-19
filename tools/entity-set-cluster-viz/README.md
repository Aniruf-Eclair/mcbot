# Entity-set clustering visual check

Ground-truth clustering comes from Java (`EntitySetBootstrap` / `SpatialEntitySets.partition`) with
`EntitySetTrackingDefaults` adaptive limits (`maxGap=0` → default `MIN_GROUP_GAP`).

## 1. Export JSON (JUnit)

From repo root:

```bash
./gradlew :platform:api:test --tests 'mcbot.platform.api.entity.entitySet.EntitySetClusterVizExportTest'
```

Writes `output/*.json` next to this README.

## 2. Render PNGs (matplotlib)

```bash
cd tools/entity-set-cluster-viz
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
python plot_clusters.py
```

Plots are top-down **X–Z** with color = `EntitySet.index`, dashed circle = profile radius, `x` = center, `*` = representative.

## Scenarios

| File | Intent |
| --- | --- |
| `dense-triple-piles` | Three tight groups far apart |
| `mega-pile` | Many entities in one small area → few clusters |
| `sparse-chain` | Entities on a line with gaps |
| `tracker-smoke` | 8 ticks of `EntitySetTracker` with small drift |