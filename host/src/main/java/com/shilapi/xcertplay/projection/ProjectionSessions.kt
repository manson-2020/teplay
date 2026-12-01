package com.shilapi.xcertplay.projection

/**
 * teplay hosts exactly one input source: CarPlay.
 *
 * The CarPlay transport is owned by `com.manson.teplay.CarPlayBackgroundSession` and adopted into
 * this runtime while it is alive, so the browser touch/media bridges keep one stable contract.
 * There is no provider registry, no source switching, no plugin and no synthetic/diagnostic source.
 */
internal val projectionSessions = ProjectionRuntime()

/**
 * Single initialization point called by the host activities.
 *
 * CarPlay is not a lazily opened provider: it is started by the foreground service and then
 * adopted, so nothing has to be registered up front.
 */
@Synchronized internal fun registerProjectionSources(context: android.content.Context) {
    context.applicationContext
}
