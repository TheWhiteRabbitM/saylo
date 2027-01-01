package io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.model

import androidx.annotation.Keep
import io.paritytech.polkadotapp.common.utils.scale.AccountEcdhKeyScale
import io.paritytech.polkadotapp.common.utils.scale.toDomain
import io.paritytech.polkadotapp.feature_dotns_gateway_api.domain.model.DotNsAccountNames
import kotlinx.serialization.Serializable

@Keep
@Serializable
class OnChainConsumerRecord(
    val identifierKey: AccountEcdhKeyScale,
    val liteUsername: String,
)

private val LITE_LABEL = Regex("[a-z0-9-]+\\.[0-9]{2,}")

/** Null unless the name carries its digits, so a People chain entry can never pass for a full name. */
fun OnChainConsumerRecord.toDomain(): DotNsAccountNames? {
    if (!LITE_LABEL.matches(liteUsername)) return null

    return DotNsAccountNames(
        liteLabel = liteUsername,
        fullLabel = null,
        liteChatKey = identifierKey.toDomain().getOrNull(),
    )
}
