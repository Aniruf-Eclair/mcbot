# JSON file tables (`:common`)

Small **MyBatis-style** mappers over UTF-8 JSON **array** files (no SQL, no XML). Canonical package layout:

| Subpackage | Types |
| --- | --- |
| `mcbot.common.json.table.annotation` | `@JsonTable`, `@JsonId` |
| `mcbot.common.json.table.domain` | `JsonTableRaw` (base row; shared columns) |
| `mcbot.common.json.table.query` | `JsonQuery`, `JsonPageQuery`, `JsonPage` |
| `mcbot.common.json.table.mapper` | `JsonTableMapper`, `FileJsonTableMapper`, `JsonTableMappers`, `JsonTableNames`, `AbstractJsonTableMapper` |
| `mcbot.common.json.table.service` | `JsonTableService` (optional helper in `:common` only — **not** a recommended feature-module folder) |

The flat package `mcbot.common.json.table` keeps **deprecated** aliases for older imports.

## 如何使用

1. **行类型**：在 **`domain/`** 下定义 **`extends JsonTableRaw`** 的 `*Raw` 类，并加 `@JsonTable`。主键 `@JsonId` 在 **`JsonTableRaw.id`** 上（子类勿重复声明 `id`）。JSON 属性名为 snake_case：`id`、`updated_at`、`created_at`、`deleted_flag` 及子类字段。JSON 文件名为类名 `snake_case` + `.json`，或由 `@JsonTable("stem")` 指定（类重命名时可用 stem 保持旧文件名，如 `DemoWidgetRaw` + `@JsonTable("demo_widget")`）。

**`JsonTableRaw`**（`:common`）字段：`id`（`@JsonId`）、`updated_at`、`created_at`（`Long`，可为 null）、`deleted_flag`（`boolean`，默认 `false`）。子类 Lombok `@Data`；继承层级需要时用 `@EqualsAndHashCode(callSuper = true)`。

**继承（强制）：** 每个 `@JsonTable` 的 `*Raw` **必须** `extends JsonTableRaw`（可经模块内抽象 `*Raw` 中间类，但最终须落到 `JsonTableRaw`）。注册 mapper 时若类型未继承基类会失败。

**`deleted_flag`：** 仅表结构字段，供业务自行读写；**与 mapper 的 `delete` / `deleteById` / `deleteByIds` / `deleteList` 无关**。

**删除（物理）：** 数据在玩家本机 `gameDir` 的 JSON 文件里，不是服务端数据库——`delete*` **默认从数组中移除该行并写回文件**（物理删除），**不做**「只把 `deleted_flag` 置 true」的软删。若将来需要逻辑隐藏，由模块在 `update` 里改 `deleted_flag` 或自行过滤 `JsonQuery`，不要指望框架自动软删。

**时间戳：** mapper 或模块 helper 在 `update`/`insert` 时设置 `updated_at`；首次 `insert` 时若 `created_at` 为空则写入当前 Unix 秒（见各模块 persist 路径，如 `AgentCatalogMapper`）。

2. **Mapper 工厂**（无需依赖 `:platform:storage`）：
   - 测试或自定义目录：`JsonTableMappers.mapper(Entity.class, path)`（推荐 `mapper` 子包；旧 import `mcbot.common.json.table.JsonTableMappers` 仍可用）。
   - Forge 实例默认目录：`JsonTableStores.mapper(Entity.class)`（需先 `Storage.install`）。

3. **模块目录**（特征模块 A/B）——**不要**再建 `entity/`、`persistence/entity/` 或 `service/` 层；**mapper** 承担查询/保存与 JSON 文件访问：

```text
<A>/<B>/
  domain/CatalogRaw.java    # @JsonTable, extends JsonTableRaw
  mapper/CatalogMapper.java # extends AbstractJsonTableMapper; insert/update/query + helpers
```

```java
@Data
@EqualsAndHashCode(callSuper = true)
@JsonTable
public class CatalogRaw extends JsonTableRaw {
    private String sku;
    private String title;
}

public class CatalogMapper extends AbstractJsonTableMapper<CatalogRaw> {
    public CatalogMapper(Path dir) { super(CatalogRaw.class, dir); }

    public CatalogRaw findBySku(String sku) {
        return query(new JsonQuery().eq("sku", sku)).stream().findFirst().orElse(null);
    }

    public void saveOrUpdate(CatalogRaw row) {
        try {
            update(row);
        } catch (CommonException ex) {
            if ("common.json_table.not_found".equals(ex.getCode())) {
                insert(row);
            } else {
                throw ex;
            }
        }
    }
}
```

4. **`JsonTableMapper` 方法**：`insert` / `update` / `delete` / `deleteById` / `deleteByIds`、`selectById`、`query(JsonQuery)`、`queryPage(JsonPageQuery)`，以及批量 `insertList` / `updateList` / `deleteList`。只读访问**不会**创建 JSON 文件；首次写入（如 `insert`）才落盘。

## Annotations

| Annotation | Target | Purpose |
| --- | --- | --- |
| `@JsonTable` | class | Marks a row type. Optional `value()` = file stem (without `.json`). **Required** on entity types. |
| `@JsonId` | field | Primary key (at most one per type, including on a superclass such as `JsonTableRaw`). |

**Id fallback:** If no `@JsonId` is present anywhere on the hierarchy, a non-static field literally named `id` is used as the primary key.

**Naming:** Table entity classes end with **`Raw`** (`CatalogRaw.java`), not `*Row`.

**File name:** class simple name in `snake_case` + `.json`, unless `@JsonTable("stem")` is set. Example: `DemoWidgetRaw` with `@JsonTable("demo_widget")` → `demo_widget.json`.

**File body:** `[{...}, ...]`. Missing files are treated as empty in memory; the file is created on first **write** (e.g. `insert`). **Invalid JSON** (parse errors or non-array root) throws `CommonException` with code `common.json_table.invalid_json`.

## Mapper API

Obtain a mapper (no dependency on `:platform:storage`):

```java
Path dir = Path.of("/path/to/data");
JsonTableMapper<DemoWidgetRaw> mapper = JsonTableMappers.mapper(DemoWidgetRaw.class, dir);
```

`JsonTableMapper<T>` supports `insert`, `update`, `deleteById`, `delete`, `deleteByIds`, `selectById`, `query(JsonQuery)`, `queryPage(JsonPageQuery)`, and batch `insertList` / `updateList` / `deleteList`.

**Queries:** `new JsonQuery().eq("fieldName", value)` — AND equality via reflection on declared fields (including **superclass** declared fields; subclass shadows by name).

**Paging:** `new JsonPageQuery().eq("status", "open").page(1).size(20)` → `JsonPage<T>` with `items`, `total`, `page`, `size`. With **no** `eq` criteria, `queryPage` scans the full table and slices by page/size.

**Writes:** persisted atomically when the OS supports it (temp file in the same directory, then `Files.move` with `ATOMIC_MOVE`, else replace).

Errors use `CommonException` codes such as `common.json_table.must_extend_raw`, `common.json_table.duplicate_id`, `common.json_table.not_found`, and `common.json_table.invalid_json`.

## Module layout (feature A/B)

`@JsonTable` row types belong in each capability’s **`domain/`** (same as other `*Param` / structured payloads). JSON persistence lives in **`mapper/`** next to that domain — not under `entity/`, `persistence/`, or a separate `service/` package.

```text
<A>/<B>/
  domain/               # @JsonTable row types (*Raw extends JsonTableRaw), *Param, *Result, enums as usual
  mapper/               # *Mapper — extends AbstractJsonTableMapper; CRUD + typed queries + upsert helpers
```

**Rules:**

- **domain** — `@JsonTable` types live here per [module-structure.md](module-structure.md); no Minecraft or loader imports beyond normal module boundaries.
- **Raw types** — **extend `JsonTableRaw`**; same **field-only structural** rule as other `domain/` types in [module-structure.md](module-structure.md) (§2 domain 约定): `@Data`, fields, `@JsonTable` on the concrete class (`@JsonId` on base). Map/merge/codec on **`mapper`** or a sibling helper (e.g. `FooCodec`).
- **mapper** — depend only on `mcbot.common.json.table.*` and this module’s domain types; **no** importing another module’s mapper. Holds concrete `findBy*` / `saveOrUpdate` (or similar) methods and wraps `AbstractJsonTableMapper` / `JsonTableMapper` for file I/O.
- **No `/service` layer** for JSON tables — callers use this module’s **mapper** (or higher-level domain/use-case code in the same B, not a dedicated `service/` folder for table access).
- **Path:** `JsonTableStores.mapper(Entity.class)` in Forge after `Storage.install`, or `JsonTableMappers.mapper(type, path)` in unit tests.

### Mapper base (`AbstractJsonTableMapper`)

Feature mappers extend `AbstractJsonTableMapper<T>`, obtain a delegate via `JsonTableMappers.mapper(type, dir)`, and add **typed query and persistence helpers** on the mapper class:

```java
class CatalogMapper extends AbstractJsonTableMapper<CatalogRaw> {
  CatalogMapper(Path dir) { super(CatalogRaw.class, dir); }

  CatalogRaw findBySku(String sku) {
    return query(new JsonQuery().eq("sku", sku)).stream().findFirst().orElse(null);
  }

  void saveOrUpdate(CatalogRaw row) {
    try {
      update(row);
    } catch (CommonException ex) {
      if ("common.json_table.not_found".equals(ex.getCode())) {
        insert(row);
      } else {
        throw ex;
      }
    }
  }
}
```

### Optional `JsonTableService` (`:common` only)

`JsonTableService` in `mcbot.common.json.table.service` offers generic upsert / `requireById` / quiet delete helpers. Modules **may** compose it in tests or ad-hoc code, but the recommended layout is **mapper-only** with those methods on `*Mapper` subclasses. Do **not** add a `service/` directory in feature modules for JSON table access.

A worked **mapper-only** example lives under `common/src/test/java/mcbot/common/json/table/example/` (`ExampleCatalogMapper`, `ExampleCatalogRaw` extends `JsonTableRaw` via `BaseLabeledRaw`).

## Default directory (Forge / instance)

For the default instance data directory after the loader installs `Storage`, use `:platform:storage` **`JsonTableStores.mapper(Entity.class)`** (resolves `{gameDir}/mcbot-data` via `InstanceStorage.jsonTableDirectory()`). Path segments: `StorageLayout.JSON_TABLE_DATA_SEGMENT`. Mapper logic stays in `:common` (`JsonTableMappers.mapper(type, dir)` for custom paths).

## Example entity

```java
@Data
@EqualsAndHashCode(callSuper = true)
@JsonTable("demo_widget")
public class DemoWidgetRaw extends JsonTableRaw {
    private String name;
    private int quantity;
}
```