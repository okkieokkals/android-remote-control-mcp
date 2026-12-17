package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.core.assistant.AndroidAssistantOpener
import com.danielealbano.androidremotecontrolmcp.core.assistant.AndroidSettingWriter
import com.danielealbano.androidremotecontrolmcp.core.assistant.AppSettingsStore
import com.danielealbano.androidremotecontrolmcp.core.assistant.AssistantOpener
import com.danielealbano.androidremotecontrolmcp.core.assistant.ContentResolverSettingWriter
import com.danielealbano.androidremotecontrolmcp.core.assistant.RepositoryAppSettings
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AssistantModule {
    @Binds
    @Singleton
    abstract fun bindAppSettings(impl: RepositoryAppSettings): AppSettingsStore

    @Binds
    @Singleton
    abstract fun bindAndroidSettings(impl: ContentResolverSettingWriter): AndroidSettingWriter

    @Binds
    @Singleton
    abstract fun bindAssistantOpener(impl: AndroidAssistantOpener): AssistantOpener
}
