package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.paritytech.polkadotapp.common.utils.progressStallReport.ReportAsText
import io.paritytech.polkadotapp.common.utils.progressStallReport.StallableRegion
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessRegionHandle

/** [detail] is for whoever looks into a failure: where it stopped and why, without anything about the user. */
data class MediaResult(val result: FeedResult, val detail: String?)

/** Remembers the last step a claim got to, also after the step was closed by an error. */
internal class ClaimProgress : StalenessRegionHandle {
    @Volatile
    var lastStep: String? = null
        private set

    override fun startRegion(region: StallableRegion): StalenessRegionHandle {
        (region as? ReportAsText)?.name?.let { lastStep = it }
        return this
    }

    override fun end() = Unit
}

internal enum class MediaStep(val label: String, val canQuoteErrors: Boolean) {
    // An error about the keys could quote them.
    KEYS("keys", canQuoteErrors = false),
    CHECK("check", canQuoteErrors = true),
    CLAIM("claim", canQuoteErrors = true),
    STORE("store", canQuoteErrors = true);

    fun timedOut(claimStep: String?): String = "${label(claimStep)}: timed out"

    fun failed(error: Throwable, claimStep: String?): String {
        val cause = generateSequence(error) { it.cause }.take(MAX_CAUSES).last()
        val message = cause.message?.takeIf { canQuoteErrors }?.replace(PRIVATE, "***")

        return listOfNotNull(label(claimStep), cause.javaClass.simpleName, message).joinToString(": ").take(MAX_DETAIL)
    }

    private fun label(claimStep: String?) = if (this == CLAIM && claimStep != null) "$label/$claimStep" else label

    private companion object {
        const val MAX_CAUSES = 20
        const val MAX_DETAIL = 200

        // Keys, accounts and hashes are long runs of letters and digits; paths and addresses have slashes.
        val PRIVATE = Regex("""\S*/\S*|0x[0-9a-fA-F]+|[0-9A-Za-z]{30,}""")
    }
}
