package com.shilapi.xcertplay.projection

/**
 * Stable source identifiers persisted by the host.
 *
 * teplay only ships CarPlay. The string value is stored in preferences, so the constant keeps the
 * historical `"carplay"` value even though the project and packages were renamed.
 */
internal object ProjectionSourceIds {
    const val CARPLAY = "carplay"
}
