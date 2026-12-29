package io.paritytech.polkadotapp.app.root.presentation.root.compose

import io.paritytech.polkadotapp.design.utils.SayLoMotion
import androidx.compose.animation.core.tween
import io.paritytech.polkadotapp.design.components.docklet.DockletGlassTheme
import androidx.compose.ui.Alignment
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.feature_connection_status_api.presentation.ChainHealthPanel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.search.compose.AddContactStep
import io.paritytech.polkadotapp.design.components.icon.vectors.NetworkStatus
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.app.root.presentation.root.compose.components.ScanPanel
import io.paritytech.polkadotapp.app.root.presentation.main.compose.title
import io.paritytech.polkadotapp.app.root.presentation.main.compose.icon
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import android.app.Activity
import android.os.Build
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.common.presentation.tabbar.DockletSlotAction
import io.paritytech.polkadotapp.common.presentation.tabbar.TabBarBaseInset
import io.paritytech.polkadotapp.common.presentation.tabbar.dockletSlotTap
import io.paritytech.polkadotapp.common.presentation.tabs.BottomTab
import io.paritytech.polkadotapp.design.components.docklet.DockletMaterials
import io.paritytech.polkadotapp.design.components.docklet.DockletStep
import io.paritytech.polkadotapp.design.components.docklet.dockletBackdrop
import io.paritytech.polkadotapp.design.components.docklet.rememberDockletBackdrop
import io.paritytech.polkadotapp.design.components.docklet.rememberDockletCardState
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.design.utils.collectAsEffect
import io.paritytech.polkadotapp.feature_connection_status_api.presentation.mixin.ChainHealthIndicatorsModel
import io.paritytech.polkadotapp.feature_products_api.domain.browser.TabInfo
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.Flow
import kotlin.math.abs

private val NUB_WIDTH = TabBarBaseInset

// On press the bar pops out this far so its edge sits under the finger, ready to be dragged (a plain
// tap without a drag still opens it fully).
private val PRESS_PEEK = 48.dp

// Extra grab band above the pill so the bar is easy to catch even off its visible edge.
internal val SWIPE_AREA_EXPANSION = 32.dp

// Horizontal fling faster than this (dp per second) settles the bar in the fling direction regardless of
// how far it was dragged. Matches Material's swipeable velocity threshold.
private val FLING_VELOCITY_THRESHOLD = 125.dp

private const val BAR_EXIT_MILLIS = 160

private const val BEHIND_CARD_DIM = 1f - DockletMaterials.BehindCardBrightness

/**
 * SayLo: hosts the full-width bottom bar on the main tabs only (hidden on every other screen, like
 * WhatsApp and Telegram) and the add-contact panel (scan or search people) as a full-screen layer opened
 * through [openScanPanelRequests]. The bar never intrudes sideways, so [onOffset] is always 0.
 */
@Composable
fun RootNavBarOverlay(
    hidden: Boolean,
    forceShown: Boolean,
    screenKey: String?,
    currentTab: BottomTab,
    tabWarnings: ImmutableMap<BottomTab, Boolean>,
    openApps: ImmutableList<TabInfo>,
    chainsHealth: ChainHealthIndicatorsModel,
    scannerTooltipVisible: Boolean,
    openScanPanelRequests: Flow<Unit>,
    backdropSource: View?,
    onTabSelected: (BottomTab) -> Unit,
    onScannerTooltipDismiss: () -> Unit,
    onAppClick: (Long) -> Unit,
    onAppClose: (Long) -> Unit,
    onOffset: (Dp) -> Unit,
    onBarHeight: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val barVisible = !hidden && forceShown
    var scanOpen by remember { mutableStateOf(false) }
    var scanStep by remember { mutableStateOf(AddContactStep.Scan) }
    var keyboardRequested by remember { mutableStateOf(false) }
    var networkStatusExpanded by remember { mutableStateOf(false) }

    val closeScan = {
        scanOpen = false
        keyboardRequested = false
        focusManager.clearFocus()
    }

    LaunchedEffect(Unit) { onOffset(0.dp) }
    var barHeight by remember { mutableStateOf(0.dp) }
    LaunchedEffect(barVisible, barHeight) { onBarHeight(if (barVisible) barHeight else 0.dp) }
    LaunchedEffect(screenKey) { networkStatusExpanded = false }

    openScanPanelRequests.collectAsEffect { _, _ ->
        onScannerTooltipDismiss()
        scanStep = AddContactStep.Scan
        scanOpen = true
    }

    // Opening a chat from the panel navigates away without closing it; leaving it open would swallow Back there.
    LaunchedEffect(hidden) { if (hidden) closeScan() }

    if (scanOpen && !hidden) {
        BackHandler { closeScan() }
        OverlayBackCallback { closeScan() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            modifier = Modifier.align(Alignment.BottomCenter),
            visible = barVisible,
            enter = slideInVertically(SayLoMotion.smooth()) { height -> height } + fadeIn(),
            exit = slideOutVertically(tween(BAR_EXIT_MILLIS)) { height -> height } + fadeOut(tween(BAR_EXIT_MILLIS)),
        ) {
            val tabItems = BottomTab.availableEntries.map { tab ->
                SayLoTabItem(
                    key = tab,
                    icon = tab.icon(),
                    title = tab.title(),
                    selected = tab == currentTab && !networkStatusExpanded,
                    warning = tabWarnings[tab] == true,
                    onClick = {
                        networkStatusExpanded = false
                        onTabSelected(tab)
                    },
                )
            }
            val networkTitle = stringResource(RCommon.string.bottom_nav_menu_network)
            val items = run {
                val network = SayLoTabItem(
                    key = "network",
                    icon = NovaIcons.NetworkStatus,
                    title = networkTitle,
                    selected = networkStatusExpanded,
                    warning = false,
                    onClick = { networkStatusExpanded = !networkStatusExpanded },
                )
                tabItems + network
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedVisibility(
                    visible = networkStatusExpanded,
                    enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
                ) {
                    PolkadotSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PolkadotTheme.spacings.medium, vertical = PolkadotTheme.spacings.small),
                        shape = RoundedCornerShape(PolkadotTheme.radii.large),
                        color = PolkadotTheme.colors.bg.surface.container,
                        border = BorderStroke(PolkadotTheme.borders.default, PolkadotTheme.colors.stroke.primary),
                    ) {
                        ChainHealthPanel(model = chainsHealth)
                    }
                }
                SayLoTabBar(
                    modifier = Modifier.onSizeChanged { size -> barHeight = with(density) { size.height.toDp() } },
                    items = items,
                )
            }
        }

        AnimatedVisibility(
            visible = !hidden && scanOpen,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 6 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 6 }),
        ) {
            PolkadotSurface(
                modifier = Modifier.fillMaxSize(),
                color = PolkadotTheme.colors.bg.surface.main,
            ) {
                DockletGlassTheme {
                    ScanPanel(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing),
                        step = scanStep,
                        cameraActive = scanOpen && scanStep == AddContactStep.Scan,
                        keyboardRequested = keyboardRequested,
                        onSearchFieldClick = {
                            scanStep = AddContactStep.Search
                            keyboardRequested = true
                        },
                        onScanClick = {
                            scanStep = AddContactStep.Scan
                            keyboardRequested = false
                            focusManager.clearFocus()
                        },
                        onClose = closeScan,
                        onScanHandled = { navigate ->
                            closeScan()
                            navigate?.invoke()
                        },
                    )
                }
            }
        }
    }
}

// Outranks the keyboard's default-priority back callback, so one Back closes the card and the keyboard.
@Composable
private fun OverlayBackCallback(onBack: () -> Unit) {
    val activity = LocalActivity.current
    val currentOnBack by rememberUpdatedState(onBack)
    DisposableEffect(activity) {
        val unregister = if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            registerOverlayBack(activity) { currentOnBack() }
        } else {
            null
        }
        onDispose { unregister?.invoke() }
    }
}

@RequiresApi(Build.VERSION_CODES.BAKLAVA)
private fun registerOverlayBack(activity: Activity, onBack: () -> Unit): () -> Unit {
    val dispatcher = activity.onBackInvokedDispatcher
    val callback = OnBackInvokedCallback { onBack() }
    dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
    return { dispatcher.unregisterOnBackInvokedCallback(callback) }
}

internal fun Modifier.pullOutGestures(pull: TabBarPullState, forceShown: Boolean, density: Density): Modifier =
    pointerInput(pull.maxOffset, forceShown) {
        if (forceShown || pull.maxOffset <= 0f) return@pointerInput
        val peekPx = with(density) { PRESS_PEEK.toPx() }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val collapsed = pull.peek(peekPx)
            val pass = if (collapsed) PointerEventPass.Initial else PointerEventPass.Main
            if (collapsed) down.consume()
            val startX = down.position.x
            var dragging = false
            val velocityTracker = VelocityTracker()
            velocityTracker.addPointerInputChange(down)
            while (true) {
                val change = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (collapsed) change.consume()
                    break
                }
                velocityTracker.addPointerInputChange(change)
                if (!dragging && abs(change.position.x - startX) > viewConfiguration.touchSlop) {
                    dragging = true
                }
                if (dragging) {
                    // Dragging right (from the left nub) opens the bar.
                    pull.dragBy(-change.positionChange().x)
                    change.consume()
                } else if (collapsed) {
                    change.consume()
                }
            }
            when {
                dragging -> pull.settleAfterDrag(-velocityTracker.calculateVelocity().x)
                collapsed -> pull.openFromNub()
                else -> pull.undoPeek()
            }
        }
    }

internal fun Modifier.grabBandAbove(band: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    val height = (placeable.height + band.roundToPx()).coerceIn(constraints.minHeight, constraints.maxHeight)

    layout(placeable.width, height) {
        placeable.place(0, height - placeable.height)
    }
}
