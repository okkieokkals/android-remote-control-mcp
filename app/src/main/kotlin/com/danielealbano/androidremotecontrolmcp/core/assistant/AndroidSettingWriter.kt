package com.danielealbano.androidremotecontrolmcp.core.assistant

import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Level 2 write into Settings.System or Settings.Secure.
 * Throws or returns false when WRITE_SECURE_SETTINGS is missing.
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
                "system" -> Settings.System.putString(resolver, key, value)
                "secure" -> Settings.Secure.putString(resolver, key, value)
                else -> false
            }
        }
    }
