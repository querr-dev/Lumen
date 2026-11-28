package app.querr.lumix.ui.tv

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import app.querr.lumix.core.network.QrCodeGenerator
import app.querr.lumix.core.network.TvSyncServer
import app.querr.lumix.domain.repository.ImportResult
import app.querr.lumix.domain.repository.LumixRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class TvPairingUiState(
    val qrBitmap: ImageBitmap? = null,
    val hostPortLabel: String = "",
    val sessionId: String = "",
    val statusText: String = "Подготовка QR-кода…",
    val isImporting: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class TvPairingViewModel @Inject constructor(
    private val tvSyncServer: TvSyncServer,
    private val repository: LumixRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TvPairingUiState())
    val uiState: StateFlow<TvPairingUiState> = _uiState.asStateFlow()

    private val _pairingCompleted = MutableSharedFlow<String>()
    val pairingCompleted: SharedFlow<String> = _pairingCompleted.asSharedFlow()

    private var listenJob: Job? = null

    fun startPairingSession() {
        listenJob?.cancel()
        listenJob = viewModelScope.launch {
            _uiState.value = TvPairingUiState(statusText = "Запуск локального приёмника…")
            val sessionResult = withContext(Dispatchers.IO) {
                tvSyncServer.createSessionAndOpenSocket()
            }

            sessionResult.onFailure { err ->
                _uiState.value = TvPairingUiState(
                    statusText = "Ошибка сети",
                    error = err.message ?: "Проверьте подключение ТВ к Wi-Fi или Ethernet",
                )
                return@launch
            }

            val session = sessionResult.getOrThrow()
            val qrBitmap = withContext(Dispatchers.Default) {
                QrCodeGenerator.generate(session.qrUri, sizePx = 560)?.asImageBitmap()
            }

            _uiState.value = TvPairingUiState(
                qrBitmap = qrBitmap,
                hostPortLabel = "${session.target.host}:${session.target.port}",
                sessionId = session.target.session,
                statusText = "Ожидание отправки подписки со смартфона…",
            )

            val received = tvSyncServer.awaitSubscription(session.target.session)
            tvSyncServer.stop()

            received.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    statusText = "Сессия завершена",
                    error = err.message,
                )
                return@launch
            }

            val payload = received.getOrThrow()
            _uiState.value = _uiState.value.copy(
                isImporting = true,
                statusText = "Подписка получена! Загрузка серверов…",
                error = null,
            )

            repository.importFromText(payload.url, payload.name)
                .onSuccess { result ->
                    val message = when (result) {
                        is ImportResult.SubscriptionImported ->
                            "Подписка «${result.subscription.name}» добавлена (${result.profilesCount} серв.)"
                        is ImportResult.ProfilesImported ->
                            "Импортировано серверов: ${result.profiles.size}"
                    }
                    _uiState.value = _uiState.value.copy(isImporting = false, statusText = message)
                    _pairingCompleted.emit(message)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isImporting = false,
                        statusText = "Ошибка импорта подписки",
                        error = err.message,
                    )
                }
        }
    }

    fun stopPairingSession() {
        listenJob?.cancel()
        listenJob = null
        tvSyncServer.stop()
    }

    override fun onCleared() {
        stopPairingSession()
        super.onCleared()
    }
}
