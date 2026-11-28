package app.querr.lumix.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import app.querr.lumix.BuildConfig
import app.querr.lumix.MainActivity
import app.querr.lumix.domain.model.RoutingMode
import app.querr.lumix.domain.model.ServerProfile
import app.querr.lumix.domain.repository.LumixRepository
import app.querr.lumix.vpn.core.CoreConfigBuilder
import app.querr.lumix.vpn.core.VpnCoreEngine
import app.querr.lumix.vpn.state.VpnStateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class LumixVpnService : VpnService() {

    @Inject lateinit var repository: LumixRepository
    @Inject lateinit var configBuilder: CoreConfigBuilder
    @Inject lateinit var coreEngine: VpnCoreEngine
    @Inject lateinit var stateManager: VpnStateManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectionJob: Job? = null
    private var tunInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val profileId = intent.getStringExtra(EXTRA_PROFILE_ID)
                startVpn(profileId)
            }
            ACTION_STOP -> stopVpn()
        }
        return START_STICKY
    }

    private fun startVpn(requestedProfileId: String?) {
        connectionJob?.cancel()
        connectionJob = serviceScope.launch {
            val settings = repository.observeSettings().first()
            val targetId = requestedProfileId ?: settings.selectedProfileId
            if (targetId == null) {
                stateManager.setError("Не выбран сервер для подключения")
                stopSelf()
                return@launch
            }

            val profile = repository.getProfileById(targetId)
            if (profile == null) {
                stateManager.setError("Выбранный профиль не найден")
                stopSelf()
                return@launch
            }

            stateManager.setConnecting(profile.id)
            LumixQuickSettingsTile.requestUpdate(applicationContext)
            startForegroundWithNotification(
                title = "Lumix — Подключение…",
                subtitle = profile.name,
            )

            // Close any previous tunnel before opening a new one
            coreEngine.stop()
            closeTunInterface()

            val tunFd = establishTunInterface(
                profile = profile,
                routingMode = settings.routingMode,
                splitPackages = settings.splitTunnelPackages,
                allowListMode = settings.splitTunnelAllowListMode,
            )

            if (tunFd == null) {
                stateManager.setError("Не удалось создать TUN-интерфейс (проверьте разрешение VPN)")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }

            tunInterface = tunFd
            val configJson = configBuilder.buildConfig(
                profile = profile,
                routingMode = settings.routingMode,
            )

            val startResult = coreEngine.start(
                context = applicationContext,
                tunFd = tunFd,
                configJson = configJson,
                protectSocket = { fd -> protect(fd) },
            )

            startResult
                .onSuccess {
                    stateManager.setConnected(profile.id)
                    LumixQuickSettingsTile.requestUpdate(applicationContext)
                    startForegroundWithNotification(
                        title = "Lumix подключён",
                        subtitle = "${profile.countryFlag.orEmpty()} ${profile.name} · ${profile.protocolBadge}".trim(),
                    )
                }
                .onFailure { error ->
                    closeTunInterface()
                    stateManager.setError(error.message ?: "Ошибка запуска VPN-ядра")
                    LumixQuickSettingsTile.requestUpdate(applicationContext)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
        }
    }

    private fun stopVpn() {
        connectionJob?.cancel()
        stateManager.setDisconnecting()
        LumixQuickSettingsTile.requestUpdate(applicationContext)
        serviceScope.launch {
            coreEngine.stop()
            closeTunInterface()
            stateManager.setDisconnected()
            LumixQuickSettingsTile.requestUpdate(applicationContext)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun establishTunInterface(
        profile: ServerProfile,
        routingMode: RoutingMode,
        splitPackages: Set<String>,
        allowListMode: Boolean,
    ): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("Lumix (${profile.name})")
            .setMtu(9000)
            .addAddress("172.19.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        // Apply Split Tunneling (Per-App Proxy) or exclude Lumix itself to avoid routing loops
        if (routingMode == RoutingMode.PER_APP && splitPackages.isNotEmpty()) {
            if (allowListMode) {
                splitPackages
                    .filter { it != packageName }
                    .forEach { pkg -> runCatching { builder.addAllowedApplication(pkg) } }
            } else {
                runCatching { builder.addDisallowedApplication(packageName) }
                splitPackages.forEach { pkg -> runCatching { builder.addDisallowedApplication(pkg) } }
            }
        } else {
            runCatching { builder.addDisallowedApplication(packageName) }
        }

        return runCatching { builder.establish() }.getOrNull()
    }

    private fun closeTunInterface() {
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun startForegroundWithNotification(title: String, subtitle: String) {
        ensureNotificationChannel()
        val notification = buildNotification(title, subtitle)
        if (!BuildConfig.IS_TV && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(title: String, subtitle: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LumixVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Отключить", disconnectIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Статус VPN-подключения",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Отображает активное VPN-подключение Lumix"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        closeTunInterface()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "app.querr.lumix.vpn.START"
        const val ACTION_STOP = "app.querr.lumix.vpn.STOP"
        const val EXTRA_PROFILE_ID = "extra_profile_id"

        private const val CHANNEL_ID = "lumix_vpn_status"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context, profileId: String) {
            val intent = Intent(context, LumixVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROFILE_ID, profileId)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LumixVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
