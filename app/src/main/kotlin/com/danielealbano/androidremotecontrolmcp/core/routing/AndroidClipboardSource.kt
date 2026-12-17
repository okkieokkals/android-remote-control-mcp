package com.danielealbano.androidremotecontrolmcp.core.routing

import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Best-effort clipboard read.
 *
 * From a background process Android often refuses `primaryClip` (the read returns null or throws).
 * That becomes null. The text itself is never logged.
 */
class AndroidClipboardSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : ClipboardSource {
        override fun readText(): String? =
            try {
                val manager = context.getSystemService(ClipboardManager::class.java) ?: return null
                val clip = manager.primaryClip ?: return null
                if (clip.itemCount <= 0) return null
                clip.getItemAt(0)?.text?.toString()
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Log.i(SWITCHBOARD_PUSH_TAG, "clipboard unreadable: ${e.javaClass.simpleName}")
                null
            }
    }
