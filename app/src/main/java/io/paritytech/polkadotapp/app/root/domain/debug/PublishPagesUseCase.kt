package io.paritytech.polkadotapp.app.root.domain.debug

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.FeedResult
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.PublicMediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/** Stores the web pages bundled in debug builds on the Bulletin chain. Each file is named after its address there. */
class PublishPagesUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaStore: PublicMediaStore,
) {
    fun hasPages(): Boolean = pageNames().isNotEmpty()

    /** @return the links of the stored pages. Storing a page that is already there changes nothing. */
    suspend operator fun invoke(): Result<List<String>> = withContext(Dispatchers.IO) {
        runCancellableCatching {
            pageNames().map { name ->
                val page = context.assets.open("$FOLDER/$name").use { it.readBytes() }
                val stored = mediaStore.store(OWNER, page)
                if (stored.result != FeedResult.DONE) throw IOException("${stored.result} ${stored.detail.orEmpty()}")

                GATEWAY + name.removeSuffix(".html")
            }
        }
    }

    private fun pageNames(): List<String> = context.assets.list(FOLDER).orEmpty().toList()

    private companion object {
        const val FOLDER = "pages"
        const val OWNER = "pages"
        const val GATEWAY = "https://ipfs.api.pcf.network/ipfs/"
    }
}
