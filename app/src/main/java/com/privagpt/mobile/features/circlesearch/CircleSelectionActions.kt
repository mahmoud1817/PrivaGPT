package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri

internal enum class CircleTextSearchOutcome { Empty, TooLong, Opened, Unavailable }

/** External search is an explicit action on the user's current query, never on a cached frame. */
internal fun dispatchCircleTextSearch(
    context: Context,
    query: String,
    provider: CircleSearchProvider,
): CircleTextSearchOutcome {
    if (PrivacyFirewall.deny("external_search")) return CircleTextSearchOutcome.Unavailable
    val clean = query.trim()
    if (clean.isBlank()) return CircleTextSearchOutcome.Empty
    val encoded = Uri.encode(clean)
    if (encoded.length > 6_000) {
        return CircleTextSearchOutcome.TooLong
    }
    val searchUri = Uri.parse(provider.queryPrefix + encoded)
    val appWebSearch = Intent(Intent.ACTION_WEB_SEARCH)
        .setPackage(provider.appPackage)
        .putExtra(SearchManager.QUERY, clean)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val webUrl = Intent(Intent.ACTION_VIEW, searchUri)
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val appSearchUrl = Intent(webUrl).setPackage(provider.appPackage)

    fun openIfSupported(intent: Intent): Boolean = runCatching {
        intent.resolveActivity(context.packageManager) != null && run {
            context.startActivity(intent)
            true
        }
    }.getOrDefault(false)

    // ACTION_WEB_SEARCH may treat a bare URL as navigation rather than a query.
    val isUrl = clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)
    val openedInApp = (!isUrl && openIfSupported(appWebSearch)) || openIfSupported(appSearchUrl)
    return if (openedInApp || openIfSupported(webUrl)) CircleTextSearchOutcome.Opened else CircleTextSearchOutcome.Unavailable
}
