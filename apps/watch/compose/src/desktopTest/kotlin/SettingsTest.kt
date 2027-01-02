package io.nahhasio.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class SettingsTest {
    @Test
    fun adminPagesAreVisibleOnlyToConnectedAdministrators() {
        assertEquals(ServerSettingsPage.entries, settingsServerPages(isAdmin = true, offline = false))
        assertTrue(settingsServerPages(isAdmin = false, offline = false).isEmpty())
        assertTrue(settingsServerPages(isAdmin = true, offline = true).isEmpty())
    }

    @Test
    fun advancedModeRoundTripsDraftOrderAndPrivateFieldIntent() {
        val edited = listOf(
            TorrentAddonDraft("Second", keep = 1),
            TorrentAddonDraft("Renamed", "https://addons.example.test", config = "", keep = 0),
        )
        assertEquals(edited, parseAddonDraft(Json.encodeToString(edited)))
        assertEquals(emptyList(), parseAddonDraft("[]"))
        assertFailsWith<IllegalArgumentException> { parseAddonDraft("""[{"name":"One","keep":"1"}]""") }
        assertFailsWith<IllegalArgumentException> { parseAddonDraft("""[{"name":"One","url":false}]""") }
        assertFailsWith<IllegalArgumentException> { parseAddonDraft("""[{"name":"One","secret":"invalid field"}]""") }
    }
}
