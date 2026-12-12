package io.nahhasio.client

import io.nahhasio.client.api.model.ServerInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryConnectionTest {
    @Test
    fun cancelServerChangeReturnsToTheOriginalLibrary() = runBlocking {
        withContext(Dispatchers.Main) {
            val original = SavedLibrary("https://original.test", "Original", null)
            val replacement = SavedLibrary("https://replacement.test", "Replacement", null)
            val model = ViewerViewModel { _, _ -> error("Changing servers should not open a client") }
            model.openLibrary(original)
            model.changeLibrary()
            assertTrue(model.state.value.choosingLibrary)
            assertEquals(original, model.state.value.library)

            model.cancelLibraryChange()
            assertFalse(model.state.value.choosingLibrary)
            assertEquals(original, model.state.value.library)

            model.changeLibrary()
            model.openLibrary(replacement)
            assertFalse(model.state.value.choosingLibrary)
            assertEquals(replacement, model.state.value.library)
        }
    }

    @Test
    fun legacyImportPreservesBothStoresAndDoesNotEnrollUnverifiedOrigins() = runBlocking {
        val directory = createTempDirectory("nahhasio-libraries-")
        try {
            val existing = SavedLibrary("https://existing.test", "Existing", "00000000-0000-4000-8000-000000000001")
            val imported = SavedLibrary("https://legacy.test", "Legacy", "00000000-0000-4000-8000-000000000002")
            val source = directory.resolve("connections.json")
            val document = """
                {"version":3,"selected":"${imported.origin}","servers":[
                {"url":"${existing.origin}","name":"Old enrollment","server_id":"${imported.serverId}"},
                {"url":"${imported.origin}","name":"${imported.name}","server_id":"${imported.serverId}"},
                {"url":"https://unknown.test","name":"Unknown"}]}
            """.trimIndent()
            Files.writeString(source, document)
            val store = DesktopLibraryStore(directory.resolve("compose"))
            store.save(Libraries(), Libraries(existing.origin, listOf(existing)))
            assertEquals(LegacyConnectionImport(1, 1, 1), importLegacyConnections(source, store))
            val expected = Libraries(existing.origin, listOf(existing, imported))
            assertEquals(expected, store.load())
            assertEquals(LegacyConnectionImport(0, 2, 1), importLegacyConnections(source, store))
            assertEquals(expected, store.load())
            assertEquals(document, Files.readString(source))

            val staging = directory.resolve("invalid.json")
            Files.writeString(staging, document.replace("https://legacy.test", "http://legacy.test"))
            assertFailsWith<IllegalArgumentException> { importLegacyConnections(staging, store) }
            assertEquals(expected, store.load())
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun savesOnlyAfterRecheckingAndKeepsSelectionWhenIdentityChanges() = runBlocking {
        val directory = createTempDirectory("nahhasio-libraries-")
        try {
            val store = DesktopLibraryStore(directory)
            var identity: String? = "00000000-0000-4000-8000-000000000001"
            val originalId = identity
            val origin = "http://127.0.0.1:23103"
            val model = withContext(Dispatchers.Main) {
                ConnectionViewModel(::serverOrigin, { address, trust ->
                    assertEquals(origin, address)
                    assertNull(trust)
                    ProbeResult.Found(ServerInfo(ServerInfo.Product.nahhasio, "مكتبة الاختبار", "0.2.0", 1, identity))
                }, store)
            }
            assertTrue(model.awaitIdle().showAddForm)
            withContext(Dispatchers.Main) {
                model.changeAddress("$origin/")
                model.check()
            }
            assertIs<ProbeResult.Found>(model.awaitIdle().result)
            assertEquals(Libraries(), store.load())

            withContext(Dispatchers.Main) {
                identity = null
                model.save()
            }
            assertEquals(ProbeResult.IdentityChanged, model.awaitIdle().result)
            assertEquals(Libraries(), store.load())
            withContext(Dispatchers.Main) {
                identity = originalId
                model.check()
            }
            model.awaitIdle()
            withContext(Dispatchers.Main) { model.save() }
            assertEquals(origin, model.awaitIdle().libraries?.selected)
            val reloaded = DesktopLibraryStore(directory).load()
            assertEquals(originalId, reloaded.servers.single().serverId)
            assertEquals(origin, reloaded.selected)

            val picker = model.awaitIdle()
            withContext(Dispatchers.Main) {
                model.add()
                model.changeAddress("invalid")
                model.back()
            }
            assertEquals(picker, model.awaitIdle())

            withContext(Dispatchers.Main) {
                identity = "00000000-0000-4000-8000-000000000002"
                model.select(origin)
            }
            assertEquals(ProbeResult.IdentityChanged, model.awaitIdle().result)
            assertEquals(reloaded, store.load())
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun staleWritesCannotOverwriteAnotherWindow() = runBlocking {
        val directory = createTempDirectory("nahhasio-libraries-")
        try {
            val first = DesktopLibraryStore(directory)
            val second = DesktopLibraryStore(directory)
            val empty = second.load()
            val library = SavedLibrary("https://library.test", "Fixture", null)
            val saved = Libraries(library.origin, listOf(library))

            first.save(empty, saved)
            assertFailsWith<IOException> { second.save(empty, empty) }
            assertEquals(saved, second.load())
            second.save(saved, Libraries(servers = listOf(library)))
            assertNull(first.load().selected)
            assertEquals("rw-------", PosixFilePermissions.toString(
                Files.getPosixFilePermissions(directory.resolve("libraries-v1.json")),
            ))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}

internal suspend fun ConnectionViewModel.awaitIdle() = withTimeout(15_000) { state.first { !it.busy } }
