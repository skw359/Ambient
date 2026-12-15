package com.ambient.launcher.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.json.JSONException
import java.io.InputStream
import java.io.OutputStream

private object LauncherStateSerializer : Serializer<LauncherState> {
    override val defaultValue: LauncherState = LauncherState.initial()

    override suspend fun readFrom(input: InputStream): LauncherState = try {
        StateJson.decode(input.readBytes().decodeToString())
    } catch (e: JSONException) {
        throw CorruptionException("Unreadable launcher state", e)
    }

    override suspend fun writeTo(t: LauncherState, output: OutputStream) {
        output.write(StateJson.encode(t).encodeToByteArray())
    }
}

/** Single persisted document holding all launcher preferences. */
class LauncherStore(context: Context, private val scope: CoroutineScope) {
    private val store: DataStore<LauncherState> = DataStoreFactory.create(
        serializer = LauncherStateSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { LauncherState.initial() },
        scope = scope + Dispatchers.IO,
        produceFile = { context.dataStoreFile("launcher_state.json") },
    )

    /** Null until the file has been read (a few milliseconds after process start). */
    val state: StateFlow<LauncherState?> = store.data.stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun update(transform: (LauncherState) -> LauncherState) {
        store.updateData(transform)
    }

    fun launchUpdate(transform: (LauncherState) -> LauncherState) {
        scope.launch { update(transform) }
    }

    fun updatePrefs(transform: (Preferences) -> Preferences) = launchUpdate { it.updatePrefs(transform) }
}
