package com.sureshsoudararajan.yaazh.core.ui

/**
 * Project metadata and links for Yaazh.
 * Upstream's default maintainer UPI handle (`sureshsoundararajan18@ptyes`) lives
 * in `gradle.properties` and can be overridden or cleared via `-PyaazhDeveloperUpiId=...`
 * or the `YAAZH_DEVELOPER_UPI_ID` environment variable for custom/fork builds.
 */
object ProjectMetadata {
    const val DEVELOPER_NAME = "Suresh Soundararajan"
    val DEVELOPER_UPI_ID: String = BuildConfig.DEVELOPER_UPI_ID
    const val SPONSOR_URL = "https://github.com/sponsors/sureshsoudararajan"
    const val REPOSITORY_GIT_URL = "git@github.com:sureshsoudararajan/Yaazh.git"
    const val REPOSITORY_URL = "https://github.com/sureshsoudararajan/Yaazh"
    const val BUG_REPORT_URL = "https://github.com/sureshsoudararajan/Yaazh/issues/new?template=bug_report.md"
    const val FEATURE_REQUEST_URL = "https://github.com/sureshsoudararajan/Yaazh/issues/new?template=feature_request.md"
    const val CONTRIBUTE_URL = "https://github.com/sureshsoudararajan/Yaazh/blob/main/CONTRIBUTING.md"
    const val LICENSE_NAME = "GNU GPL-3.0-or-later"
    const val LICENSE_URL = "https://github.com/sureshsoudararajan/Yaazh/blob/main/LICENSE"
}
