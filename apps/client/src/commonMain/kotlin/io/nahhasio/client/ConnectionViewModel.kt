package io.nahhasio.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class AddressError { Invalid, Saved }

internal data class ConnectionState(
    val libraries: Libraries? = null,
    val adding: Boolean = false,
    val address: String = "",
    val certificate: HomeCertificate = HomeCertificate("", ""),
    val busy: Boolean = false,
    val addressError: AddressError? = null,
    val storageError: Boolean = false,
    val result: ProbeResult? = null,
    val checkedOrigin: String? = null,
) {
    val showAddForm: Boolean get() = adding || libraries?.servers?.isEmpty() == true

    val homeTrust: HomeCertificate?
        get() = certificate.takeIf { it.certificate.isNotBlank() || it.fingerprint.isNotBlank() }
}

internal class ConnectionViewModel(
    private val normalize: (String) -> String?,
    private val probe: suspend (String, HomeCertificate?) -> ProbeResult,
    private val store: LibraryStore,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ConnectionState())
    val state = mutableState.asStateFlow()
    private var pickerBeforeAdd: ConnectionState? = null

    init {
        reload()
    }

    fun reload() = runAction { current ->
        val saved = store.load()
        val selected = saved.servers.find { !current.adding && it.origin == saved.selected }
        current.copy(
            libraries = saved,
            result = selected?.let { checked(it.origin, it.trust, it.serverId) },
            checkedOrigin = selected?.origin,
        )
    }

    fun add() {
        val current = mutableState.value
        if (current.busy || current.libraries == null || current.libraries.servers.size >= Libraries.limit) return
        pickerBeforeAdd = current
        mutableState.value = ConnectionState(libraries = current.libraries, adding = true)
    }

    fun back() {
        val current = mutableState.value
        if (!current.showAddForm || current.busy) return
        mutableState.value = pickerBeforeAdd?.takeIf { it.libraries == current.libraries }
            ?: ConnectionState(libraries = current.libraries, storageError = current.storageError)
        pickerBeforeAdd = null
    }

    fun navigateBack(onReturnToLogin: (() -> Unit)?): Boolean {
        val current = state.value
        if (current.showAddForm && current.busy) return true
        if (current.adding) {
            back()
            return true
        }
        if (onReturnToLogin == null) return false
        back()
        onReturnToLogin()
        return true
    }

    fun changeAddress(address: String) = changeDraft { copy(address = address.take(2048)) }

    fun changeCertificate(certificate: HomeCertificate) = changeDraft {
        copy(certificate = HomeCertificate(certificate.certificate.take(8192), certificate.fingerprint.take(128)))
    }

    fun check() = runAction { current ->
        val origin = normalize(current.address)
        when {
            origin == null -> current.copy(addressError = AddressError.Invalid)
            current.libraries?.servers?.any { it.origin == origin } == true ->
                current.copy(addressError = AddressError.Saved)
            else -> current.copy(result = probe(origin, current.homeTrust), checkedOrigin = origin)
        }
    }

    fun save() {
        val current = mutableState.value
        val result = current.result as? ProbeResult.Found ?: return
        val origin = current.checkedOrigin ?: return
        val previous = current.libraries ?: return
        if (!current.showAddForm || previous.servers.size >= Libraries.limit) return
        runAction {
            val trust = current.homeTrust
            val verified = checked(origin, trust, result.server.serverId)
            if (verified !is ProbeResult.Found) return@runAction current.copy(result = verified)
            val entry = SavedLibrary(origin, verified.server.name, verified.server.serverId, trust)
            val next = Libraries(origin, previous.servers + entry)
            store.save(previous, next)
            pickerBeforeAdd = null
            ConnectionState(libraries = next, result = verified, checkedOrigin = origin)
        }
    }

    fun select(origin: String) = runAction { current ->
        val previous = current.libraries ?: return@runAction current
        val saved = previous.servers.find { it.origin == origin } ?: return@runAction current
        val result = checked(origin, saved.trust, saved.serverId)
        if (result !is ProbeResult.Found) {
            return@runAction current.copy(result = result, checkedOrigin = origin)
        }
        val next = Libraries(origin, previous.servers.map {
            if (it.origin == origin) it.copy(serverId = result.server.serverId) else it
        })
        if (next != previous) store.save(previous, next)
        current.copy(libraries = next, result = result, checkedOrigin = origin)
    }

    fun remove(origin: String) = runAction { current ->
        val previous = current.libraries ?: return@runAction current
        val next = Libraries(previous.selected?.takeUnless { it == origin }, previous.servers.filter { it.origin != origin })
        if (next != previous) store.save(previous, next)
        ConnectionState(libraries = next)
    }

    private fun changeDraft(change: ConnectionState.() -> ConnectionState) {
        val current = mutableState.value
        if (!current.showAddForm || current.busy) return
        mutableState.value = current.change().copy(addressError = null, result = null, checkedOrigin = null)
    }

    private suspend fun checked(origin: String, trust: HomeCertificate?, expectedId: String?): ProbeResult {
        val result = probe(origin, trust)
        if (expectedId != null && result is ProbeResult.Found &&
            !expectedId.equals(result.server.serverId, ignoreCase = true)
        ) return ProbeResult.IdentityChanged
        return result
    }

    private fun runAction(action: suspend (ConnectionState) -> ConnectionState) {
        val current = mutableState.value
        if (current.busy) return
        val idle = current.copy(addressError = null, storageError = false, result = null)
        mutableState.value = idle.copy(busy = true)
        viewModelScope.launch {
            mutableState.value = try {
                action(idle).copy(busy = false, storageError = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.copy(busy = false, storageError = true)
            }
        }
    }
}
