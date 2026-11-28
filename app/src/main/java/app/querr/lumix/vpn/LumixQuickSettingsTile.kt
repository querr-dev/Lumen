package app.querr.lumix.vpn

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import app.querr.lumix.MainActivity
import app.querr.lumix.domain.model.ServerProfile
import app.querr.lumix.domain.model.VpnState
import app.querr.lumix.domain.repository.LumixRepository
import app.querr.lumix.vpn.state.VpnStateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class LumixQuickSettingsTile : TileService() {

    @Inject lateinit var vpnStateManager: VpnStateManager
    @Inject lateinit var repository: LumixRepository

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listenJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listenJob?.cancel()
        listenJob = tileScope.launch {
            combine(
                vpnStateManager.vpnState,
                repository.observeSelectedProfile(),
            ) { state, profile ->
                state to profile
            }.collect { (state, profile) ->
                updateTileUi(state, profile)
            }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        tileScope.launch {
            val currentState = vpnStateManager.vpnState.value
            when (currentState) {
                is VpnState.Connected, is VpnState.Connecting -> {
                    LumixVpnService.stop(applicationContext)
                }
                else -> {
                    val selectedProfile = repository.observeSelectedProfile().first()
                    if (selectedProfile == null) {
                        openMainActivity(autoConnect = false)
                        return@launch
                    }

                    val prepareIntent = VpnService.prepare(applicationContext)
                    if (prepareIntent != null) {
                        openMainActivity(autoConnect = true)
                    } else {
                        LumixVpnService.start(applicationContext, selectedProfile.id)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }

    private fun updateTileUi(state: VpnState, profile: ServerProfile?) {
        val tile = qsTile ?: return
        tile.label = "Lumix"

        when (state) {
            is VpnState.Connected -> {
                tile.state = Tile.STATE_ACTIVE
                setSubtitleCompat(tile, profile?.name ?: "Подключено")
            }
            is VpnState.Connecting -> {
                tile.state = Tile.STATE_ACTIVE
                setSubtitleCompat(tile, "Подключение…")
            }
            is VpnState.Disconnecting -> {
                tile.state = Tile.STATE_INACTIVE
                setSubtitleCompat(tile, "Отключение…")
            }
            is VpnState.Disconnected, is VpnState.Error -> {
                if (profile != null) {
                    tile.state = Tile.STATE_INACTIVE
                    setSubtitleCompat(tile, "Отключено · ${profile.name}")
                } else {
                    tile.state = Tile.STATE_UNAVAILABLE
                    setSubtitleCompat(tile, "Нет сервера")
                }
            }
        }
        tile.updateTile()
    }

    private fun setSubtitleCompat(tile: Tile, subtitle: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openMainActivity(autoConnect: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_AUTO_CONNECT, autoConnect)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                REQUEST_CODE_OPEN_APP,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        private const val REQUEST_CODE_OPEN_APP = 2001

        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, LumixQuickSettingsTile::class.java),
                )
            }
        }
    }
}
