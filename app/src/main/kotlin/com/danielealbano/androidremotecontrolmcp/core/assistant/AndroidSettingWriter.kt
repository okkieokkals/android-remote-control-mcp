package com.danielealbano.androidremotecontrolmcp.core.assistant

import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Level 2 write into Settings.System, Settings.Secure, or Settings.Global.
 * System writes need [Settings.System.canWrite]. Secure and Global need WRITE_SECURE_SETTINGS.
 */
fun interface AndroidSettingWriter {
    fun put(
        table: String,
        key: String,
        value: String,
    ): Boolean
}

@Singleton
class ContentResolverSettingWriter
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : AndroidSettingWriter {
        override fun put(
            table: String,
            key: String,
            value: String,
        ): Boolean {
            val resolver = context.contentResolver
            return when (table) {
                "system" -> {
                    if (!Settings.System.canWrite(context)) {
                        throw SecurityException(writeSettingsError(context.packageName))
                    }
                    Settings.System.putString(resolver, key, value)
                }
                "secure" -> Settings.Secure.putString(resolver, key, value)
                "global" -> Settings.Global.putString(resolver, key, value)
                else -> false
            }
        }
    }

internal const val WRITE_SETTINGS_DENIED: String =
    "Missing permission (grant WRITE_SETTINGS via adb shell appops set <pkg> WRITE_SETTINGS allow)"

/** Shown when Settings.System.canWrite is false. The package is the only variable. */
internal fun writeSettingsError(packageName: String): String =
    "WRITE_SETTINGS is not allowed. Grant with: adb shell appops set $packageName WRITE_SETTINGS allow"

/** Shown when Settings.Secure or Settings.Global refuses a write. */
internal fun writeSecureSettingsError(detail: String? = null): String {
    val base = "Missing permission (grant WRITE_SECURE_SETTINGS via ADB)"
    val extra = detail?.takeIf { it.isNotBlank() } ?: return base
    return "$base: $extra"
}
