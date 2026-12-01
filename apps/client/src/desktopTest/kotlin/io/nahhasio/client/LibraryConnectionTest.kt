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
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class LibraryConnectionTest {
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
            model.awaitIdle()
            withContext(Dispatchers.Main) {
                model.add()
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
