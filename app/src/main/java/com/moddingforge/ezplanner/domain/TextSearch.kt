package com.moddingforge.ezplanner.domain

/** True if every word of [query] occurs somewhere in [texts], ignoring case. */
fun matchesSearch(query: String, texts: List<String?>): Boolean =
    query.trim().split(Regex("\\s+")).all { word -> texts.any { it?.contains(word, ignoreCase = true) == true } }
