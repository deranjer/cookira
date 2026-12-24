import type { Recipe } from './api/types'

// Scales and converts the amounts in ingredient lines. Works on display text, because most
// recipes are free text and structured entries generate the same kind of line.
// Port of (and kept in step with) android/.../AmountAdapter.kt.

export interface AmountOptions {
  /** 0.5 halves, 2 doubles. */
  factor: number
  /** Show grams and millilitres as cups, spoons, pounds and ounces. */
  us: boolean
}

const GLYPHS: Record<string, number> = {
  '½': 1 / 2, '¼': 1 / 4, '¾': 3 / 4, '⅓': 1 / 3, '⅔': 2 / 3, '⅛': 1 / 8, '⅜': 3 / 8, '⅝': 5 / 8, '⅞': 7 / 8,
}
const NUM = '(?:\\d+(?:\\s+|-)\\d+/\\d+|\\d+/\\d+|\\d+\\s?[½¼¾⅓⅔⅛⅜⅝⅞]|[½¼¾⅓⅔⅛⅜⅝⅞]|\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?|\\.\\d+)'
const UNIT =
  'teaspoons?|tsps?|tablespoons?|tbsps?|cups?|grams?|kilograms?|kgs?|g|millilit(?:er|re)s?|mls?|lit(?:er|re)s?|l|' +
  'pounds?|lbs?|fluid ounces?|fl\\.? ?oz|ounces?|oz|pints?|quarts?'
// Not preceded by part of a word or number; not followed by "-inch", "%", "°", "9x13" or more digits.
const AMOUNT = new RegExp(
  `(?<![\\p{L}\\d./,–—-])(${NUM})(?:(\\s*[-–—]\\s*|\\s+(?:to|or)\\s+)(${NUM}))?` +
    `(?!\\d|[.,/]\\d|\\s+\\d+/|\\s*[%°"″]|\\s*[-–—]\\s*[\\p{L}\\d]|x\\d)(?:(\\s*)(${UNIT})(?!\\p{L}))?`,
  'giu',
)
const CONTAINER = 'cans?|tins?|jars?|packages?|pkgs?|packs?|packets?|boxe?s?|bags?|bottles?|containers?|cartons?|blocks?|tubs?|tubes?'
const SIZED_CONTAINER = new RegExp(`^\\.?\\s*(?:${CONTAINER})(?!\\p{L})`, 'iu')
const COUNTED_CONTAINER = new RegExp(`^\\s*(?:\\p{L}+\\s+)?(?:${CONTAINER})(?!\\p{L})`, 'iu')
const LEAD = /(?:^|[,:(;]|\b(?:of|from|or|plus))\s*(?:(?:about|around|roughly|approximately|approx\.?)\s+|[~≈]\s*)?$/i
const SPELLED = /^(?:an?|one|two|three|four|five|six|seven|eight|nine|ten|twelve|half)\s/i
const HAS_NUMBER = /[\d½¼¾⅓⅔⅛⅜⅝⅞]/

interface Amount {
  start: number
  end: number
  low: number
  high?: number
  separator: string
  gap: string
  /** The unit as written, '' for a plain count. */
  unit: string
}

function parse(text: string): number {
  const s = text.trim().replace(/,/g, '')
  const glyph = GLYPHS[s[s.length - 1]]
  if (glyph !== undefined) return Number(s.slice(0, -1).trim()) + glyph
  if (!s.includes('/')) return Number(s)
  const p = s.split(/[\s/-]+/).map(Number)
  return p.length === 3 ? p[0] + p[1] / p[2] : p[0] / p[1]
}

function findAmounts(line: string): Amount[] {
  const out: Amount[] = []
  for (const m of line.matchAll(AMOUNT)) {
    const low = parse(m[1])
    const high = m[3] === undefined ? undefined : parse(m[3])
    if (![low, high ?? 1].every((n) => Number.isFinite(n) && n > 0)) continue
    out.push({ start: m.index, end: m.index + m[0].length, low, high, separator: m[2] ?? '', gap: m[4] ?? '', unit: m[5] ?? '' })
  }
  return out
}

/** The text of the parenthesis `at` sits in, up to `at`; null outside one. */
function parenBefore(line: string, at: number): string | null {
  const open = line.lastIndexOf('(', at)
  return open < 0 || line.slice(open, at).includes(')') ? null : line.slice(open + 1, at)
}

/** "6 packs (2–3 oz each)", "1 (14 oz) can", "1 14 oz can": a size, which stays put when the count changes. */
function isSize(line: string, a: Amount, first: Amount): boolean {
  const after = line.slice(a.end)
  if (/^[^,;()]*\b(?:each|apiece)\b/i.test(after)) return true
  if (a.unit && SIZED_CONTAINER.test(after)) return true
  if (a === first || first.unit) return false
  const between = line.slice(first.end, a.start)
  if (/^\s*\(?\s*(?:about\s+)?$/i.test(between) || COUNTED_CONTAINER.test(line.slice(first.end))) return true
  const inside = parenBefore(line, a.start)
  return inside !== null && !/^\s*(?:about|around|roughly|approx|or\b|~|≈)/i.test(inside)
}

// ---------------------------------------------------------------- formatting

const FRACTIONS: [number, string][] = [
  [1 / 16, '1/16'], [1 / 8, '1/8'], [1 / 6, '1/6'], [1 / 4, '1/4'], [1 / 3, '1/3'], [3 / 8, '3/8'], [1 / 2, '1/2'],
  [5 / 8, '5/8'], [2 / 3, '2/3'], [3 / 4, '3/4'], [5 / 6, '5/6'], [7 / 8, '7/8'],
]
const near = (a: number, b: number) => Math.abs(a - b) < 0.004
const isMultiple = (value: number, of: number) => near(value / of, Math.round(value / of))
/** Has a measuring cup or a set of them: whole, quarters and thirds. */
const isCupSize = (cups: number) => isMultiple(cups, 1 / 4) || isMultiple(cups, 1 / 3)

function decimal(value: number): string {
  return String(Number(value.toFixed(value >= 10 ? 1 : 2)))
}

function fraction(value: number): string {
  const whole = Math.floor(value + 0.004)
  if (near(value, whole)) return String(whole)
  const f = FRACTIONS.find(([n]) => near(value - whole, n))
  return f ? `${whole ? `${whole} ` : ''}${f[1]}` : decimal(value)
}

const TSP: Record<string, number> = { tsp: 1, tbsp: 3, cup: 48 }
function spoonUnit(unit: string): string | undefined {
  const u = unit.toLowerCase()
  if (/^(teaspoons?|tsps?)$/.test(u)) return 'tsp'
  if (/^(tablespoons?|tbsps?)$/.test(u)) return 'tbsp'
  return /^cups?$/.test(u) ? 'cup' : undefined
}
const isMetric = (unit: string) => /^(g|grams?|k.*|m.*|l|lit.*)$/i.test(unit)
const cups = (n: number, text = fraction(n)) => `${text} ${n > 1.004 ? 'cups' : 'cup'}`

/** An exact amount in the largest measure you would actually reach for: 1/6 cup is 2 tbsp + 2 tsp. */
function spoons(tsp: number, unit: string): string {
  if (tsp >= 11.99 && isCupSize(tsp / 48)) return cups(tsp / 48)
  if (tsp >= 2.99 && isMultiple(tsp / 3, 1 / 2)) return `${fraction(tsp / 3)} tbsp`
  if (tsp < 3) return `${fraction(tsp)} tsp`
  const tbsp = Math.floor(tsp / 3)
  if (tsp < 48 && isMultiple(tsp, 1 / 4)) return `${tbsp} tbsp + ${fraction(tsp - tbsp * 3)} tsp`
  return unit === 'cup' ? cups(tsp / 48) : `${fraction(tsp / TSP[unit])} ${unit}`
}

function scaled(a: Amount, factor: number): string {
  const low = a.low * factor
  const spoon = spoonUnit(a.unit)
  if (a.high === undefined && spoon) return spoons(low * TSP[spoon], spoon)
  const fmt = isMetric(a.unit) ? decimal : fraction
  const high = a.high === undefined ? undefined : a.high * factor
  const number = high === undefined ? fmt(low) : `${fmt(low)}${a.separator}${fmt(high)}`
  if (spoon === 'cup') return cups(high ?? low, number)
  return number + a.gap + a.unit
}

// ---------------------------------------------------------------- scaling

function scaleLine(line: string, factor: number): string {
  const amounts = findAmounts(line)
  let out = ''
  let from = 0
  let changed = false
  for (const a of amounts) {
    // A bare number only counts as an amount where one is expected: "2 onions", "Eggs, 2", "juice of 1 lemon".
    const before = line.slice(0, a.start)
    const isAmount = a.unit !== '' || (LEAD.test(before) && (a === amounts[0] || !/,\s*$/.test(before)))
    if (!isAmount || isSize(line, a, amounts[0])) continue
    out += line.slice(from, a.start) + scaled(a, factor)
    from = a.end
    changed = true
  }
  if (changed) return out + line.slice(from)
  // An amount we can't safely rewrite ("Ginger, 1 1/2-inch knob") must not look already scaled.
  return HAS_NUMBER.test(line) || SPELLED.test(line.trim()) ? `${fraction(factor)} × ${line}` : line
}

// ---------------------------------------------------------------- grams to US measures

/** Grams per US cup, from King Arthur Baking's ingredient weight chart. Thin liquids not listed there use water. */
const GRAMS_PER_CUP: [number, string][] = [
  [120, 'flour|all-purpose flour|all purpose flour|ap flour|bread flour|cake flour|self-rising flour'],
  [113, 'whole wheat flour|whole-wheat flour|sprouted wheat flour'],
  [116, '00 flour'], [106, 'rye flour|pastry flour'], [96, 'almond flour'], [128, 'coconut flour'], [142, 'rice flour'],
  [92, 'oat flour'], [163, 'semolina|semolina flour'], [112, 'cornstarch|corn starch'], [113, 'tapioca flour|tapioca starch'],
  [152, 'potato starch'], [138, 'cornmeal'],
  [198, 'sugar|granulated sugar|white sugar'], [190, 'superfine sugar|caster sugar'],
  [213, 'brown sugar|light brown sugar|dark brown sugar'], [113, 'powdered sugar|confectioners sugar|confectioners\' sugar|icing sugar'],
  [336, 'honey'], [312, 'maple syrup|corn syrup'], [340, 'molasses|jam|preserves'],
  [226, 'butter|margarine|coconut oil|lard'], [184, 'shortening|vegetable shortening'],
  [198, 'oil|vegetable oil|canola oil|avocado oil|peanut oil|neutral oil|sesame oil|sunflower oil'],
  [200, 'olive oil|extra virgin olive oil|extra-virgin olive oil'],
  [227, 'water|milk|buttermilk|cream|heavy cream|whipping cream|heavy whipping cream|sour cream|cream cheese|yogurt|greek yogurt|ricotta|' +
    'stock|broth|chicken stock|chicken broth|beef stock|beef broth|vegetable stock|vegetable broth|vinegar|white vinegar|rice vinegar|apple cider vinegar|wine|white wine|red wine|mayonnaise|mayo'],
  // Coarse and kosher salts vary twofold by brand, so only table salt is listed.
  [288, 'salt|table salt|fine salt'], [149, 'yeast|instant yeast|active dry yeast|dry yeast'],
  [192, 'baking powder'], [288, 'baking soda'], [224, 'vanilla|vanilla extract'],
  [84, 'cocoa|cocoa powder|unsweetened cocoa powder'], [170, 'chocolate chips'],
  [89, 'oats|rolled oats|old-fashioned oats|quick oats'], [198, 'rice|white rice|long grain rice|long-grain rice|jasmine rice|basmati rice'],
  [149, 'raisins'], [114, 'dried cranberries'], [113, 'chopped walnuts|walnuts'], [114, 'chopped pecans'], [105, 'pecans'],
  [142, 'almonds|peanuts|hazelnuts'], [113, 'cashews'], [86, 'sliced almonds'], [114, 'slivered almonds'],
  [270, 'peanut butter'], [232, 'tomato paste'], [142, 'sesame seeds'],
  [113, 'cheddar|cheddar cheese|mozzarella|mozzarella cheese'], [100, 'parmesan|parmesan cheese'], [114, 'feta|feta cheese'],
  [50, 'panko|panko breadcrumbs'], [112, 'breadcrumbs|bread crumbs'],
]
const DENSITY = new Map(GRAMS_PER_CUP.flatMap(([grams, names]) => names.split('|').map((n) => [n, grams] as const)))
/** Words that don't change how much a cup weighs. Any other word ("kosher", "cooked") means the ingredient isn't one we know. */
const NEUTRAL = new Set(
  ('of the a organic plain fresh freshly unsalted salted softened melted cold cool chilled ice iced warm hot lukewarm tepid boiling ' +
    'filtered whole skim unbleached unsweetened raw uncooked dry grated shredded sifted strong low-fat full-fat good quality').split(' '),
)

function density(name: string): number | undefined {
  let words = name.toLowerCase().replace(/’/g, "'").split(/\s+/).filter(Boolean)
  for (; words.length; words = words.slice(1)) {
    const grams = DENSITY.get(words.join(' '))
    if (grams !== undefined) return grams
    if (!NEUTRAL.has(words[0])) return undefined
  }
  return undefined
}

const round = (value: number, step: number) => Math.round(value / step) * step
/** The closest measuring-cup size: quarters or thirds. */
function roundCup(n: number): number {
  const [q, t] = [round(n, 1 / 4), round(n, 1 / 3)]
  return Math.abs(q - n) <= Math.abs(t - n) ? q : t
}

/** Rounded to measures a kitchen has; null when it is too little to measure. */
function volume(low: number, high?: number): string | null {
  const top = high ?? low
  const cup = roundCup(top / 48)
  let [step, unit]: [(n: number) => number, string] = [(n) => round(n / 3, 1 / 2), 'tbsp']
  // Under a cup, tablespoons are used when no cup size is close.
  if (top >= 47 || (top >= 11.5 && Math.abs(cup * 48 - top) / top < 0.05)) [step, unit] = [(n) => roundCup(n / 48), 'cup']
  else if (top < 2.9) [step, unit] = [(n) => (n < 0.19 ? 1 / 8 : roundCup(n)), 'tsp']
  if (low < 0.1) return null
  const [a, b] = [step(low), step(top)]
  if (a === 0) return null
  const number = near(a, b) ? fraction(b) : `${fraction(a)}–${fraction(b)}`
  return unit === 'cup' ? cups(b, number) : `${number} ${unit}`
}

/** For ingredients without a known cup weight. Under half an ounce, grams are clearer. */
function weight(low: number, high?: number): string | null {
  const [a, b] = [low / 28.3495, (high ?? low) / 28.3495]
  if (a < 0.5) return null
  if (high !== undefined) {
    const [div, step, unit] = b >= 16 ? [16, 1 / 4, 'lb'] : [1, 1 / 2, 'oz']
    const [x, y] = [round(a / div, step), round(b / div, step)]
    if (x === 0) return null
    return `${near(x, y) ? '' : `${fraction(x)}–`}${fraction(y)} ${unit}`
  }
  if (a < 15.75) return `${fraction(round(a, a < 4 ? 1 / 4 : 1 / 2))} oz`
  const quarter = round(a / 16, 1 / 4)
  if (Math.abs(quarter * 16 - a) / a < 0.02) return `${fraction(quarter)} lb`
  const oz = Math.round(a)
  return oz % 16 ? `${Math.floor(oz / 16)} lb ${oz % 16} oz` : `${oz / 16} lb`
}

function toUs(line: string): string {
  const amounts = findAmounts(line)
  const a = amounts[0]
  // Lines that already give cups or spoons keep the author's own measure.
  if (!a || !isMetric(a.unit) || amounts.some((o) => spoonUnit(o.unit))) return line
  if (parenBefore(line, a.start) !== null || isSize(line, a, a)) return line

  const before = line.slice(0, a.start)
  const after = line.slice(a.end).replace(/^\./, '')
  // The name follows the amount ("284 g bread flour, sifted") or comes before it ("Bread flour, 284 g").
  const following = /^[^,;(]*/.exec(after)![0].trimEnd()
  const name = following.trim() || before.split(/[,;:(]/)[0]

  const u = a.unit.toLowerCase()
  const size = /^(k|l)/.test(u) ? 1000 : 1
  const [low, high] = [a.low * size, a.high === undefined ? undefined : a.high * size]
  let result: string | null
  if (/^(m|l)/.test(u)) {
    const perTsp = 4.92892
    result = volume(low / perTsp, high && high / perTsp)
  } else {
    const grams = density(name)
    result = grams ? volume((low / grams) * 48, high && (high / grams) * 48) : weight(low, high)
  }
  if (result === null) return line
  return `${before}${result}${following} (${line.slice(a.start, a.end)})${after.slice(following.length)}`
}

// ---------------------------------------------------------------- public API

export function adaptLine(line: string, { factor, us }: AmountOptions): string {
  const text = factor === 1 ? line : scaleLine(line, factor)
  return us ? toUs(text) : text
}

/** The recipe with its ingredient lines and servings adjusted. Steps and notes are left as written. */
export function adaptRecipe(recipe: Recipe, options: AmountOptions): Recipe {
  if (options.factor === 1 && !options.us) return recipe
  return {
    ...recipe,
    ingredients: recipe.ingredients.map((g) => ({ ...g, items: g.items.map((item) => adaptLine(item, options)) })),
  }
}

export function formatServings(servings: number, factor: number): string {
  return servings ? fraction(servings * factor) : ''
}

export const SCALES: { factor: number; label: string }[] = [
  { factor: 0.5, label: '½×' }, { factor: 1, label: '1×' }, { factor: 2, label: '2×' }, { factor: 3, label: '3×' },
]
