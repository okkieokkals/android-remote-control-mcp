package com.danielealbano.androidremotecontrolmcp.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.danielealbano.androidremotecontrolmcp.core.triggers.ActionDispatcher
import com.danielealbano.androidremotecontrolmcp.core.triggers.ActionRegistry
import com.danielealbano.androidremotecontrolmcp.core.triggers.AndroidTriggerEffects
import com.danielealbano.androidremotecontrolmcp.core.triggers.SwitchboardShortcutManager
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerBridge
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerEffects
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** Qualifier for the dedicated `switchboard_settings` Preferences DataStore. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SwitchboardSettingsDataStore

/** Qualifier for the scope that caches switchboard settings and fires triggers. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SwitchboardScope

private val Context.switchboardSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "switchboard_settings",
)

@Module
@InstallIn(SingletonComponent::class)
object SwitchboardDataStoreModule {
    @Provides
    @Singleton
    @SwitchboardSettingsDataStore
    fun provideSwitchboardSettingsDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.switchboardSettingsDataStore

    @Provides
    @Singleton
    @SwitchboardScope
    fun provideSwitchboardScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides
    @Singleton
    fun provideTriggerEffects(
        @ApplicationContext context: Context,
    ): TriggerEffects = AndroidTriggerEffects(context)

    /**
     * Assigns [TriggerBridge] and starts dynamic shortcuts the first time a dispatcher is needed,
     * including a cold start of the shortcut activity before application glue runs.
     */
    @Provides
    @Singleton
    fun provideActionDispatcher(
        registry: ActionRegistry,
        shortcuts: SwitchboardShortcutManager,
    ): ActionDispatcher {
        TriggerBridge.dispatcher = registry
        shortcuts.ensureStarted()
        return registry
    }
}

/** Hilt access for [com.danielealbano.androidremotecontrolmcp.core.triggers.ShortcutTriggerActivity]. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SwitchboardTriggerEntryPoint {
    fun actionDispatcher(): ActionDispatcher
}
