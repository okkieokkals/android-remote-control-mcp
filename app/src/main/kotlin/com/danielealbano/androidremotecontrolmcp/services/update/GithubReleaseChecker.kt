package com.danielealbano.androidremotecontrolmcp.services.update

import javax.inject.Inject
import javax.inject.Singleton

/** The tag and page URL of the latest published GitHub release. */
data class LatestRelease(
    val tagName: String,
    val htmlUrl: String,
)

/**
 * Fetches the latest published release of the project from the GitHub REST API.
 * This fork does not query upstream releases, so the implementation returns null.
 */
interface GithubReleaseChecker {
    /**
     * Returns the latest published release, or null when this build does not check for one.
     * This call NEVER throws.
     */
    suspend fun fetchLatestRelease(): LatestRelease?
}

@Singleton
class GithubReleaseCheckerImpl
    @Inject
    constructor() : GithubReleaseChecker {
        // Upstream danielealbano releases must never be offered as an install. This fork has no release feed.
        override suspend fun fetchLatestRelease(): LatestRelease? = null
    }
