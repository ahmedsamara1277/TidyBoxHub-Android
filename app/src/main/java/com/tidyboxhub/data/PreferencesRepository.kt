package com.tidyboxhub.data

import android.content.Context
import com.tidyboxhub.model.SortingRule
import com.tidyboxhub.model.UndoBatch
import com.tidyboxhub.model.rulesFromJson
import com.tidyboxhub.model.rulesToJson
import com.tidyboxhub.model.undoBatchesFromJson
import com.tidyboxhub.model.undoBatchesToJson

class PreferencesRepository(context: Context) {
    private val prefs = context.getSharedPreferences("tidyboxhub_prefs", Context.MODE_PRIVATE)

    fun loadRules(): List<SortingRule> {
        val json = prefs.getString(KEY_RULES, null) ?: return emptyList()
        return runCatching { rulesFromJson(json) }.getOrDefault(emptyList())
    }

    fun saveRules(rules: List<SortingRule>) {
        prefs.edit().putString(KEY_RULES, rulesToJson(rules)).apply()
    }

    fun loadUndoBatches(): List<UndoBatch> {
        val json = prefs.getString(KEY_UNDO, null) ?: return emptyList()
        return runCatching { undoBatchesFromJson(json) }.getOrDefault(emptyList())
    }

    fun saveUndoBatches(batches: List<UndoBatch>) {
        // Keep last 30 batches only
        val trimmed = batches.takeLast(30)
        prefs.edit().putString(KEY_UNDO, undoBatchesToJson(trimmed)).apply()
    }

    fun isDryRunDefault(): Boolean = prefs.getBoolean(KEY_DRY_RUN, true)

    fun setDryRunDefault(value: Boolean) {
        prefs.edit().putBoolean(KEY_DRY_RUN, value).apply()
    }

    companion object {
        private const val KEY_RULES = "sorting_rules_json"
        private const val KEY_UNDO = "undo_journal_json"
        private const val KEY_DRY_RUN = "dry_run_default"
    }
}
