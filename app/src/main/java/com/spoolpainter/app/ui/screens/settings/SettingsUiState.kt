package com.spoolpainter.app.ui.screens.settings

import com.spoolpainter.app.data.local.Currency
import com.spoolpainter.app.data.local.FilamentSortKey
import com.spoolpainter.app.data.local.SortDirection
import com.spoolpainter.app.data.local.SpoolSortKey
import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.NativeTagSupport
import com.spoolpainter.app.domain.usecases.SwitchTagStoreUseCase

data class SettingsUiState(
    val url: String = "",
    val spoolSortKey: SpoolSortKey = SpoolSortKey.Id,
    val spoolSortDirection: SortDirection = SortDirection.Desc,
    val filamentSortKey: FilamentSortKey = FilamentSortKey.Id,
    val filamentSortDirection: SortDirection = SortDirection.Desc,
    val currency: Currency = Currency.Dollar,
    val bambuSalt: String = "",
    val crealitySalt: String = "",
    val crealityEncKey: String = "",
    val trustedTagStore: TagStore = TagStore.CardUids,
    val nativeTagSupport: NativeTagSupport = NativeTagSupport.Unknown,
    /** U29 S10: a version check has answered since the screen first opened
     *  or the URL last changed. Until then the tag storage spot stays empty. */
    val versionAnswered: Boolean = false,
    val tagStoreSwitch: TagStoreSwitchState = TagStoreSwitchState.Idle,
)

/** U29 D7: the store switch, from the user's pick to the result. */
sealed interface TagStoreSwitchState {
    data object Idle : TagStoreSwitchState
    data class Working(val label: String) : TagStoreSwitchState
    data class Confirm(val plan: SwitchTagStoreUseCase.Plan) : TagStoreSwitchState
    data class Done(val result: SwitchTagStoreUseCase.Result) : TagStoreSwitchState
}
