package io.paritytech.polkadotapp.feature_app_connect_impl

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.data.storage.preferences.Preferences
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_impl.data.RealConnectedAppsRepository
import io.paritytech.polkadotapp.feature_app_connect_impl.data.cleanAppLabel
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppCaller
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppCallerResolver
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppConnectInteractor
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.ConnectRequest
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.SharedIdentity
import io.paritytech.polkadotapp.feature_usernames_api.domain.model.StoredUsername
import io.paritytech.polkadotapp.feature_usernames_api.domain.model.Username
import io.paritytech.polkadotapp.feature_usernames_api.domain.usecase.UsernameOfAccountUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppConnectInteractorTest {
    private val installed = mutableMapOf(XLO.packageName to XLO)
    private val resolver = object : AppCallerResolver {
        override fun resolve(packageName: String): AppCaller? = installed[packageName]
    }
    private val mode = MutableStateFlow(SayLoSessionMode.NORMAL)
    private val privacy = mockk<SayLoPrivacy> { every { mode } returns this@AppConnectInteractorTest.mode }
    private val accounts = mockk<AccountRepository> {
        coEvery { areAccountsInitialized() } returns true
        coEvery { getWalletAccount() } returns mockk { every { defaultAccountId() } returns ACCOUNT }
    }
    private val usernames = mockk<UsernameOfAccountUseCase> {
        coEvery { getUsername() } returns Result.success(StoredUsername(null, Username.fromFullValue("alice.01"), isOnChain = true))
    }
    private val stored = MutableStateFlow<String?>(null)
    private val preferences = mockk<Preferences> {
        every { getString(any()) } answers { stored.value }
        every { putString(any(), any()) } answers { stored.value = secondArg() }
        every { stringFlow(any(), any()) } returns stored
    }
    private val repository = RealConnectedAppsRepository(preferences)
    private val interactor = AppConnectInteractor(resolver, repository, accounts, usernames, privacy)

    @Test
    fun `asking connects nothing until the user allows it`() = runTest {
        val request = interactor.prepare(XLO.packageName, emptySet())

        assertEquals(ConnectRequest.Ready(XLO, SharedIdentity("alice.01", ACCOUNT), emptySet()), request)
        assertNull(interactor.permissions(XLO.packageName))
        assertTrue(repository.observe().first().isEmpty())
    }

    @Test
    fun `an allowed app gets the identity and stays connected until it is disconnected`() = runTest {
        assertEquals(SharedIdentity("alice.01", ACCOUNT), interactor.approve(ready()))
        assertEquals(emptySet<AppPermission>(), interactor.permissions(XLO.packageName))

        repository.disconnect(XLO.packageName)
        assertNull(interactor.permissions(XLO.packageName))
    }

    @Test
    fun `an app that Android does not name gets nothing`() = runTest {
        assertEquals(ConnectRequest.UnknownCaller, interactor.prepare(null, emptySet()))
        assertEquals(ConnectRequest.UnknownCaller, interactor.prepare("not.installed", emptySet()))
        assertNull(interactor.permissions(null))
    }

    @Test
    fun `another app with the same package name is not connected`() = runTest {
        interactor.approve(ready())

        installed[XLO.packageName] = XLO.copy(certificate = "someone else")

        assertNull(interactor.permissions(XLO.packageName))
    }

    @Test
    fun `an app replaced while the question is on screen gets nothing`() = runTest {
        val shown = ready()
        installed[XLO.packageName] = XLO.copy(certificate = "someone else")

        assertNull(interactor.approve(shown))
        assertNull(interactor.permissions(XLO.packageName))
    }

    @Test
    fun `the panic PIN answers like a SayLo without an account`() = runTest {
        val shown = ready()
        mode.value = SayLoSessionMode.DECOY
        val underPanicPin = interactor.prepare(XLO.packageName, emptySet())

        mode.value = SayLoSessionMode.NORMAL
        coEvery { accounts.areAccountsInitialized() } returns false

        assertEquals(interactor.prepare(XLO.packageName, emptySet()), underPanicPin)
        assertEquals(ConnectRequest.NoAccount, underPanicPin)
        assertNull(interactor.approve(shown))
    }

    @Test
    fun `nothing is shared while SayLo is locked`() = runTest {
        val shown = ready()
        mode.value = SayLoSessionMode.LOCKED

        assertNull(interactor.approve(shown))
        assertNull(interactor.permissions(XLO.packageName))
    }

    @Test
    fun `an account without a username cannot sign in`() = runTest {
        coEvery { usernames.getUsername() } returns Result.success(null)
        assertEquals(ConnectRequest.NoAccount, interactor.prepare(XLO.packageName, emptySet()))

        coEvery { usernames.getUsername() } returns Result.failure(IllegalStateException())
        assertEquals(ConnectRequest.NoAccount, interactor.prepare(XLO.packageName, emptySet()))
    }

    @Test
    fun `connecting again keeps one entry and an unreadable list counts as empty`() = runTest {
        interactor.approve(ready())
        interactor.approve(ready())
        assertEquals(1, repository.observe().first().size)

        stored.value = "broken"
        assertNull(interactor.permissions(XLO.packageName))
        assertTrue(repository.observe().first().isEmpty())
    }

    @Test
    fun `an app may publish only after a request that asked for it and until the next one`() = runTest {
        interactor.approve(ready())
        assertEquals(emptySet<AppPermission>(), interactor.permissions(XLO.packageName))

        interactor.approve(ready(setOf(AppPermission.PUBLIC_FEED)))
        assertEquals(setOf(AppPermission.PUBLIC_FEED), interactor.permissions(XLO.packageName))

        interactor.approve(ready())
        assertEquals(emptySet<AppPermission>(), interactor.permissions(XLO.packageName))
    }

    @Test
    fun `an app connected before there were permissions stays connected and may not publish`() = runTest {
        stored.value = """[{"packageName":"app.xlo.android","certificate":"certificate","label":"XLo"}]"""

        assertEquals(emptySet<AppPermission>(), interactor.permissions(XLO.packageName))
    }

    @Test
    fun `an app label cannot bend the sentence it is shown in`() {
        assertEquals("XLo", cleanAppLabel(" X\u202ELo\n", "app.xlo"))
        assertEquals("app.xlo", cleanAppLabel("\u200B \n", "app.xlo"))
        assertEquals(40, cleanAppLabel("a".repeat(500), "app.xlo").length)
    }

    private suspend fun ready(permissions: Set<AppPermission> = emptySet()) = interactor.prepare(XLO.packageName, permissions) as ConnectRequest.Ready

    private companion object {
        val XLO = AppCaller("app.xlo.android", "certificate", "XLo")
        val ACCOUNT = ByteArray(32) { 7 }.intoAccountId()
    }
}
