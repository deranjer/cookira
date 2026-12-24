package com.deranjer.cookira.ui.recipes

import com.deranjer.cookira.data.Recipe
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

/**
 * Scales and converts the amounts in ingredient lines. Works on display text, because most recipes
 * are free text and structured entries generate the same kind of line.
 * Port of (and kept in step with) web/src/lib/amounts.ts.
 */
object AmountAdapter {
    val SCALES = listOf(0.5 to "½×", 1.0 to "1×", 2.0 to "2×", 3.0 to "3×")

    /** [factor] 0.5 halves and 2 doubles; [us] shows grams and millilitres as cups, spoons, pounds and ounces. */
    fun line(line: String, factor: Double, us: Boolean): String {
        val text = if (factor == 1.0) line else scaleLine(line, factor)
        return if (us) toUs(text) else text
    }

    /** The recipe with its ingredient lines adjusted. Servings, steps and notes are left as written. */
    fun recipe(recipe: Recipe, factor: Double, us: Boolean): Recipe =
        if (factor == 1.0 && !us) recipe
        else recipe.copy(ingredients = recipe.ingredients.map { g -> g.copy(items = g.items.map { line(it, factor, us) }) })

    fun servings(servings: Int, factor: Double): String = fraction(servings * factor)

    // --- finding amounts ---

    private val GLYPHS = mapOf('½' to 1.0 / 2, '¼' to 1.0 / 4, '¾' to 3.0 / 4, '⅓' to 1.0 / 3, '⅔' to 2.0 / 3,
        '⅛' to 1.0 / 8, '⅜' to 3.0 / 8, '⅝' to 5.0 / 8, '⅞' to 7.0 / 8)
    private const val NUM = """(?:\d+(?:\s+|-)\d+/\d+|\d+/\d+|\d+\s?[½¼¾⅓⅔⅛⅜⅝⅞]|[½¼¾⅓⅔⅛⅜⅝⅞]|\d{1,3}(?:,\d{3})+|\d+(?:\.\d+)?|\.\d+)"""
    private const val UNIT = """teaspoons?|tsps?|tablespoons?|tbsps?|cups?|grams?|kilograms?|kgs?|g|millilit(?:er|re)s?|mls?|lit(?:er|re)s?|l|""" +
        """pounds?|lbs?|fluid ounces?|fl\.? ?oz|ounces?|oz|pints?|quarts?"""

    /** Not preceded by part of a word or number; not followed by "-inch", "%", "°", "9x13" or more digits. */
    private val AMOUNT = Regex(
        """(?<![\p{L}\d./,–—-])($NUM)(?:(\s*[-–—]\s*|\s+(?:to|or)\s+)($NUM))?""" +
            """(?!\d|[.,/]\d|\s+\d+/|\s*[%°"″]|\s*[-–—]\s*[\p{L}\d]|x\d)(?:(\s*)($UNIT)(?!\p{L}))?""",
        RegexOption.IGNORE_CASE,
    )
    private const val CONTAINER = "cans?|tins?|jars?|packages?|pkgs?|packs?|packets?|boxe?s?|bags?|bottles?|containers?|cartons?|blocks?|tubs?|tubes?"
    private val SIZED_CONTAINER = Regex("""^\.?\s*(?:$CONTAINER)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val COUNTED_CONTAINER = Regex("""^\s*(?:\p{L}+\s+)?(?:$CONTAINER)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val EACH = Regex("""^[^,;()]*\b(?:each|apiece)\b""", RegexOption.IGNORE_CASE)
    private val ADJACENT = Regex("""^\s*\(?\s*(?:about\s+)?$""", RegexOption.IGNORE_CASE)
    private val EQUIVALENT = Regex("""^\s*(?:about|around|roughly|approx|or\b|~|≈)""", RegexOption.IGNORE_CASE)
    private val LEAD = Regex(
        """(?:^|[,:(;]|\b(?:of|from|or|plus))\s*(?:(?:about|around|roughly|approximately|approx\.?)\s+|[~≈]\s*)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val AFTER_COMMA = Regex(""",\s*$""")
    private val SPELLED = Regex("""^(?:an?|one|two|three|four|five|six|seven|eight|nine|ten|twelve|half)\s""", RegexOption.IGNORE_CASE)
    private val HAS_NUMBER = Regex("""[\d½¼¾⅓⅔⅛⅜⅝⅞]""")
    private val NUMBER_SPLIT = Regex("""[\s/-]+""")

    /** [unit] is as written, blank for a plain count. */
    private class Amount(val start: Int, val end: Int, val low: Double, val high: Double?, val separator: String, val gap: String, val unit: String)

    private fun parse(text: String): Double {
        val s = text.trim().replace(",", "")
        GLYPHS[s.last()]?.let { return (s.dropLast(1).trim().toDoubleOrNull() ?: 0.0) + it }
        if ('/' !in s) return s.toDouble()
        val p = s.split(NUMBER_SPLIT).map { it.toDouble() }
        return if (p.size == 3) p[0] + p[1] / p[2] else p[0] / p[1]
    }

    private fun findAmounts(line: String): List<Amount> = AMOUNT.findAll(line).mapNotNull { m ->
        val low = parse(m.groupValues[1])
        val high = m.groupValues[3].takeIf { it.isNotEmpty() }?.let(::parse)
        if (listOf(low, high ?: 1.0).any { !it.isFinite() || it <= 0 }) null
        else Amount(m.range.first, m.range.last + 1, low, high, m.groupValues[2], m.groupValues[4], m.groupValues[5])
    }.toList()

    /** The text of the parenthesis [at] sits in, up to [at]; null outside one. */
    private fun parenBefore(line: String, at: Int): String? {
        val open = line.lastIndexOf('(', at)
        return if (open < 0 || ')' in line.substring(open, at)) null else line.substring(open + 1, at)
    }

    /** "6 packs (2–3 oz each)", "1 (14 oz) can", "1 14 oz can": a size, which stays put when the count changes. */
    private fun isSize(line: String, a: Amount, first: Amount): Boolean {
        val after = line.substring(a.end)
        if (EACH.containsMatchIn(after)) return true
        if (a.unit.isNotEmpty() && SIZED_CONTAINER.containsMatchIn(after)) return true
        if (a === first || first.unit.isNotEmpty()) return false
        if (ADJACENT.containsMatchIn(line.substring(first.end, a.start)) || COUNTED_CONTAINER.containsMatchIn(line.substring(first.end))) return true
        val inside = parenBefore(line, a.start)
        return inside != null && !EQUIVALENT.containsMatchIn(inside)
    }

    // --- formatting ---

    private val FRACTIONS = listOf(1.0 / 16 to "1/16", 1.0 / 8 to "1/8", 1.0 / 6 to "1/6", 1.0 / 4 to "1/4", 1.0 / 3 to "1/3", 3.0 / 8 to "3/8",
        1.0 / 2 to "1/2", 5.0 / 8 to "5/8", 2.0 / 3 to "2/3", 3.0 / 4 to "3/4", 5.0 / 6 to "5/6", 7.0 / 8 to "7/8")

    private fun near(a: Double, b: Double) = abs(a - b) < 0.004
    private fun isMultiple(value: Double, of: Double) = near(value / of, round(value / of))

    /** Has a measuring cup or a set of them: whole, quarters and thirds. */
    private fun isCupSize(cups: Double) = isMultiple(cups, 1.0 / 4) || isMultiple(cups, 1.0 / 3)

    private fun decimal(value: Double): String =
        BigDecimal.valueOf(value).setScale(if (value >= 10) 1 else 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private fun fraction(value: Double): String {
        val whole = floor(value + 0.004)
        if (near(value, whole)) return whole.toLong().toString()
        val f = FRACTIONS.firstOrNull { near(value - whole, it.first) } ?: return decimal(value)
        return (if (whole > 0) "${whole.toLong()} " else "") + f.second
    }

    private val TSP = mapOf("tsp" to 1.0, "tbsp" to 3.0, "cup" to 48.0)
    private val TEASPOON = Regex("teaspoons?|tsps?", RegexOption.IGNORE_CASE)
    private val TABLESPOON = Regex("tablespoons?|tbsps?", RegexOption.IGNORE_CASE)
    private val CUP = Regex("cups?", RegexOption.IGNORE_CASE)
    private val METRIC = Regex("g|grams?|k.*|m.*|l|lit.*", RegexOption.IGNORE_CASE)

    private fun spoonUnit(unit: String): String? = when {
        TEASPOON.matches(unit) -> "tsp"
        TABLESPOON.matches(unit) -> "tbsp"
        CUP.matches(unit) -> "cup"
        else -> null
    }

    private fun cups(n: Double, text: String = fraction(n)) = "$text ${if (n > 1.004) "cups" else "cup"}"

    /** An exact amount in the largest measure you would actually reach for: 1/6 cup is 2 tbsp + 2 tsp. */
    private fun spoons(tsp: Double, unit: String): String {
        if (tsp >= 11.99 && isCupSize(tsp / 48)) return cups(tsp / 48)
        if (tsp >= 2.99 && isMultiple(tsp / 3, 1.0 / 2)) return "${fraction(tsp / 3)} tbsp"
        if (tsp < 3) return "${fraction(tsp)} tsp"
        val tbsp = floor(tsp / 3)
        if (tsp < 48 && isMultiple(tsp, 1.0 / 4)) return "${tbsp.toInt()} tbsp + ${fraction(tsp - tbsp * 3)} tsp"
        return if (unit == "cup") cups(tsp / 48) else "${fraction(tsp / TSP.getValue(unit))} $unit"
    }

    private fun scaled(a: Amount, factor: Double): String {
        val low = a.low * factor
        val spoon = spoonUnit(a.unit)
        if (a.high == null && spoon != null) return spoons(low * TSP.getValue(spoon), spoon)
        val fmt: (Double) -> String = if (METRIC.matches(a.unit)) ::decimal else ::fraction
        val high = a.high?.times(factor)
        val number = if (high == null) fmt(low) else "${fmt(low)}${a.separator}${fmt(high)}"
        return if (spoon == "cup") cups(high ?: low, number) else number + a.gap + a.unit
    }

    // --- scaling ---

    private fun scaleLine(line: String, factor: Double): String {
        val amounts = findAmounts(line)
        val out = StringBuilder()
        var from = 0
        for (a in amounts) {
            // A bare number only counts as an amount where one is expected: "2 onions", "Eggs, 2", "juice of 1 lemon".
            val before = line.substring(0, a.start)
            val isAmount = a.unit.isNotEmpty() ||
                (LEAD.containsMatchIn(before) && (a === amounts[0] || !AFTER_COMMA.containsMatchIn(before)))
            if (!isAmount || isSize(line, a, amounts[0])) continue
            out.append(line, from, a.start).append(scaled(a, factor))
            from = a.end
        }
        if (from > 0) return out.append(line.substring(from)).toString()
        // An amount we can't safely rewrite ("Ginger, 1 1/2-inch knob") must not look already scaled.
        return if (HAS_NUMBER.containsMatchIn(line) || SPELLED.containsMatchIn(line.trim())) "${fraction(factor)} × $line" else line
    }

    // --- grams to US measures ---

    /** Grams per US cup, from King Arthur Baking's ingredient weight chart. Thin liquids not listed there use water. */
    private val GRAMS_PER_CUP = listOf(
        // Coarse and kosher salts vary twofold by brand, so only table salt is listed.
        120 to "flour|all-purpose flour|all purpose flour|ap flour|bread flour|cake flour|self-rising flour",
        113 to "whole wheat flour|whole-wheat flour|sprouted wheat flour",
        116 to "00 flour",
        106 to "rye flour|pastry flour",
        96 to "almond flour",
        128 to "coconut flour",
        142 to "rice flour",
        92 to "oat flour",
        163 to "semolina|semolina flour",
        112 to "cornstarch|corn starch",
        113 to "tapioca flour|tapioca starch",
        152 to "potato starch",
        138 to "cornmeal",
        198 to "sugar|granulated sugar|white sugar",
        190 to "superfine sugar|caster sugar",
        213 to "brown sugar|light brown sugar|dark brown sugar",
        113 to "powdered sugar|confectioners sugar|confectioners' sugar|icing sugar",
        336 to "honey",
        312 to "maple syrup|corn syrup",
        340 to "molasses|jam|preserves",
        226 to "butter|margarine|coconut oil|lard",
        184 to "shortening|vegetable shortening",
        198 to "oil|vegetable oil|canola oil|avocado oil|peanut oil|neutral oil|sesame oil|sunflower oil",
        200 to "olive oil|extra virgin olive oil|extra-virgin olive oil",
        227 to "water|milk|buttermilk|cream|heavy cream|whipping cream|heavy whipping cream|sour cream|cream cheese|yogurt|" +
            "greek yogurt|ricotta|stock|broth|chicken stock|chicken broth|beef stock|beef broth|vegetable stock|" +
            "vegetable broth|vinegar|white vinegar|rice vinegar|apple cider vinegar|wine|white wine|red wine|mayonnaise|" +
            "mayo",
        288 to "salt|table salt|fine salt",
        149 to "yeast|instant yeast|active dry yeast|dry yeast",
        192 to "baking powder",
        288 to "baking soda",
        224 to "vanilla|vanilla extract",
        84 to "cocoa|cocoa powder|unsweetened cocoa powder",
        170 to "chocolate chips",
        89 to "oats|rolled oats|old-fashioned oats|quick oats",
        198 to "rice|white rice|long grain rice|long-grain rice|jasmine rice|basmati rice",
        149 to "raisins",
        114 to "dried cranberries",
        113 to "chopped walnuts|walnuts",
        114 to "chopped pecans",
        105 to "pecans",
        142 to "almonds|peanuts|hazelnuts",
        113 to "cashews",
        86 to "sliced almonds",
        114 to "slivered almonds",
        270 to "peanut butter",
        232 to "tomato paste",
        142 to "sesame seeds",
        113 to "cheddar|cheddar cheese|mozzarella|mozzarella cheese",
        100 to "parmesan|parmesan cheese",
        114 to "feta|feta cheese",
        50 to "panko|panko breadcrumbs",
        112 to "breadcrumbs|bread crumbs",
    )
    private val DENSITY = GRAMS_PER_CUP.flatMap { (grams, names) -> names.split('|').map { it to grams.toDouble() } }.toMap()

    /** Words that don't change how much a cup weighs. Any other word ("kosher", "cooked") means the ingredient isn't one we know. */
    private val NEUTRAL = (
        "of the a organic plain fresh freshly unsalted salted softened melted cold cool chilled ice iced warm hot lukewarm tepid boiling " +
            "filtered whole skim unbleached unsweetened raw uncooked dry grated shredded sifted strong low-fat full-fat good quality"
        ).split(' ').toSet()
    private val SPACES = Regex("""\s+""")
    private val NAME = Regex("""^[^,;(]*""")

    private fun density(name: String): Double? {
        var words = name.lowercase().replace('’', '\'').split(SPACES).filter { it.isNotEmpty() }
        while (words.isNotEmpty()) {
            DENSITY[words.joinToString(" ")]?.let { return it }
            if (words[0] !in NEUTRAL) return null
            words = words.drop(1)
        }
        return null
    }

    private fun nearest(value: Double, step: Double) = floor(value / step + 0.5) * step

    /** The closest measuring-cup size: quarters or thirds. */
    private fun roundCup(n: Double): Double {
        val q = nearest(n, 1.0 / 4)
        val t = nearest(n, 1.0 / 3)
        return if (abs(q - n) <= abs(t - n)) q else t
    }

    /** Teaspoons rounded to measures a kitchen has; null when it is too little to measure. */
    private fun volume(low: Double, high: Double?): String? {
        val top = high ?: low
        // Under a cup, tablespoons are used when no cup size is close.
        val useCups = top >= 47 || (top >= 11.5 && abs(roundCup(top / 48) * 48 - top) / top < 0.05)
        val step: (Double) -> Double = when {
            useCups -> { n -> roundCup(n / 48) }
            top < 2.9 -> { n -> if (n < 0.19) 1.0 / 8 else roundCup(n) }
            else -> { n -> nearest(n / 3, 1.0 / 2) }
        }
        if (low < 0.1) return null
        val a = step(low)
        val b = step(top)
        if (a == 0.0) return null
        val number = if (near(a, b)) fraction(b) else "${fraction(a)}–${fraction(b)}"
        return if (useCups) cups(b, number) else "$number ${if (top < 2.9) "tsp" else "tbsp"}"
    }

    /** For ingredients without a known cup weight. Under half an ounce, grams are clearer. */
    private fun weight(low: Double, high: Double?): String? {
        val a = low / 28.3495
        if (a < 0.5) return null
        if (high != null) {
            val b = high / 28.3495
            val pounds = b >= 16
            val x = if (pounds) nearest(a / 16, 1.0 / 4) else nearest(a, 1.0 / 2)
            val y = if (pounds) nearest(b / 16, 1.0 / 4) else nearest(b, 1.0 / 2)
            if (x == 0.0) return null
            return "${if (near(x, y)) "" else "${fraction(x)}–"}${fraction(y)} ${if (pounds) "lb" else "oz"}"
        }
        if (a < 15.75) return "${fraction(nearest(a, if (a < 4) 1.0 / 4 else 1.0 / 2))} oz"
        val quarter = nearest(a / 16, 1.0 / 4)
        if (abs(quarter * 16 - a) / a < 0.02) return "${fraction(quarter)} lb"
        val oz = nearest(a, 1.0).toInt()
        return if (oz % 16 != 0) "${oz / 16} lb ${oz % 16} oz" else "${oz / 16} lb"
    }

    private fun toUs(line: String): String {
        val amounts = findAmounts(line)
        val a = amounts.firstOrNull() ?: return line
        // Lines that already give cups or spoons keep the author's own measure.
        if (!METRIC.matches(a.unit) || amounts.any { spoonUnit(it.unit) != null }) return line
        if (parenBefore(line, a.start) != null || isSize(line, a, a)) return line

        val before = line.substring(0, a.start)
        val after = line.substring(a.end).removePrefix(".")
        // The name follows the amount ("284 g bread flour, sifted") or comes before it ("Bread flour, 284 g").
        val following = NAME.find(after)!!.value.trimEnd()
        val name = following.trim().ifEmpty { before.split(',', ';', ':', '(')[0] }

        val u = a.unit.lowercase()
        val size = if (u[0] == 'k' || u[0] == 'l') 1000 else 1
        val low = a.low * size
        val high = a.high?.times(size)
        val result = if (u[0] == 'm' || u[0] == 'l') {
            volume(low / ML_PER_TSP, high?.div(ML_PER_TSP))
        } else {
            val grams = density(name)
            if (grams == null) weight(low, high) else volume(low / grams * 48, high?.let { it / grams * 48 })
        }
        if (result == null) return line
        return "$before$result$following (${line.substring(a.start, a.end)})${after.substring(following.length)}"
    }

    private const val ML_PER_TSP = 4.92892
}
