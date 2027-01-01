package dev.spojka.transit.billing

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference

/**
 * Tracks the currently foreground [Activity] via [Application.ActivityLifecycleCallbacks]
 * so [BillingGateway] can launch Google Play Billing sheets cleanly without leaking activities.
 */
object CurrentActivityHolder : Application.ActivityLifecycleCallbacks {

    @Volatile
    private var currentRef: WeakReference<Activity>? = null

    fun currentActivity(): Activity? = currentRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }

    override fun onActivityResumed(activity: Activity) {
        currentRef = WeakReference(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        if (currentRef?.get() === activity) {
            currentRef = null
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) {
        if (currentRef?.get() === activity) {
            currentRef = null
        }
    }
}
