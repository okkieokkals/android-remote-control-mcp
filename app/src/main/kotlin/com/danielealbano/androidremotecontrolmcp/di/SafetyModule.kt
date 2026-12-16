package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.core.safety.McpToolSafetyGate
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyApprovalNotifier
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyGateManager
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetySettingsProvider
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityServiceProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds the persisted switchboard settings as the gate's [SafetySettingsProvider].
 */
@Module
@InstallIn(SingletonComponent::class)
object SafetyModule {
    @Provides
    @Singleton
    fun provideSafetySettings(repository: SwitchboardSettingsRepository): SafetySettingsProvider = repository

    @Provides
    @Singleton
    fun provideSafetyGateManager(
        settings: SafetySettingsProvider,
        accessibility: AccessibilityServiceProvider,
        notifier: SafetyApprovalNotifier,
    ): SafetyGateManager =
        SafetyGateManager(
            settings = settings,
            getForegroundPackage = {
                accessibility.getCurrentPackageName()
                    ?: accessibility.getRootNode()?.packageName?.toString()
            },
            onNotifyApprovalNeeded = { approval, timeoutMs -> notifier.post(approval, timeoutMs) },
            onApprovalDismissed = notifier::cancel,
            canRequestApproval = notifier::canNotify,
        )

    @Provides
    @Singleton
    fun provideMcpToolSafetyGate(gate: SafetyGateManager): McpToolSafetyGate = McpToolSafetyGate.enforcing(gate)
}
