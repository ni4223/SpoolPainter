package com.spoolpainter.app.ui.screens.settings

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.NativeTagSupport
import org.junit.Assert.assertEquals
import org.junit.Test

/** U29 S10: the choice is hidden until Spoolman is known to be 0.27+. */
class TagStoreCardModeTest {

    private val idle = TagStoreSwitchState.Idle
    private val old = NativeTagSupport.Unsupported("0.22.1")
    private val new = NativeTagSupport.Supported("0.27.1")
    private val unknown = NativeTagSupport.Unknown

    private fun mode(
        support: NativeTagSupport,
        trusted: TagStore = TagStore.CardUids,
        switch: TagStoreSwitchState = idle,
        answered: Boolean = true,
    ) = tagStoreCardMode(support, trusted, switch, answered)

    @Test
    fun `0_27 or newer shows the choice`() {
        assertEquals(TagStoreCardMode.Choice, mode(new))
        assertEquals(TagStoreCardMode.Choice, mode(new, TagStore.Native))
    }

    @Test
    fun `older Spoolman shows the info line, not the choice`() {
        assertEquals(TagStoreCardMode.InfoLine, mode(old))
        assertEquals(TagStoreCardMode.InfoLine, mode(old, answered = false))
    }

    @Test
    fun `no answer from Spoolman shows the info line`() {
        assertEquals(TagStoreCardMode.InfoLine, mode(unknown))
    }

    @Test
    fun `nothing while the first check is out`() {
        assertEquals(TagStoreCardMode.Nothing, mode(unknown, answered = false))
    }

    @Test
    fun `native picked keeps the choice, to switch back after a downgrade`() {
        assertEquals(TagStoreCardMode.Choice, mode(old, TagStore.Native))
        assertEquals(TagStoreCardMode.Choice, mode(unknown, TagStore.Native))
        assertEquals(TagStoreCardMode.Choice, mode(unknown, TagStore.Native, answered = false))
    }

    @Test
    fun `a switch under way keeps the choice, so its dialogs stay`() {
        assertEquals(TagStoreCardMode.Choice, mode(old, switch = TagStoreSwitchState.Working("Checking tags…")))
    }
}
