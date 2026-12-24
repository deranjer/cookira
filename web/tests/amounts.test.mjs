import assert from 'node:assert/strict'
import test from 'node:test'
import { adaptLine } from '../src/lib/amounts.ts'

// Mirrored in android/.../AmountAdapterTest.kt.
const scale = (factor, cases) => {
  for (const [line, expected] of cases) assert.equal(adaptLine(line, { factor, us: false }), expected)
}
const us = (cases) => {
  for (const [line, expected] of cases) assert.equal(adaptLine(line, { factor: 1, us: true }), expected)
}

test('doubles counts, fractions, ranges and metric amounts', () => scale(2, [
  ['284 g bread flour', '568 g bread flour'],
  ['1.1 g active dry yeast', '2.2 g active dry yeast'],
  ['1 1/2 cups rice', '3 cups rice'],
  ['½ red onion, thinly sliced', '1 red onion, thinly sliced'],
  ['2–3 Roma tomatoes, diced', '4–6 Roma tomatoes, diced'],
  ['1.68 lbs boneless chicken thighs', '3.36 lbs boneless chicken thighs'],
  ['juice of 1 lemon', 'juice of 2 lemon'],
  ['Eggs, 2', 'Eggs, 4'],
  ['Garlic, 2 large or 4 small cloves', 'Garlic, 4 large or 8 small cloves'],
  ['Pork chop, about 1/2 to 2/3 lb', 'Pork chop, about 1 to 1 1/3 lb'],
  ['1-1/2 cups milk', '3 cups milk'],
  ['1,500 g potatoes', '3000 g potatoes'],
  ['Salt, to taste', 'Salt, to taste'],
]))

test('halves and triples into measures a kitchen has', () => {
  scale(0.5, [
    ['1/3 cup warm water', '2 tbsp + 2 tsp warm water'],
    ['1/4 cup chopped pecans', '2 tbsp chopped pecans'],
    ['1 tablespoon butter', '1 1/2 tsp butter'],
    ['¼ tsp cayenne (optional)', '1/8 tsp cayenne (optional)'],
    ['3 eggs', '1 1/2 eggs'],
    ['7 g salt', '3.5 g salt'],
    ['0.3333333333333333 cup milk', '2 tbsp + 2 tsp milk'],
  ])
  scale(3, [['1 tsp cinnamon', '1 tbsp cinnamon'], ['2 tsp cumin', '2 tbsp cumin'], ['3/4 cup yogurt', '2 1/4 cups yogurt']])
})

test('scales every amount on a line but leaves sizes alone', () => scale(2, [
  ['400 g bread flour (about 3 1/3 cups)', '800 g bread flour (about 6 2/3 cups)'],
  ['1/4 cup (50 g) granulated sugar', '1/2 cup (100 g) granulated sugar'],
  ['1 tbsp neutral oil, plus 1 tbsp for cooking', '2 tbsp neutral oil, plus 2 tbsp for cooking'],
  ['3 tbsp lime juice (about 2 limes)', '6 tbsp lime juice (about 4 limes)'],
  ['1 (14 oz) can tomatoes', '2 (14 oz) can tomatoes'],
  ['1 14 oz block tofu', '2 14 oz block tofu'],
  ['2 cans tomatoes, 14 oz', '4 cans tomatoes, 14 oz'],
  ['6 packs (2-3 oz each) dried ramen noodles', '12 packs (2-3 oz each) dried ramen noodles'],
  ['3 sheets puff pastry, thawed (buy two 2-sheet boxes)', '6 sheets puff pastry, thawed (buy two 2-sheet boxes)'],
  ['12 oz brie, cut into 48 small pieces', '24 oz brie, cut into 48 small pieces'],
  ['1 cup 2% milk', '2 cups 2% milk'],
]))

test('marks amounts it cannot rewrite instead of leaving them unscaled', () => scale(2, [
  ['Galangal or ginger, 1 1/2-inch knob', '2 × Galangal or ginger, 1 1/2-inch knob'],
  ['14 oz can tomatoes', '2 × 14 oz can tomatoes'],
  ['One onion', '2 × One onion'],
  ['1/0 cup milk', '2 × 1/0 cup milk'],
]))

test('converts grams using the weight of a cup of that ingredient', () => us([
  ['284 g bread flour', '2 1/3 cups bread flour (284 g)'],
  ['176 g water', '3/4 cup water (176 g)'],
  ['1.1 g active dry yeast', '1/3 tsp active dry yeast (1.1 g)'],
  ['7 g salt', '1 1/4 tsp salt (7 g)'],
  ['6 g sugar', '1 1/2 tsp sugar (6 g)'],
  ['9 g olive oil', '2 1/4 tsp olive oil (9 g)'],
  ['113g unsalted butter, softened', '1/2 cup unsalted butter (113g), softened'],
  ['120–150 g raisins', '3/4–1 cup raisins (120–150 g)'],
  ['Bread flour, 240 g', 'Bread flour, 2 cups (240 g)'],
  ['250 ml milk', '1 cup milk (250 ml)'],
  ['1 l chicken stock', '4 1/4 cups chicken stock (1 l)'],
]))

test('falls back to pounds and ounces, and leaves unclear amounts alone', () => us([
  ['500 g chicken thighs', '1 lb 2 oz chicken thighs (500 g)'],
  ['1 kg beef chuck', '2 lb 3 oz beef chuck (1 kg)'],
  ['100 g cooked rice', '3 1/2 oz cooked rice (100 g)'],
  ['300 g chicken with honey', '10 1/2 oz chicken with honey (300 g)'],
  ['8 g kosher salt', '8 g kosher salt'],
  ['2 g saffron', '2 g saffron'],
  ['400 g bread flour (about 3 1/3 cups)', '400 g bread flour (about 3 1/3 cups)'],
  ['1/4 cup (50 g) granulated sugar', '1/4 cup (50 g) granulated sugar'],
  ['2 (400 g) cans tomatoes', '2 (400 g) cans tomatoes'],
  ['400 g can tomatoes', '400 g can tomatoes'],
  ['2 lb chicken', '2 lb chicken'],
]))

test('scales before converting', () => {
  assert.equal(adaptLine('284 g bread flour', { factor: 2, us: true }), '4 3/4 cups bread flour (568 g)')
  assert.equal(adaptLine('284 g bread flour', { factor: 1, us: false }), '284 g bread flour')
})
