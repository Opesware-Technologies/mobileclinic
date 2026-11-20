# Medicabria UI style guide

The rules every screen follows. The kit lives in `src/components/ui/` (`index.tsx`, `page.tsx`, `list.tsx`); the theme is `src/index.css`.

## 1. Screen anatomy (always in this order)

```
<Page>
  <PageHeader title subtitle actions />     one plain title, one sentence at most, ONE primary action on the right
  <StatGrid><StatTile/>…</StatGrid>         3 to 5 numbers the role acts on (optional)
  <Segmented/>                              sub-views of this screen (optional)
  <Panel>
    <Toolbar><SearchInput/> filters </Toolbar>
    <Table>…</Table>
    <Pagination/>
  </Panel>
</Page>
```

One screen does one job. If a screen needs more than one `Segmented` row or more than five stat tiles, it is two screens.

## 2. Typography

- One typeface: Inter (set globally). Never add `font-mono`, `font-display`, `font-black`, `font-extrabold`.
- Sizes: page title `text-2xl font-semibold`; panel title `text-base font-semibold`; body and table cells `text-sm`; secondary text `text-xs` (13px). Nothing smaller: never `text-[10px]`, `text-[11px]`.
- Sentence case everywhere ("Patients waiting", not "PATIENTS WAITING" or "Patients Waiting"). Never `uppercase` or `tracking-wide*`.
- Numbers: `tabular-nums`. Big numbers `text-3xl font-semibold`.

## 3. Colour

- Neutral first: text `slate-900` / `slate-600` / `slate-500`; hairlines `slate-200`.
- One accent, teal-700, for the primary action, the active item and focus. Nothing else is teal.
- Colour means status and only status: red = critical or overdue, amber = warning or waiting, emerald = done or OK, blue = information. Use `Badge` (`tone`) or a status dot; never colour a whole row, card or heading.
- Not allowed: indigo, purple, pink, orange, sky, cyan, fuchsia, rose fills; gradients; glow; coloured shadows; `animate-pulse` / `animate-ping`.

## 4. Surfaces (glass)

- The page backdrop is the tinted wash from `.app-bg`; never set a page background.
- Content sits in `Panel` / `StatTile` (class `glass`, `rounded-2xl`). Bars use `glass-bar`.
- No card inside a card inside a card: one glass panel, plain rows inside it. Inner groupings use a hairline (`border-slate-200/70`) or spacing, not another filled box.
- Dialogs: solid white, `rounded-2xl`, a `bg-slate-900/50` scrim, one title, actions bottom right (secondary left of primary).

## 5. Spacing and size

- Page padding comes from `Page`. Gap between blocks `space-y-6`; inside a panel `gap-4`; between related controls `gap-2`.
- Every control (button, input, select) is 40px high (`h-10` / `min-h-10`); icon buttons 40x40. Table rows at least 44px.
- No fixed heights and no inner vertical scroll areas for lists: paginate (`usePagination`, 20 rows; 10 inside dialogs).
- Wide tables may scroll sideways inside `Table`; the page itself never scrolls sideways. Check at 375px, 768px and 1440px.

## 6. Lists

- Search filters as the person types (`SearchInput` + `useDebouncedValue`); no "Search" button.
- Filters are plain `<select>`s or a `Segmented`, in the `Toolbar`, to the right of search.
- Totals and counts are computed from the full filtered list, never from the current page.
- Empty result: `EmptyState` with one line saying why and one action.
- Row actions: at most two visible buttons per row (`Button size="sm"`), primary first; anything else behind the row's own detail view.

## 7. Wording

- Say what the user sees, not how it is built: never "SQLite", "PostgreSQL", "Java", "engine", "offline SQL", "wasm", "sync queue table", module numbers, ticket ids, "Wave 1", "Module 91", version strings.
- Labels are nouns ("Patients"), actions are verbs ("Register patient"). No marketing copy, no explanations of the system inside the app.
- English and French for every new string (follow the screen's existing translation mechanism).

## 8. Access

- A screen is listed in a role's menu only if that role uses it daily (`src/navigation/menus.ts`); who MAY open it is `roles` in `src/navigation/tabs.ts` (`canSeeTab`). A screen opened by a role that may not see it renders the "not authorised" panel. Never add role switches or links to another role's screens inside a screen.
