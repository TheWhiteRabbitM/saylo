package io.paritytech.polkadotapp.feature_app_connect_impl.domain

/** The answer to any request of a connected app. [error] is what the asking app receives: changing it breaks apps. */
enum class FeedResult(val error: String?) {
    DONE(null),
    NOT_ALLOWED("not_allowed"),
    LOCKED("locked"),
    INVALID("invalid"),
    CONFLICT("conflict"),
    NO_SPACE("no_space"),
    NO_ALLOWANCE("no_allowance"),
    TOO_OFTEN("too_often"),
    DAILY_LIMIT("daily_limit"),
    NOT_READY("not_ready"),
    OFFLINE("offline"),
}
