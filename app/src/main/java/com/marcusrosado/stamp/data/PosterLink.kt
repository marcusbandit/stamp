package com.marcusrosado.stamp.data

/** The poster site. The only place its address is written. */
const val POSTER_SITE = "https://stamp.marcusrosado.com/"

/**
 * The link that opens the poster site on the user's own map. Everything it carries sits after
 * the #, which a browser keeps to itself and never sends to the site's server.
 */
object PosterLink {
    /**
     * The link for the places been to or lived in, by their shape ids, or null when there are
     * none. A place only wanted is left out. [language] is the app's, as a locale names it.
     */
    fun of(visits: Map<String, Visit>, language: String): String? {
        val ids = visits.filterValues { it.state.counts }.keys.sorted()
        if (ids.isEmpty()) return null
        return "$POSTER_SITE#p=${ids.joinToString(".")}&g=${twoLetters(language)}"
    }

    /** Java still gives three languages by their old codes, and a few have only three letters. */
    private fun twoLetters(language: String): String = when (val l = language.lowercase(java.util.Locale.ROOT)) {
        "iw" -> "he"
        "in" -> "id"
        "ji" -> "yi"
        else -> l.takeIf { it.length == 2 } ?: "en"
    }
}
