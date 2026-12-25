package io.paritytech.polkadotapp.feature_device_sync_impl.presentation.deviceTransfer.receiver

import io.paritytech.polkadotapp.common.domain.model.DataByteArray
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallation
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationManager
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.InstallationStatus
import io.paritytech.polkadotapp.feature_device_sync_api.domain.transfer.DeviceTransferReceiverCoordinator
import io.paritytech.polkadotapp.feature_device_sync_api.domain.transfer.DeviceTransferState
import io.paritytech.polkadotapp.feature_device_sync_api.presentation.DeviceTransferRouter
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.deviceTransfer.receiver.DeviceTransferReceiverInteractor
import io.paritytech.polkadotapp.feature_device_sync_impl.presentation.deviceTransfer.receiver.models.DeviceTransferReceiverSheet
import io.paritytech.polkadotapp.feature_device_sync_impl.presentation.deviceTransfer.receiver.models.DeviceTransferReceiverStep
import io.paritytech.polkadotapp.test_shared.whenever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import kotlin.time.Instant

class DeviceTransferReceiverViewModelTest {
    private val activeInstallationManager: ActiveInstallationManager = mock(ActiveInstallationManager::class.java)
    private val router: DeviceTransferRouter = mock(DeviceTransferRouter::class.java)
    private val coordinator = FakeReceiverCoordinator()

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        whenever(activeInstallationManager.status).thenReturn(MutableStateFlow(InstallationStatus.Inactive(OTHER_APP)))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `can be used here from the first screen, but only after confirming`() = runTest(mainDispatcher) {
        val viewModel = createViewModel()
        runCurrent()
        assertEquals(DeviceTransferReceiverStep.Start, viewModel.state.value.step)

        viewModel.onNoAccessClick()
        runCurrent()

        assertEquals(DeviceTransferReceiverSheet.ACTIVATE_WITHOUT_TRANSFER, viewModel.state.value.sheet)
        assertEquals(0, coordinator.activations)
        verifyNoInteractions(router)

        viewModel.onActivationConfirmed()
        runCurrent()

        assertEquals(1, coordinator.activations)
        verify(router).openMain()
    }

    private fun createViewModel() = DeviceTransferReceiverViewModel(
        DeviceTransferReceiverInteractor(coordinator, activeInstallationManager),
        router,
    )

    private class FakeReceiverCoordinator : DeviceTransferReceiverCoordinator {
        var activations = 0

        override val state = MutableStateFlow<DeviceTransferState>(DeviceTransferState.Idle)

        override fun start() = Unit

        override fun cancel() = Unit

        context(diagnostics: StalenessReportCollector)
        override suspend fun activateWithoutTransfer(): Result<Unit> {
            activations++
            return Result.success(Unit)
        }
    }

    private companion object {
        val OTHER_APP = ActiveInstallation(
            installationId = DataByteArray(byteArrayOf(1)),
            deviceModel = "Pixel 8",
            operatingSystem = "Android 16",
            activatedAt = Instant.fromEpochMilliseconds(0),
        )
    }
}
