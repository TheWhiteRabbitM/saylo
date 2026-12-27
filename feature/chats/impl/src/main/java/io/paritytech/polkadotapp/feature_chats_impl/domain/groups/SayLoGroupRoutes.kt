package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

/**
 * Two members who are not in each other's contacts share no chat, so a third member who knows both passes
 * the message on. Two of them do, when possible, because the phone of one may be asleep.
 */
class SayLoGroupRoutes private constructor(
    val byRelay: Map<String, List<String>>,
    val unreachable: Set<String>,
) {
    companion object {
        private const val RELAYS_PER_MEMBER = 2

        /**
         * @param missing members we have no chat with
         * @param relays members we do have a chat with
         * @param reach the members each relay says it can write to
         */
        fun plan(missing: Set<String>, relays: Set<String>, reach: Map<String, Set<String>>, owner: String?): SayLoGroupRoutes {
            val preferred = relays
                .filter { reach[it].orEmpty().any(missing::contains) }
                .sortedWith(
                    compareByDescending<String> { it == owner }
                        .thenByDescending { relay -> reach.getValue(relay).count(missing::contains) }
                        .thenBy { it }
                )

            val byRelay = mutableMapOf<String, MutableList<String>>()
            val unreachable = mutableSetOf<String>()
            missing.sorted().forEach { member ->
                val chosen = preferred.filter { member in reach.getValue(it) }.take(RELAYS_PER_MEMBER)
                if (chosen.isEmpty()) unreachable += member
                chosen.forEach { byRelay.getOrPut(it) { mutableListOf() } += member }
            }

            return SayLoGroupRoutes(byRelay, unreachable)
        }
    }
}
