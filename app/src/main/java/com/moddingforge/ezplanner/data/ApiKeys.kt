package com.moddingforge.ezplanner.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Keys the user entered for price services. In a file of their own: never part of a backup made in
 * the app, and excluded from Android's cloud backup (see res/xml/backup_rules.xml).
 */
class ApiKeys(context: Context) {
    private val prefs = context.getSharedPreferences("api_keys", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(prefs.getString("eodhd", null).orEmpty())

    /** Key for eodhd.com, blank = none. */
    val eodhd: StateFlow<String> = state

    fun setEodhd(key: String) {
        prefs.edit { if (key.isBlank()) remove("eodhd") else putString("eodhd", key) }
        state.value = key
    }
}
