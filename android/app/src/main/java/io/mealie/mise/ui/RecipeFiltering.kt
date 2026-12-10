package io.mealie.mise.ui

import io.mealie.mise.data.local.CachedRecipeEntity

enum class RecipeSort(val label: String) {
    Name("A–Z"),
    Protein("Protein"),
    Calories("Calories"),
    Time("Fastest"),
    Rating("Top Rated"),
}

private val HOURS_RE = Regex("(\\d+)\\s*h", RegexOption.IGNORE_CASE)
private val MINUTES_RE = Regex("(\\d+)\\s*m", RegexOption.IGNORE_CASE)
private val INT_RE = Regex("(\\d+)")
private val NUM_RE = Regex("(\\d+(?:\\.\\d+)?)")
private val WHITESPACE_RE = Regex("\\s+")

fun parseMinutes(raw: String?): Int {
    if (raw.isNullOrBlank()) return 9999
    val h = HOURS_RE.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val m = MINUTES_RE.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    if (h > 0 || m > 0) return h * 60 + m
    return INT_RE.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 9999
}

fun parseNum(raw: String?): Double {
    if (raw.isNullOrBlank()) return 0.0
    return NUM_RE.find(raw)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
}

/**
 * Sorts with each key computed once per recipe (Schwartzian transform) instead of re-running the
 * regex parsers O(n log n) times inside the comparator.
 */
fun sortRecipes(list: List<CachedRecipeEntity>, sort: RecipeSort): List<CachedRecipeEntity> = when (sort) {
    RecipeSort.Name -> list.map { it to it.name.lowercase() }.sortedBy { it.second }.map { it.first }
    RecipeSort.Protein -> list.map { it to parseNum(it.protein) }.sortedByDescending { it.second }.map { it.first }
    RecipeSort.Calories -> list.map { r -> r to parseNum(r.calories).let { if (it <= 0) 99999.0 else it } }
        .sortedBy { it.second }.map { it.first }
    RecipeSort.Time -> list.map { it to parseMinutes(it.totalTime) }.sortedBy { it.second }.map { it.first }
    RecipeSort.Rating -> list.sortedByDescending { it.rating ?: 0f }
}

/** Order-preserving filter over a pre-sorted list. Tokens prefixed with `-` exclude matches. */
fun filterRecipes(sorted: List<CachedRecipeEntity>, query: String, quickFilter: String?): List<CachedRecipeEntity> {
    var list = sorted
    when (quickFilter) {
        "want-to-try" -> list = list.filter { it.wantToTry }
        "under30" -> list = list.filter { parseMinutes(it.totalTime) <= 30 }
        "top-rated" -> list = list.filter { (it.rating ?: 0f) >= 4f }
    }
    val tokens = query.trim().lowercase().split(WHITESPACE_RE).filter { it.isNotBlank() }
    if (tokens.isEmpty()) return list
    return list.filter { rec ->
        val hay = rec.searchIndex.ifEmpty {
            "${rec.name} ${rec.description.orEmpty()} ${rec.categoriesText} ${rec.tagsText}".lowercase()
        }
        tokens.all { tok ->
            if (tok.startsWith("-") && tok.length > 1) {
                !hay.contains(tok.substring(1))
            } else {
                hay.contains(tok)
            }
        }
    }
}
