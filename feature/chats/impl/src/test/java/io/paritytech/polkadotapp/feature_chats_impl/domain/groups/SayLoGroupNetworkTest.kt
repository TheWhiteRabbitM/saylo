package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinRequest
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupLink
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupInvites
import io.paritytech.polkadotapp.common.domain.model.DataByteArray
import android.net.Uri
import android.util.Base64
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Attachment
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_api.domain.model.HopTicket
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Several phones with their own group service; what one sends in a 1:1 chat is handed to the other. */
class SayLoGroupNetworkTest {
    private class Parcel(val from: Phone, val to: Phone, val text: String)

    private val phones = mutableMapOf<String, Phone>()
    private val inTransit = ArrayDeque<Parcel>()

    /** Lets a test play a dishonest member. */
    private var tamper: (Parcel) -> String = { it.text }

    @Before
    fun setUp() {
        mockkStatic(Base64::class)
        every { Base64.encodeToString(any(), any()) } answers { java.util.Base64.getEncoder().encodeToString(firstArg()) }
        every { Base64.decode(any<String>(), any()) } answers { java.util.Base64.getDecoder().decode(firstArg<String>()) }
    }

    @After
    fun tearDown() = unmockkStatic(Base64::class)

    @Test
    fun `members who don't know each other talk through a common friend`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()

        anna.say("hello from anna")
        carla.say("hello from carla")

        assertEquals(listOf("anna\nhello from anna"), carla.received().filter { it.startsWith("anna") })
        assertEquals(listOf("carla\nhello from carla"), anna.received().filter { it.startsWith("carla") })
        assertEquals(listOf("anna\nhello from anna", "carla\nhello from carla"), bruno.received())
    }

    @Test
    fun `a message that comes through two friends is shown once`() = runBlocking {
        val anna = phone("anna")
        val bruno = phone("bruno")
        val dario = phone("dario")
        val carla = phone("carla")
        for ((first, second) in listOf(anna to bruno, anna to dario, bruno to carla, dario to carla, bruno to dario)) meet(first, second)
        bruno.createGroup(anna, carla, dario)
        bruno.say("welcome")

        anna.say("once")

        assertEquals(1, carla.received().count { it == "anna\nonce" })
        assertEquals(2, inboxOf(carla).count { it.relayed?.author == anna.id && it.relayed.payload.contains("once") })
    }

    @Test
    fun `a friend cannot change what they pass on`() = runBlocking {
        val (anna, _, carla) = lineOfThree()
        tamper = { parcel ->
            val envelope = SayLoGroupEnvelope.parse(parcel.text)
            val relayed = envelope?.relayed
            if (relayed == null || parcel.to != carla) {
                parcel.text
            } else {
                envelope.copy(relayed = relayed.copy(payload = relayed.payload.replace("true", "false"))).toWireText("")
            }
        }

        anna.say("this is true")

        assertEquals(emptyList<String>(), carla.received().filter { it.startsWith("anna") })
    }

    @Test
    fun `messages wait until somebody can reach the member`() = runBlocking {
        val anna = phone("anna")
        val bruno = phone("bruno")
        val carla = phone("carla")
        meet(anna, bruno)
        meet(bruno, carla)
        carla.isOnline = false
        bruno.createGroup(anna, carla)
        anna.say("are you there?")
        assertEquals(emptyList<String>(), carla.received())

        carla.isOnline = true
        deliver()

        assertEquals(listOf("anna\nare you there?"), carla.received())
    }

    @Test
    fun `former strangers keep talking after they become contacts`() = runBlocking {
        val (anna, _, carla) = lineOfThree()
        anna.say("one")
        meet(anna, carla)

        anna.say("two")
        carla.say("three")

        assertEquals(listOf("anna\none", "anna\ntwo"), carla.received().filter { it.startsWith("anna") })
        assertEquals(listOf("carla\nthree"), anna.received().filter { it.startsWith("carla") })
    }

    @Test
    fun `contacts who never wrote in the group before find each other`() = runBlocking {
        val (anna, _, carla) = lineOfThree(warmUp = false)
        meet(anna, carla)

        anna.say("hi")

        assertEquals(listOf("anna\nhi"), carla.received())
    }

    @Test
    fun `only the owner changes the group`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()

        assertTrue(anna.service.changeGroup(groupId, "mine now", emptySet(), setOf(carla.id)).isFailure)
        assertTrue(bruno.service.changeGroup(groupId, "Friends", emptySet(), emptySet()).isSuccess)
        deliver()

        phones.values.forEach { assertEquals("Friends", it.group().name) }
    }

    @Test
    fun `the owner sets a description everyone sees`() = runBlocking {
        val (_, bruno, _) = lineOfThree()

        bruno.service.setGroupDescription(groupId, "Our weekend trip").getOrThrow()
        deliver()

        phones.values.forEach { assertEquals("Our weekend trip", it.group().description) }
    }

    @Test
    fun `only the owner sets the description`() = runBlocking {
        val (anna, _, _) = lineOfThree()

        assertTrue(anna.service.setGroupDescription(groupId, "nope").isFailure)
    }

    @Test
    fun `clearing the description reaches everyone`() = runBlocking {
        val (_, bruno, _) = lineOfThree()

        bruno.service.setGroupDescription(groupId, "temporary").getOrThrow()
        deliver()
        bruno.service.setGroupDescription(groupId, "").getOrThrow()
        deliver()

        phones.values.forEach { assertTrue(it.group().description.isNullOrEmpty()) }
    }

    @Test
    fun `a new member learns the description`() = runBlocking {
        val (_, bruno, _) = lineOfThree()
        val dario = phone("dario")
        meet(bruno, dario)

        bruno.service.setGroupDescription(groupId, "Book club").getOrThrow()
        deliver()
        bruno.service.changeGroup(groupId, "Group", setOf(dario.id), emptySet()).getOrThrow()
        deliver()

        assertEquals("Book club", dario.group().description)
    }

    @Test
    fun `the owner dissolves the group for everyone`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()

        bruno.service.dissolveGroup(chatId).getOrThrow()
        deliver()

        listOf(anna, bruno, carla).forEach { it.assertDissolved() }
        assertTrue(carla.service.sendText(chatId, "anyone?", null).isFailure)
    }

    @Test
    fun `the news of dissolving travels through a common friend`() = runBlocking {
        val (anna, bruno, carla, dario) = listOf("anna", "bruno", "carla", "dario").map(::phone)
        for ((first, second) in listOf(bruno to anna, bruno to carla, bruno to dario, anna to dario, dario to carla)) meet(first, second)
        bruno.createGroup(anna, carla, dario)
        listOf(anna, bruno, carla, dario).forEach { it.say("hi") }
        bruno.service.leaveGroup(chatId)
        deliver()
        assertEquals(anna.id, carla.group().owner)

        anna.service.dissolveGroup(chatId).getOrThrow()
        deliver()

        listOf(anna, carla, dario).forEach { it.assertDissolved() }
    }

    @Test
    fun `whoever was offline from the start learns that the group is gone`() = runBlocking {
        val (anna, bruno, carla) = listOf("anna", "bruno", "carla").map(::phone)
        meet(bruno, anna)
        meet(bruno, carla)
        carla.isOnline = false
        bruno.createGroup(anna, carla)
        bruno.service.dissolveGroup(chatId).getOrThrow()
        deliver()

        carla.isOnline = true
        deliver()

        listOf(anna, bruno, carla).forEach { it.assertDissolved() }
    }

    @Test
    fun `only the owner dissolves the group`() = runBlocking {
        val (anna, _, _) = lineOfThree()

        assertTrue(anna.service.dissolveGroup(chatId).isFailure)
    }

    @Test
    fun `a removed member keeps the chat but gets nothing new`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()
        bruno.say("before")

        bruno.service.changeGroup(groupId, "Group", emptySet(), setOf(carla.id))
        deliver()
        anna.say("secret")
        bruno.say("also secret")

        assertTrue(carla.group().removed)
        assertEquals(listOf("bruno\nbefore"), carla.received())
        assertEquals(setOf(anna.id, bruno.id), anna.group().members)
        assertTrue(carla.service.sendText(chatId, "let me in", null).isFailure)
    }

    @Test
    fun `a removed member can be invited back`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()
        bruno.service.changeGroup(groupId, "Group", emptySet(), setOf(carla.id))
        deliver()

        bruno.service.changeGroup(groupId, "Group", setOf(carla.id), emptySet())
        deliver()
        anna.say("welcome back")

        assertFalse(carla.group().left)
        assertEquals(listOf("anna\nwelcome back"), carla.received())
    }

    @Test
    fun `a new member is known to everybody`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()
        val dario = phone("dario")
        meet(bruno, dario)

        bruno.service.changeGroup(groupId, "Group", setOf(dario.id), emptySet())
        deliver()
        dario.say("hi all")

        listOf(anna, bruno, carla).forEach { assertEquals(listOf("dario\nhi all"), it.received()) }
    }

    @Test
    fun `the group survives its owner`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()
        meet(anna, carla)

        bruno.service.leaveGroup(chatId)
        deliver()
        anna.say("still here")

        assertEquals(anna.group().owner, carla.group().owner)
        assertTrue(anna.group().owner in setOf(anna.id, carla.id))
        assertEquals(listOf("anna\nstill here"), carla.received())
    }

    @Test
    fun `a photo is announced once and downloaded by every member`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()
        val photo = Attachment.Hosted(
            uri = mockk<Uri>(),
            identifier = ByteArray(32) { 1 }.toDataByteArray(),
            ticket = HopTicket.fromRaw(ByteArray(32) { 2 }),
            nodeUrl = "wss://node",
            meta = Attachment.Meta.Image(width = 10, height = 20, blurHash = "hash", mimeType = "image/jpeg", size = 30L.bytes),
        )
        val sent = anna.engine.sendUserMessage(chatId = chatId, content = ChatMessage.Content.RichText(null, listOf(photo)))

        anna.service.onAttachmentUploaded(chatId, sent.id, photo)
        deliver()

        listOf(bruno, carla).forEach { phone ->
            val content = phone.messages.values.last { it.chatId == chatId }.content as ChatMessage.Content.RichText
            val received = content.attachments.single() as Attachment.Hosted
            assertEquals("anna\n", content.text)
            assertNull(received.uri)
            assertEquals(photo.copy(uri = null), received)
            coVerify(exactly = 1) { phone.downloads.addDownloadToQueue(any()) }
        }
    }

    @Test
    fun `a vanishing message leaves no hidden copies`() = runBlocking {
        val (anna, bruno, carla) = lineOfThree()
        val meta = mapOf(SayLoMessageMeta.EXPIRES_IN_SECONDS to "3600")

        anna.say(SayLoMessageMeta.append("soon gone", meta))

        listOf(bruno, carla).forEach { verify { it.lifecycle.track(any(), meta, incoming = true) } }
        listOf(anna, bruno, carla).forEach { phone ->
            val carriers = phone.messages.values.filter { message ->
                val envelope = message.takeIf { it.chatId != chatId }?.let { SayLoGroupEnvelope.parse(it.text()) }
                val carried = envelope?.relayed?.let { SayLoGroupEnvelope.parsePayload(it.payload) } ?: envelope
                carried?.text?.contains("soon gone") == true
            }
            assertTrue(carriers.isNotEmpty())
            carriers.forEach { verify { phone.lifecycle.expireIn(it.id, any()) } }
        }
    }

    @Test
    fun `groups made with an older version keep working`() = runBlocking {
        val bruno = phone("bruno")
        val anna = phone("anna")
        meet(anna, bruno)
        val invite = SayLoGroupEnvelope(
            type = SayLoGroupEnvelope.Type.INVITE,
            groupId = "0".repeat(32),
            name = "Old",
            members = listOf(anna.id, bruno.id),
            messageId = null,
            text = null,
        )

        inTransit += Parcel(bruno, anna, invite.toWireText("Join"))
        deliver()

        assertEquals(bruno.id, anna.group().owner)
        assertEquals("Old", anna.group().name)
    }

    @Test
    fun `nobody hears from us before we accept an invite`() = runBlocking {
        val (anna, bruno, carla) = listOf("anna", "bruno", "carla").map(::phone)
        meet(anna, bruno)
        meet(anna, carla)
        meet(bruno, carla)
        anna.asksFirst = true
        bruno.createGroup(anna, carla)
        bruno.say("welcome")
        carla.say("hi anna")

        assertFalse(anna.hasGroup())
        assertEquals(listOf(groupId), anna.invitedTo())
        assertTrue(anna.messages.values.none { it.origin is ChatMessageOrigin.User })

        anna.acceptInvites()
        deliver()
        anna.say("here I am")

        assertEquals(emptyList<String>(), anna.invitedTo())
        assertEquals(setOf("bruno\nwelcome", "carla\nhi anna"), anna.received().toSet())
        listOf(bruno, carla).forEach { assertTrue("anna\nhere I am" in it.received()) }
    }

    @Test
    fun `an accepted invite carries the latest members and name`() = runBlocking {
        val (anna, bruno, carla) = listOf("anna", "bruno", "carla").map(::phone)
        meet(anna, bruno)
        meet(bruno, carla)
        anna.asksFirst = true
        bruno.createGroup(anna)

        bruno.service.changeGroup(groupId, "Friends", setOf(carla.id), emptySet()).getOrThrow()
        deliver()
        anna.acceptInvites()
        deliver()

        assertEquals("Friends", anna.group().name)
        assertEquals(setOf(anna.id, bruno.id, carla.id), anna.group().members)
    }

    @Test
    fun `whoever refuses is taken off the list and not asked again`() = runBlocking {
        val (anna, bruno, carla) = listOf("anna", "bruno", "carla").map(::phone)
        meet(anna, bruno)
        meet(bruno, carla)
        anna.asksFirst = true
        bruno.createGroup(anna, carla)

        anna.service.refuseInvite(groupId).getOrThrow()
        deliver()
        assertEquals(setOf(bruno.id, carla.id), bruno.group().members)

        bruno.service.changeGroup(groupId, "Group", setOf(anna.id), emptySet()).getOrThrow()
        deliver()

        assertFalse(anna.hasGroup())
        assertEquals(emptyList<String>(), anna.invitedTo())
    }

    @Test
    fun `an invite to a dissolved group goes away`() = runBlocking {
        val (anna, bruno) = listOf("anna", "bruno").map(::phone)
        meet(anna, bruno)
        anna.asksFirst = true
        bruno.createGroup(anna)

        bruno.service.dissolveGroup(chatId).getOrThrow()
        // Bruno holds back what he has for whoever has not joined, so the news is handed over here.
        val dissolve = SayLoGroupEnvelope.parsePayload(anna.invites.observe().value.received.single().payload)!!
            .copy(type = SayLoGroupEnvelope.Type.DISSOLVE)
        inTransit += Parcel(bruno, anna, dissolve.toWireText(""))
        deliver()

        assertEquals(emptyList<String>(), anna.invitedTo())
    }

    @Test
    fun `coming back to a group we left takes another yes`() = runBlocking {
        val (anna, bruno, _) = lineOfThree()
        anna.asksFirst = true
        anna.service.leaveGroup(chatId)
        deliver()

        bruno.service.changeGroup(groupId, "Group", setOf(anna.id), emptySet()).getOrThrow()
        deliver()

        assertTrue(anna.group().left)
        assertEquals(listOf(groupId), anna.invitedTo())

        anna.acceptInvites()
        deliver()
        bruno.say("welcome back")

        assertFalse(anna.group().left)
        assertEquals(listOf("bruno\nwelcome back"), anna.received())
    }

    @Test
    fun `an invite with made up member ids is not read`() = runBlocking {
        val (anna, bruno) = listOf("anna", "bruno").map(::phone)
        meet(anna, bruno)
        val invite = SayLoGroupEnvelope(
            type = SayLoGroupEnvelope.Type.INVITE,
            groupId = "0".repeat(32),
            name = "Odd",
            members = listOf(anna.id, bruno.id, "0x12"),
            messageId = null,
            text = null,
        )

        assertNull(SayLoGroupEnvelope.parse(invite.toWireText("Join")))
    }

    @Test
    fun `an edit that overtakes its message waits for it`() = runBlocking {
        val (anna, bruno, _) = lineOfThree()

        bruno.passes(anna, SayLoGroupEnvelope.Type.EDIT, "late", "corrected")
        assertTrue(anna.revisions.isEmpty())
        bruno.passes(anna, SayLoGroupEnvelope.Type.MESSAGE, "late", "mistaken")

        assertEquals("bruno\ncorrected", anna.revisions["$groupId:late"])
        assertEquals(listOf("bruno\nmistaken"), anna.received())
    }

    @Test
    fun `a reaction that overtakes its message waits for it`() = runBlocking {
        val (anna, bruno, _) = lineOfThree()

        bruno.passes(anna, SayLoGroupEnvelope.Type.REACT, "late", "x")
        coVerify(exactly = 0) { anna.repository.addReaction(any(), any()) }
        bruno.passes(anna, SayLoGroupEnvelope.Type.MESSAGE, "late", "hello")

        coVerify(exactly = 1) { anna.repository.addReaction(match { it.messageId == "$groupId:late" }, any()) }
    }

    @Test
    fun `a vote that overtakes its poll waits for it`() = runBlocking {
        val (anna, bruno, _) = lineOfThree()

        bruno.passes(anna, SayLoGroupEnvelope.Type.VOTE, "late", "1")
        bruno.passes(anna, SayLoGroupEnvelope.Type.POLL, "late", "Where?", options = listOf("here", "there"))

        assertEquals(mapOf(bruno.id to 1), anna.polls.byPollId(groupId, "late")!!.votes)
    }

    @Test
    fun `a relayed message that could not be stored is taken when it comes again`() = runBlocking {
        val (anna, _, carla) = lineOfThree()
        val seen = mutableListOf<Parcel>()
        tamper = { parcel -> parcel.text.also { if (parcel.to == carla) seen += parcel } }
        carla.isDiskFull = true
        anna.say("hello")
        assertEquals(emptyList<String>(), carla.received())

        carla.isDiskFull = false
        inTransit += seen.toList()
        deliver()

        assertEquals(listOf("anna\nhello"), carla.received())
    }

    @Test
    fun `the copies of a deleted message are looked for only when we have it`() = runBlocking {
        val (anna, bruno, _) = lineOfThree()

        bruno.passes(anna, SayLoGroupEnvelope.Type.DELETE, "unknown", null)
        coVerify(exactly = 0) { anna.repository.getTextMessagesContaining(any(), any()) }

        bruno.passes(anna, SayLoGroupEnvelope.Type.MESSAGE, "known", "hello")
        bruno.passes(anna, SayLoGroupEnvelope.Type.DELETE, "known", null)
        coVerify(exactly = 1) { anna.repository.getTextMessagesContaining(any(), any()) }
    }

    @Test
    fun `a change numbered far ahead of our clock is refused`() = runBlocking {
        val (anna, bruno, _) = lineOfThree()
        val change = bruno.envelope(SayLoGroupEnvelope.Type.UPDATE, messageId = null, text = null)
            .copy(name = "Tomorrow", owner = bruno.id, revision = System.currentTimeMillis() / 1000 + 10 * 24 * 60 * 60)

        inTransit += Parcel(bruno, anna, change.toWireText(""))
        deliver()
        assertEquals("Group", anna.group().name)

        bruno.service.changeGroup(groupId, "Friends", emptySet(), emptySet()).getOrThrow()
        deliver()
        assertEquals("Friends", anna.group().name)
    }

    @Test
    fun `a group we only heard of from a member waits for its owner's invite`() = runBlocking {
        val (anna, bruno, carla) = listOf("anna", "bruno", "carla").map(::phone)
        meet(anna, bruno)
        meet(anna, carla)
        anna.asksFirst = true
        val join = SayLoGroupEnvelope(
            type = SayLoGroupEnvelope.Type.JOIN,
            groupId = "0".repeat(32),
            name = "Group",
            members = listOf(anna.id, bruno.id, carla.id),
            messageId = null,
            text = null,
            owner = bruno.id,
            revision = 1,
        )

        inTransit += Parcel(carla, anna, join.toWireText(""))
        deliver()
        assertEquals(emptyList<String>(), anna.invitedTo())

        inTransit += Parcel(bruno, anna, join.copy(type = SayLoGroupEnvelope.Type.INVITE).toWireText("Join"))
        deliver()
        assertEquals(listOf(join.groupId), anna.invitedTo())

        anna.acceptInvites()
        assertEquals(setOf(bruno.id, carla.id), anna.group().ready)
    }

    @Test
    fun `joining a group invites none of our contacts to it`() = runBlocking {
        val (anna, bruno, carla) = listOf("anna", "bruno", "carla").map(::phone)
        meet(anna, bruno)
        meet(anna, carla)
        carla.asksFirst = true
        val invite = SayLoGroupEnvelope(
            type = SayLoGroupEnvelope.Type.INVITE,
            groupId = "0".repeat(32),
            name = "Group",
            members = listOf(anna.id, carla.id, bruno.id),
            messageId = null,
            text = null,
            owner = bruno.id,
            revision = 1,
        )

        inTransit += Parcel(bruno, anna, invite.toWireText("Join"))
        deliver()
        anna.say("hello")

        assertEquals(emptyList<String>(), carla.invitedTo())
    }

    private suspend fun Phone.passes(
        to: Phone,
        type: SayLoGroupEnvelope.Type,
        messageId: String,
        text: String?,
        options: List<String> = emptyList(),
    ) {
        inTransit += Parcel(this, to, envelope(type, messageId, text).copy(options = options).toWireText(""))
        deliver()
    }

    private fun Phone.envelope(type: SayLoGroupEnvelope.Type, messageId: String?, text: String?) = SayLoGroupEnvelope(
        type = type,
        groupId = group().groupId,
        name = group().name,
        members = group().members.toList(),
        messageId = messageId,
        text = text,
    )

    private val groupId: String get() = phones.values.first { it.hasGroup() }.group().groupId
    private val chatId: ChatId get() = SayLoGroupsExtension.chatIdFor(groupId)

    /** Anna and Carla both know Bruno, who made the group, but not each other. */
    @Test
    fun `whoever has the link gets in only after the owner agrees`() = runBlocking {
        val (anna, bruno, dario) = pairAndOutsider()
        dario.asksFirst = true
        val link = SayLoGroupLink.parse(bruno.createLink().toWebUrl())!!

        dario.askToJoin(link)
        dario.askToJoin(link)

        assertEquals(listOf(dario.id), bruno.joinRequests())
        assertFalse(dario.hasGroup())
        assertFalse(dario.id in anna.group().members)

        bruno.service.changeGroup(groupId, name = "", added = setOf(dario.id), removed = emptySet()).getOrThrow()
        deliver()
        dario.say("hi all")

        assertEquals("Group", dario.group().name)
        assertEquals(listOf("dario\nhi all"), bruno.received().filter { it.startsWith("dario") })
    }

    @Test
    fun `a link that was turned off or made up asks nobody`() = runBlocking {
        val (_, bruno, dario) = pairAndOutsider()
        val link = bruno.createLink()

        dario.askToJoin(link.copy(token = "f".repeat(32)))
        bruno.invites.removeToken(groupId)
        dario.askToJoin(link)

        assertTrue(bruno.joinRequests().isEmpty())
    }

    @Test
    fun `whoever is turned down can ask again only with a new link`() = runBlocking {
        val (_, bruno, dario) = pairAndOutsider()
        val link = bruno.createLink()
        dario.askToJoin(link)
        bruno.invites.decline(SayLoJoinRequest(groupId, dario.id))

        dario.askToJoin(link)
        assertTrue(bruno.joinRequests().isEmpty())

        bruno.invites.removeToken(groupId)
        dario.askToJoin(bruno.createLink())
        assertEquals(listOf(dario.id), bruno.joinRequests())
    }

    @Test
    fun `only the owner can create a link`() = runBlocking {
        val (anna, _, _) = pairAndOutsider()

        assertTrue(anna.service.createInviteLink(groupId).isFailure)
    }

    /** Bruno owns a group with Anna; Dario only knows Bruno. */
    private suspend fun pairAndOutsider(): List<Phone> {
        val anna = phone("anna")
        val bruno = phone("bruno")
        val dario = phone("dario")
        meet(anna, bruno)
        meet(bruno, dario)
        bruno.createGroup(anna)
        return listOf(anna, bruno, dario)
    }

    private suspend fun lineOfThree(warmUp: Boolean = true): List<Phone> {
        val anna = phone("anna")
        val bruno = phone("bruno")
        val carla = phone("carla")
        meet(anna, bruno)
        meet(bruno, carla)
        bruno.createGroup(anna, carla)
        if (warmUp) {
            // Everybody has written something harmless, so that each knows whom the others can reach.
            listOf(anna, bruno, carla).forEach { it.service.sendReaction(chatId, "none", "x", added = true) }
            deliver()
        }
        return listOf(anna, bruno, carla)
    }

    private fun phone(name: String): Phone = phones.getOrPut(name) { Phone(name) }

    private fun meet(first: Phone, second: Phone) {
        first.contacts += second
        second.contacts += first
    }

    private suspend fun deliver() {
        val waiting = mutableListOf<Parcel>()
        while (inTransit.isNotEmpty()) {
            val parcel = inTransit.removeFirst()
            if (parcel.to.isOnline) {
                parcel.to.receive(parcel.from, tamper(parcel))
                if (!parcel.to.asksFirst) parcel.to.acceptInvites()
            } else {
                waiting += parcel
            }
        }
        inTransit += waiting
    }

    private fun inboxOf(phone: Phone): List<SayLoGroupEnvelope> = phone.messages.values
        .filter { it.origin is ChatMessageOrigin.Contact && it.chatId != chatId }
        .mapNotNull { SayLoGroupEnvelope.parse(it.text()) }

    /** Mockk hands over what the inline class wraps. */
    private fun Any.asChatId(): ChatId = this as? ChatId ?: ChatId.fromRawValue((this as DataByteArray).value)

    private fun ChatMessage.text(): String = (content as? ChatMessage.Content.Text)?.text.orEmpty()

    private inner class Phone(val name: String) {
        val accountId: AccountId = ByteArray(32) { index -> name[index % name.length].code.toByte() }.toDataByteArray()
        val id: String = accountId.hex()
        val contacts = mutableListOf<Phone>()
        val messages = linkedMapOf<String, ChatMessage>()
        val lifecycle: SayLoMessageLifecycle = mockk(relaxed = true)
        val downloads: FileDownloadRepository = mockk(relaxed = true)
        val repository: ChatMessageRepository = mockk(relaxed = true)
        val revisions = mutableMapOf<String, String?>()
        var isOnline = true
        var isDiskFull = false

        /** Leaves the answer to an invite to the test, instead of always saying yes. */
        var asksFirst = false

        private val context = contextWithPreferences()
        private val store = SayLoGroupStore(context)
        val invites = SayLoGroupInvites(context)
        val polls = SayLoGroupPolls(context)

        val engine: ChatEngine = mockk {
            coEvery { sendUserMessage(any(), any(), any(), any(), any()) } answers {
                val message = ChatMessage.new(
                    messageId = firstArg(),
                    chatId = arg<Any>(1).asChatId(),
                    content = thirdArg(),
                    origin = ChatMessageOrigin.User,
                    status = ChatMessage.Status.NEW,
                    replyToMessageId = arg(3),
                )
                messages[message.id] = message
                contacts.firstOrNull { ChatId.fromContact(it.accountId) == message.chatId }
                    ?.let { inTransit += Parcel(this@Phone, it, message.text()) }
                message
            }
            coEvery { saveMessage(any(), any(), any(), any(), any()) } answers {
                val message = firstArg<ChatMessage>()
                check(!isDiskFull) { "Disk full" }
                messages.putIfAbsent(message.id, message) == null
            }
            coEvery { saveRevision(any(), any(), any(), any()) } answers {
                revisions[firstArg()] = (secondArg<ChatMessage.Content>() as? ChatMessage.Content.Text)?.text
            }
            coEvery { updateMessageContent(any(), any(), any()) } returns Unit
            coEvery { findMessage(any(), any()) } answers { messages[secondArg()]?.takeIf { it.chatId == arg<Any>(0).asChatId() } }
        }

        val service = SayLoGroupService(
            context = context,
            chatEngineLazy = { engine },
            chatRoomRepository = mockk(relaxed = true),
            contactsRepository = mockk<ContactsRepository> {
                coEvery { getContacts() } answers { contacts.map { it.asContact() } }
                coEvery { getBlockedContacts() } returns emptyList()
            },
            accountRepository = mockk<AccountRepository> {
                coEvery { getWalletAccount() } returns mockk { every { defaultAccountId() } returns accountId }
                coEvery { getAccountById(any()) } returns null
            },
            store = store,
            names = mockk {
                coEvery { nameOf(any()) } answers { phones.values.first { it.accountId == firstArg<AccountId>() }.name }
                every { cachedNameOf(any()) } answers { phones.values.first { it.accountId == firstArg<AccountId>() }.name }
            },
            signer = mockk {
                coEvery { sign(any()) } answers { "$id signs ${firstArg<String>()}" }
                every { isSignedBy(any(), any(), any()) } answers { thirdArg<String>() == "${firstArg<String>()} signs ${secondArg<String>()}" }
            },
            polls = polls,
            chatMessageRepository = repository,
            messageDeletion = mockk(relaxed = true),
            messageLifecycle = lifecycle,
            fileDownloadRepository = downloads,
            fileDownloadStarter = mockk(relaxed = true),
            notifier = { mockk(relaxed = true) },
            invites = invites,
        )

        suspend fun createLink(): SayLoGroupLink {
            service.createInviteLink(groupId).getOrThrow()
            return SayLoGroupLink(id, invites.tokenOf(groupId)!!, group().name)
        }

        suspend fun askToJoin(link: SayLoGroupLink) {
            service.askToJoin(link).getOrThrow()
            deliver()
        }

        fun invitedTo(): List<String> = invites.observe().value.received.map { it.groupId }

        suspend fun acceptInvites() = invitedTo().forEach { service.acceptInvite(it).getOrThrow() }

        fun joinRequests(): List<String> = invites.observe().value.requests.map { it.member }

        fun hasGroup() = store.observe().value.isNotEmpty()

        /** Not "removed", which would keep the group in the list. */
        fun assertDissolved() = group().let { assertTrue(it.dissolved && it.left && !it.removed) }

        fun group(): SayLoGroup = store.observe().value.values.single()

        suspend fun createGroup(vararg members: Phone) {
            service.createGroup("Group", members.map { it.accountId }).getOrThrow()
            deliver()
        }

        suspend fun say(text: String) {
            service.sendText(chatId, text, replyToMessageId = null).getOrThrow()
            deliver()
        }

        fun received(): List<String> = messages.values
            .filter { it.chatId == chatId && it.origin is ChatMessageOrigin.Contact }
            .map { it.text() }

        suspend fun receive(from: Phone, text: String) {
            val message = ChatMessage.new(
                chatId = ChatId.fromContact(from.accountId),
                content = ChatMessage.Content.Text(text),
                origin = ChatMessageOrigin.Contact(from.accountId),
                status = ChatMessage.Status.NEW,
            )
            messages[message.id] = message
            SayLoGroupEnvelope.parse(text)?.let { service.onEnvelopeReceived(from.asContact(), message, it) }
        }

        private fun asContact(): Contact = mockk {
            every { accountId } returns this@Phone.accountId
            every { isBlocked } returns false
            every { isPeerLeft } returns false
            every { ourMetaAccountId } returns 0
        }
    }
}
