package com.danielealbano.androidremotecontrolmcp.core.safety

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * True while any activity of this process is started.
 * Ask First uses this so an in-app approval card can wait when notifications are off.
 */
@Singleton
class AppUiVisibility
    @Inject
    constructor() : Application.ActivityLifecycleCallbacks {
        private val started = AtomicInteger(0)

        fun isInForeground(): Boolean = started.get() > 0

        override fun onActivityStarted(activity: Activity) {
            started.incrementAndGet()
        }

        override fun onActivityStopped(activity: Activity) {
            started.updateAndGet { count -> (count - 1).coerceAtLeast(0) }
        }

        override fun onActivityCreated(
            activity: Activity,
            savedInstanceState: Bundle?,
        ) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(
            activity: Activity,
            outState: Bundle,
        ) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }
