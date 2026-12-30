package io.paritytech.polkadotapp.feature_app_connect_impl.domain

/** [error] is what the asking app receives: changing it breaks apps. */
enum class FeedResult(val error: String?) {
    DONE(null),
    NOT_ALLOWED("not_allowed"),
    LOCKED("locked"),
    INVALID("invalid"),
    CONFLICT("conflict"),
    NO_SPACE("no_space"),
    TOO_OFTEN("too_often"),
    OFFLINE("offline"),
}
