package com.danielealbano.androidremotecontrolmcp.services.update

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("GithubReleaseCheckerImpl")
class GithubReleaseCheckerImplTest {
    @Test
    fun `does not fetch or offer an upstream release`() =
        runTest {
            assertNull(GithubReleaseCheckerImpl().fetchLatestRelease())
        }
}
