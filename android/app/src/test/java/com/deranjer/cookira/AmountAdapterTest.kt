package com.deranjer.cookira

import com.deranjer.cookira.ui.recipes.AmountAdapter
import org.junit.Assert.assertEquals
import org.junit.Test

/** Mirrors web/tests/amounts.test.mjs. */
class AmountAdapterTest {
    private fun scale(factor: Double, vararg cases: Pair<String, String>) =
        cases.forEach { (line, expected) -> assertEquals(expected, AmountAdapter.line(line, factor, us = false)) }

    private fun us(vararg cases: Pair<String, String>) =
        cases.forEach { (line, expected) -> assertEquals(expected, AmountAdapter.line(line, 1.0, us = true)) }

    @Test fun `doubles counts, fractions, ranges and metric amounts`() = scale(2.0,
        "284 g bread flour" to "568 g bread flour",
        "1.1 g active dry yeast" to "2.2 g active dry yeast",
        "1 1/2 cups rice" to "3 cups rice",
        "½ red onion, thinly sliced" to "1 red onion, thinly sliced",
        "2–3 Roma tomatoes, diced" to "4–6 Roma tomatoes, diced",
        "1.68 lbs boneless chicken thighs" to "3.36 lbs boneless chicken thighs",
        "juice of 1 lemon" to "juice of 2 lemon",
        "Eggs, 2" to "Eggs, 4",
        "Garlic, 2 large or 4 small cloves" to "Garlic, 4 large or 8 small cloves",
        "Pork chop, about 1/2 to 2/3 lb" to "Pork chop, about 1 to 1 1/3 lb",
        "1-1/2 cups milk" to "3 cups milk",
        "1,500 g potatoes" to "3000 g potatoes",
        "Salt, to taste" to "Salt, to taste",
    )

    @Test fun `halves and triples into measures a kitchen has`() {
        scale(0.5,
            "1/3 cup warm water" to "2 tbsp + 2 tsp warm water",
            "1/4 cup chopped pecans" to "2 tbsp chopped pecans",
            "1 tablespoon butter" to "1 1/2 tsp butter",
            "¼ tsp cayenne (optional)" to "1/8 tsp cayenne (optional)",
            "3 eggs" to "1 1/2 eggs",
            "7 g salt" to "3.5 g salt",
            "0.3333333333333333 cup milk" to "2 tbsp + 2 tsp milk",
        )
        scale(3.0,
            "1 tsp cinnamon" to "1 tbsp cinnamon",
            "2 tsp cumin" to "2 tbsp cumin",
            "3/4 cup yogurt" to "2 1/4 cups yogurt",
        )
    }

    @Test fun `scales every amount on a line but leaves sizes alone`() = scale(2.0,
        "400 g bread flour (about 3 1/3 cups)" to "800 g bread flour (about 6 2/3 cups)",
        "1/4 cup (50 g) granulated sugar" to "1/2 cup (100 g) granulated sugar",
        "1 tbsp neutral oil, plus 1 tbsp for cooking" to "2 tbsp neutral oil, plus 2 tbsp for cooking",
        "3 tbsp lime juice (about 2 limes)" to "6 tbsp lime juice (about 4 limes)",
        "1 (14 oz) can tomatoes" to "2 (14 oz) can tomatoes",
        "1 14 oz block tofu" to "2 14 oz block tofu",
        "2 cans tomatoes, 14 oz" to "4 cans tomatoes, 14 oz",
        "6 packs (2-3 oz each) dried ramen noodles" to "12 packs (2-3 oz each) dried ramen noodles",
        "3 sheets puff pastry, thawed (buy two 2-sheet boxes)" to "6 sheets puff pastry, thawed (buy two 2-sheet boxes)",
        "12 oz brie, cut into 48 small pieces" to "24 oz brie, cut into 48 small pieces",
        "1 cup 2% milk" to "2 cups 2% milk",
    )

    @Test fun `marks amounts it cannot rewrite`() = scale(2.0,
        "Galangal or ginger, 1 1/2-inch knob" to "2 × Galangal or ginger, 1 1/2-inch knob",
        "14 oz can tomatoes" to "2 × 14 oz can tomatoes",
        "One onion" to "2 × One onion",
        "1/0 cup milk" to "2 × 1/0 cup milk",
    )

    @Test fun `converts grams using the weight of a cup of that ingredient`() = us(
        "284 g bread flour" to "2 1/3 cups bread flour (284 g)",
        "176 g water" to "3/4 cup water (176 g)",
        "1.1 g active dry yeast" to "1/3 tsp active dry yeast (1.1 g)",
        "7 g salt" to "1 1/4 tsp salt (7 g)",
        "6 g sugar" to "1 1/2 tsp sugar (6 g)",
        "9 g olive oil" to "2 1/4 tsp olive oil (9 g)",
        "113g unsalted butter, softened" to "1/2 cup unsalted butter (113g), softened",
        "120–150 g raisins" to "3/4–1 cup raisins (120–150 g)",
        "Bread flour, 240 g" to "Bread flour, 2 cups (240 g)",
        "250 ml milk" to "1 cup milk (250 ml)",
        "1 l chicken stock" to "4 1/4 cups chicken stock (1 l)",
    )

    @Test fun `falls back to pounds and ounces and leaves unclear amounts alone`() = us(
        "500 g chicken thighs" to "1 lb 2 oz chicken thighs (500 g)",
        "1 kg beef chuck" to "2 lb 3 oz beef chuck (1 kg)",
        "100 g cooked rice" to "3 1/2 oz cooked rice (100 g)",
        "300 g chicken with honey" to "10 1/2 oz chicken with honey (300 g)",
        "8 g kosher salt" to "8 g kosher salt",
        "2 g saffron" to "2 g saffron",
        "400 g bread flour (about 3 1/3 cups)" to "400 g bread flour (about 3 1/3 cups)",
        "1/4 cup (50 g) granulated sugar" to "1/4 cup (50 g) granulated sugar",
        "2 (400 g) cans tomatoes" to "2 (400 g) cans tomatoes",
        "400 g can tomatoes" to "400 g can tomatoes",
        "2 lb chicken" to "2 lb chicken",
    )

    @Test fun `scales before converting`() {
        assertEquals("4 3/4 cups bread flour (568 g)", AmountAdapter.line("284 g bread flour", 2.0, us = true))
        assertEquals("284 g bread flour", AmountAdapter.line("284 g bread flour", 1.0, us = false))
    }
}
