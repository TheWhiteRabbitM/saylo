package io.paritytech.polkadotapp.feature_statement_store_api.domain.models

/** When a session acknowledges an incoming request. The peer sends an unacknowledged request again. */
enum class IncomingRequestAcknowledgement {
    /** As soon as the request arrives, whatever the listeners do with it. */
    ON_RECEIPT,

    /** Once the listener has reported, through [CommunicationSessionEvent.NewMessagesReceived.onHandled], that it is done. */
    AFTER_HANDLING,
}
