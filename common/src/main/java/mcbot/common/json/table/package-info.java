/**
 * JSON array file tables (MyBatis-style, no SQL). Canonical APIs live in subpackages:
 *
 * <ul>
 *   <li>{@link mcbot.common.json.table.annotation} — {@code @JsonTable}, {@code @JsonId}
 *   <li>{@link mcbot.common.json.table.query} — {@code JsonQuery}, paging
 *   <li>{@link mcbot.common.json.table.mapper} — {@code JsonTableMapper}, {@code JsonTableMappers},
 *       {@code AbstractJsonTableMapper} (feature modules extend this in {@code mapper/})
 *   <li>{@link mcbot.common.json.table.service} — optional {@code JsonTableService} helper; feature
 *       modules use {@code domain/} + {@code mapper/} only (see {@code mod/docs/json-table.md})
 * </ul>
 *
 * Types in this package without a subpackage suffix are deprecated compatibility aliases.
 */
package mcbot.common.json.table;