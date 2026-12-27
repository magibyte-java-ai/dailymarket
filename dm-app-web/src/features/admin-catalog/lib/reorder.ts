/* List reordering for banners and FAQ (up/down buttons and drag and drop). Pure: always returns a new array. */

/** Moves the item at `from` to `to`. Out-of-range indexes return the list unchanged. */
export function moveItem<T>(list: readonly T[], from: number, to: number): T[] {
  if (from === to || from < 0 || to < 0 || from >= list.length || to >= list.length) return [...list];
  const next = [...list];
  const [item] = next.splice(from, 1);
  next.splice(to, 0, item);
  return next;
}

/** Up (-1) or down (+1) by one place. */
export const moveBy = <T>(list: readonly T[], index: number, delta: -1 | 1) => moveItem(list, index, index + delta);

/** Puts items in the order of `ids`; items not listed keep their relative order at the end. */
export function applyOrder<T extends { id: string }>(items: readonly T[], ids: readonly string[]): T[] {
  const pos = new Map(ids.map((id, i) => [id, i]));
  return items
    .map((item, i) => ({ item, i }))
    .sort((x, y) => (pos.get(x.item.id) ?? ids.length + x.i) - (pos.get(y.item.id) ?? ids.length + y.i))
    .map((x) => x.item);
}

/** sort = 1, 2, 3… in list order. */
export const renumber = <T extends { sort?: number }>(items: readonly T[]): T[] => items.map((x, i) => ({ ...x, sort: i + 1 }));
