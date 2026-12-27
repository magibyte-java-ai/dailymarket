/* Delivery zones: postcode range parsing and overlap checks (Admin › Delivery, and the mock API's save validation). */

export type Range = [number, number];

/** "50000-50999, 55000–55999, 47301" → [[50000,50999],[55000,55999],[47301,47301]]. Postcodes are 5 digits. */
export function parseRanges(text: string): { ranges: Range[]; error?: string } {
  const parts = text.split(/[,;\n]/).map((s) => s.trim()).filter(Boolean);
  if (!parts.length) return { ranges: [], error: "Add at least one postcode range." };
  const ranges: Range[] = [];
  for (const part of parts) {
    const m = /^(\d{5})(?:\s*[-–]\s*(\d{5}))?$/.exec(part);
    if (!m) return { ranges, error: `“${part}” isn't a postcode or range (e.g. 50000-50999).` };
    const a = Number(m[1]);
    const b = Number(m[2] ?? m[1]);
    if (b < a) return { ranges, error: `“${part}”: the end must not be lower than the start.` };
    ranges.push([a, b]);
  }
  return { ranges };
}

const pad = (n: number) => String(n).padStart(5, "0");
export const formatRanges = (ranges: Range[]) => ranges.map(([a, b]) => (a === b ? pad(a) : `${pad(a)}-${pad(b)}`)).join(", ");

export const rangesOverlap = ([a1, b1]: Range, [a2, b2]: Range) => a1 <= b2 && a2 <= b1;

export interface Overlap {
  a: string;
  b: string;
  /** the shared postcodes */
  from: number;
  to: number;
}

/** Every pair of ranges that share postcodes, across zones and inside one zone. A postcode must map to exactly one zone. */
export function findOverlaps(zones: { id: string; ranges: Range[] }[]): Overlap[] {
  const flat = zones.flatMap((z) => z.ranges.map((r) => ({ id: z.id, r })));
  const out: Overlap[] = [];
  for (let i = 0; i < flat.length; i++) {
    for (let j = i + 1; j < flat.length; j++) {
      const x = flat[i];
      const y = flat[j];
      if (rangesOverlap(x.r, y.r)) out.push({ a: x.id, b: y.id, from: Math.max(x.r[0], y.r[0]), to: Math.min(x.r[1], y.r[1]) });
    }
  }
  return out;
}

export function overlapMessage(o: Overlap): string {
  const span = o.from === o.to ? pad(o.from) : `${pad(o.from)}–${pad(o.to)}`;
  return o.a === o.b ? `Zone ${o.a} lists postcodes ${span} twice.` : `Zones ${o.a} and ${o.b} both cover ${span}.`;
}
