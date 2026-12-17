package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.core.routing.AccessibilityScreenSource
import com.danielealbano.androidremotecontrolmcp.core.routing.AndroidClipboardSource
import com.danielealbano.androidremotecontrolmcp.core.routing.AndroidPushLogger
import com.danielealbano.androidremotecontrolmcp.core.routing.ClipboardSource
import com.danielealbano.androidremotecontrolmcp.core.routing.DualLaneDispatcher
import com.danielealbano.androidremotecontrolmcp.core.routing.PushLogger
import com.danielealbano.androidremotecontrolmcp.core.routing.ScreenPush
import com.danielealbano.androidremotecontrolmcp.core.routing.ScreenSnapshotSource
import com.danielealbano.androidremotecontrolmcp.core.routing.SwitchboardPush
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import javax.inject.Qualifier
import javax.inject.Singleton

/** Outbound client for [DualLaneDispatcher]. No logging plugin: it would print bearer tokens. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PushHttpClient

private const val PUSH_REQUEST_TIMEOUT_MS: Long = 30_000L
private const val PUSH_CONNECT_TIMEOUT_MS: Long = 10_000L

@Module
@InstallIn(SingletonComponent::class)
abstract class SwitchboardPushModule {
    @Binds
    abstract fun bindScreenSource(impl: AccessibilityScreenSource): ScreenSnapshotSource

    @Binds
    abstract fun bindClipboard(impl: AndroidClipboardSource): ClipboardSource

    @Binds
    @Singleton
    abstract fun bindPushLogger(impl: AndroidPushLogger): PushLogger

    @Binds
    abstract fun bindScreenPush(impl: SwitchboardPush): ScreenPush

    companion object {
        @Provides
        @Singleton
        @PushHttpClient
        fun providePushHttpClient(): HttpClient =
            HttpClient(OkHttp) {
                expectSuccess = false
                install(HttpTimeout) {
                    requestTimeoutMillis = PUSH_REQUEST_TIMEOUT_MS
                    connectTimeoutMillis = PUSH_CONNECT_TIMEOUT_MS
                    socketTimeoutMillis = PUSH_REQUEST_TIMEOUT_MS
                }
            }

        @Provides
        @Singleton
        fun provideDualLaneDispatcher(
            @PushHttpClient http: HttpClient,
        ): DualLaneDispatcher = DualLaneDispatcher(http)
    }
}
