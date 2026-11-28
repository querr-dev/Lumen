package app.querr.lumix.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.querr.lumix.core.common.Formatters
import app.querr.lumix.core.update.AppUpdateState
import app.querr.lumix.core.update.AvailableAppUpdate
import kotlin.math.roundToInt

@Composable
fun AppUpdateDialogHost(
    updateState: AppUpdateState,
    onStartDownload: (AvailableAppUpdate) -> Unit,
    onInstallReadyApk: (java.io.File) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activeUpdate: AvailableAppUpdate = when (updateState) {
        is AppUpdateState.Available -> {
            if (updateState.dismissed) return
            updateState.update
        }
        is AppUpdateState.Downloading -> updateState.update
        is AppUpdateState.ReadyToInstall -> updateState.update
        is AppUpdateState.Error -> updateState.update ?: return
        else -> return
    }

    val context = LocalContext.current
    val isDownloading = updateState is AppUpdateState.Downloading
    val canDismiss = !activeUpdate.isMandatory && !isDownloading

    AlertDialog(
        onDismissRequest = { if (canDismiss) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.SystemUpdateAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Доступно обновление Lumix",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    val sizePart = if (activeUpdate.sizeBytes > 0L) {
                        " · ${Formatters.formatBytes(activeUpdate.sizeBytes)}"
                    } else {
                        ""
                    }
                    Text(
                        text = "${activeUpdate.currentVersion} → ${activeUpdate.latestVersion}$sizePart",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                    ) {
                        Text(
                            text = activeUpdate.changelog,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                when (updateState) {
                    is AppUpdateState.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (updateState.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { updateState.progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    strokeCap = StrokeCap.Round,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    strokeCap = StrokeCap.Round,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                val dlText = if (updateState.totalBytes > 0L) {
                                    "${Formatters.formatBytes(updateState.downloadedBytes)} / ${Formatters.formatBytes(updateState.totalBytes)}"
                                } else {
                                    Formatters.formatBytes(updateState.downloadedBytes)
                                }
                                Text(
                                    text = dlText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (updateState.totalBytes > 0L) {
                                    Text(
                                        text = "${(updateState.progress * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    is AppUpdateState.ReadyToInstall -> {
                        Text(
                            text = "Пакет скачан и проверен по SHA-256. Подтвердите установку в системном окне.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    is AppUpdateState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = updateState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (updateState) {
                is AppUpdateState.Downloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text("Отменить")
                    }
                }
                is AppUpdateState.ReadyToInstall -> {
                    Button(onClick = { onInstallReadyApk(updateState.apkFile) }) {
                        Text("Установить")
                    }
                }
                else -> {
                    Button(onClick = { onStartDownload(activeUpdate) }) {
                        Text(if (updateState is AppUpdateState.Error) "Повторить" else "Обновить")
                    }
                }
            }
        },
        dismissButton = {
            if (!isDownloading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (updateState is AppUpdateState.Error) {
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(activeUpdate.releasePageUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        },
                                    )
                                }
                            },
                        ) {
                            Text("GitHub")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (!activeUpdate.isMandatory) {
                        TextButton(onClick = onDismiss) {
                            Text("Позже")
                        }
                    }
                }
            }
        },
    )
}
