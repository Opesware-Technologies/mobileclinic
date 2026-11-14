# Pagination

List endpoints use cursor (keyset) pagination: query `cursor` (opaque string) and `limit` (integer 1 to 500, default 50; individual modules may cap lower).

Responses have the shape:

```json
{ "items": [ ... ], "nextCursor": "opaque-or-null" }
```

- Pass `nextCursor` back as `cursor` to get the next page; `null` means the last page.
- Treat cursors as opaque: do not parse or build them. An invalid cursor answers `400`.
- Order is stable per endpoint (documented in the operation description where it matters), so paging does not skip or repeat records.
