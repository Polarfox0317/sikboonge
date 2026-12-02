package io.github.polarfox0317.sikboonge.ui.state

import android.content.Context

object PlaylistPreferences {
    fun loadStartMode(context: Context): PlaylistStartMode =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            .getString(KEY_START_MODE, PlaylistStartMode.Restart.name)
            ?.let { value -> PlaylistStartMode.entries.firstOrNull { it.name == value } }
            ?: PlaylistStartMode.Restart

    fun saveStartMode(context: Context, value: PlaylistStartMode) {
        check(context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_START_MODE, value.name).commit())
    }

    fun loadMissingItemPolicy(context: Context): PlaylistMissingItemPolicy =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MISSING_POLICY, PlaylistMissingItemPolicy.KeepUnavailable.name)
            ?.let { value -> PlaylistMissingItemPolicy.entries.firstOrNull { it.name == value } }
            ?: PlaylistMissingItemPolicy.KeepUnavailable

    fun saveMissingItemPolicy(context: Context, value: PlaylistMissingItemPolicy) {
        check(context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_MISSING_POLICY, value.name).commit())
    }

    private const val FILE_NAME = "playlist_preferences"
    private const val KEY_START_MODE = "start_mode"
    private const val KEY_MISSING_POLICY = "missing_item_policy"
}
