package io.paritytech.polkadotapp.app.root.navigation

import android.animation.ValueAnimator
import androidx.annotation.IdRes
import androidx.navigation.NavAction
import androidx.navigation.NavOptions
import io.paritytech.polkadotapp.app.R

private const val NO_ANIMATION = -1

/** The action's own options, plus the app-wide screen transition when the action does not declare one. */
internal fun NavAction.optionsWithTransition(@IdRes rootGraphId: Int): NavOptions? {
    val declared = navOptions

    return when {
        declared != null && declared.enterAnim != NO_ANIMATION -> declared
        !ValueAnimator.areAnimatorsEnabled() -> declared
        else -> declared.withTransition(startsOver = declared?.popUpToId == rootGraphId)
    }
}

private fun NavOptions?.withTransition(startsOver: Boolean): NavOptions {
    val builder = NavOptions.Builder()

    if (this != null) {
        builder
            .setLaunchSingleTop(shouldLaunchSingleTop())
            .setRestoreState(shouldRestoreState())
        if (popUpToId != NO_ANIMATION) {
            builder.setPopUpTo(popUpToId, isPopUpToInclusive(), shouldPopUpToSaveState())
        }
    }

    return builder
        .setEnterAnim(if (startsOver) R.anim.fade_in else R.anim.screen_open)
        .setExitAnim(R.anim.no_op)
        .setPopEnterAnim(R.anim.no_op)
        .setPopExitAnim(R.anim.screen_close)
        .build()
}
