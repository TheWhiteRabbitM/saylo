package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

/** A message whose author is not a member yet, as far as we know: the news that they joined is still on its way. */
class EarlyGroupMessage(val author: String, val payload: String)

/**
 * Group membership kept on this device only. Members are 0x-prefixed lowercase account ids;
 * [ready] holds the members we have seen a group envelope from, i.e. who run SayLo.
 */
data class SayLoGroup(
    val groupId: String,
    val name: String,
    /** A short description set by the owner, or null when there is none. */
    val description: String?,
    val members: Set<String>,
    val ready: Set<String>,
    val left: Boolean,
    /** Wire texts waiting for members who have not answered yet, delivered once they do. */
    val pending: Map<String, List<String>>,
    /** The only member who can change the name and the members. */
    val owner: String?,
    /** Grows with every change by the owner, so an old one can't undo a newer one. */
    val revision: Long,
    /** For each member we have a chat with, the members they can write to. */
    val reach: Map<String, Set<String>>,
    /** Members who already know whom we can write to. */
    val informed: Set<String>,
    val early: List<EarlyGroupMessage>,
    /** The owner took us out: the chat stays readable, unlike when we leave. */
    val removed: Boolean,
    /** The owner dissolved the group for everyone; it never comes back, not even on a stray invite. */
    val dissolved: Boolean,
    /** Payloads for members we can't reach yet, not even through somebody else. */
    val unrouted: Map<String, List<String>>,
) {
    /** The group as its owner now describes it. [ready] is kept: whoever is taken out still has to be told. */
    fun changedByOwner(name: String, members: Collection<String>, owner: String?, revision: Long): SayLoGroup {
        val memberSet = members.toSet()
        return copy(
            name = name,
            members = memberSet,
            owner = owner,
            revision = revision,
            pending = pending.filterKeys { it in memberSet },
            reach = reach.filterKeys { it in memberSet },
            informed = informed intersect memberSet,
            unrouted = unrouted.filterKeys { it in memberSet },
        )
    }

    /** What is kept of a dissolved group, so that nothing late can bring it back. */
    fun asDissolved(): SayLoGroup =
        copy(left = true, removed = false, dissolved = true, pending = emptyMap(), unrouted = emptyMap(), early = emptyList())

    /** An owner who left without naming the next one is followed by the same member on every phone. */
    fun withoutMember(member: String): SayLoGroup {
        val remaining = members - member
        return changedByOwner(name, remaining, if (owner == member) remaining.minOrNull() else owner, revision)
    }

    companion object {
        fun new(groupId: String, name: String, description: String?, members: Collection<String>, ready: Set<String>, owner: String?, revision: Long) = SayLoGroup(
            groupId = groupId,
            name = name,
            description = description,
            members = members.toSet(),
            ready = ready,
            left = false,
            pending = emptyMap(),
            owner = owner,
            revision = revision,
            reach = emptyMap(),
            informed = emptySet(),
            early = emptyList(),
            removed = false,
            dissolved = false,
            unrouted = emptyMap(),
        )

        /** Up to beta.6 the owner was not written down, but whoever created the group came last in the list. */
        fun ownerOfOldGroup(members: List<String>): String? = members.lastOrNull()
    }
}
