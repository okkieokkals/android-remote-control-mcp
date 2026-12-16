package com.danielealbano.androidremotecontrolmcp.mcp.oauth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

/**
 * Runs [call] on the IO dispatcher and lets the caller read the response.
 *
 * OkHttp's async callback rethrows non-I/O failures on its own thread. A synchronous execute keeps
 * those on the caller's coroutine, and cancelling that coroutine cancels the call.
 */
suspend fun <T : Any> Call.awaitCancellable(read: (Response) -> T): T {
    val answer = AtomicReference<T>()
    try {
        coroutineScope {
            val canceller =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        cancel()
                    }
                }
            try {
                withContext(Dispatchers.IO) { execute().use { answer.set(read(it)) } }
            } catch (e: IOException) {
                ensureActive()
                throw e
            } finally {
                canceller.cancel()
            }
        }
    } catch (e: CancellationException) {
        if (answer.get() == null) throw e
    }
    return answer.get()
}
