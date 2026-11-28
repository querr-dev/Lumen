package app.querr.lumix.ui.screens.themes

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import app.querr.lumix.domain.model.LumixTheme
import app.querr.lumix.ui.theme.ActiveThemeSnapshot
import app.querr.lumix.ui.theme.AppIconManager
import app.querr.lumix.ui.theme.AppIconVariant
import app.querr.lumix.ui.theme.ThemeManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ThemeViewModel @Inject constructor(
    private val themeManager: ThemeManager,
    private val appIconManager: AppIconManager,
) : ViewModel() {

    val snapshot: StateFlow<ActiveThemeSnapshot> = themeManager.themeSnapshotFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ActiveThemeSnapshot(),
        )

    val activeIcon: StateFlow<AppIconVariant> = appIconManager.activeIconFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppIconVariant.DEFAULT,
        )

    val iconUseMonet: StateFlow<Boolean> = appIconManager.iconUseMonetFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false,
        )

    private val _messages = MutableSharedFlow<String>()
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun selectAppIcon(variant: AppIconVariant) {
        viewModelScope.launch {
            appIconManager.selectIcon(variant)
                .onSuccess {
                    _messages.emit("Иконка «${variant.title}» выбрана. Значок на рабочем столе обновится системой")
                }
                .onFailure {
                    _messages.emit(it.message ?: "Не удалось сменить иконку")
                }
        }
    }

    fun setAppIconUseMonet(enabled: Boolean) {
        viewModelScope.launch {
            appIconManager.setUseMonet(enabled)
                .onSuccess {
                    val msg = if (enabled) {
                        "Динамические цвета значка (Monet) включены"
                    } else {
                        "Установлена фирменная палитра значка"
                    }
                    _messages.emit(msg)
                }
                .onFailure {
                    _messages.emit(it.message ?: "Не удалось обновить режим значка")
                }
        }
    }

    fun selectTheme(themeId: String) {
        viewModelScope.launch {
            themeManager.selectTheme(themeId)
        }
    }

    fun setUseMonet(enabled: Boolean) {
        viewModelScope.launch {
            themeManager.setUseMonet(enabled)
        }
    }

    fun saveCustomTheme(theme: LumixTheme, makeActive: Boolean = true, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            themeManager.saveCustomTheme(theme, makeActive = makeActive)
            _messages.emit("Тема «${theme.name.ifBlank { "Пользовательская" }}» сохранена")
            onSaved()
        }
    }

    fun deleteCustomTheme(themeId: String) {
        viewModelScope.launch {
            themeManager.deleteCustomTheme(themeId)
            _messages.emit("Тема удалена")
        }
    }

    fun setGlobalWallpaper(uri: Uri, preOpenedPfd: ParcelFileDescriptor? = null) {
        viewModelScope.launch {
            themeManager.setGlobalWallpaperFromUri(uri, preOpenedPfd)
                .onSuccess { _messages.emit("Обои установлены") }
                .onFailure { _messages.emit(it.message ?: "Не удалось загрузить обои") }
        }
    }

    fun clearGlobalWallpaper() {
        viewModelScope.launch {
            themeManager.clearGlobalWallpaper()
            _messages.emit("Обои убраны")
        }
    }

    fun setGlobalWallpaperAlpha(alpha: Float) {
        viewModelScope.launch {
            themeManager.setGlobalWallpaperAlpha(alpha)
        }
    }

    fun copyWallpaperForEditor(
        uri: Uri,
        preOpenedPfd: ParcelFileDescriptor? = null,
        onCopied: (String) -> Unit,
    ) {
        viewModelScope.launch {
            themeManager.copyWallpaperToInternal(uri, preOpenedPfd)
                .onSuccess { path ->
                    onCopied(path)
                    _messages.emit("Обои добавлены в тему")
                }
                .onFailure { _messages.emit(it.message ?: "Ошибка загрузки изображения") }
        }
    }

    fun exportTheme(theme: LumixTheme, destinationUri: Uri) {
        viewModelScope.launch {
            themeManager.exportThemeToUri(theme, destinationUri)
                .onSuccess { _messages.emit("Тема экспортирована в JSON") }
                .onFailure { _messages.emit(it.message ?: "Ошибка экспорта темы") }
        }
    }

    fun importTheme(sourceUri: Uri, onImported: (LumixTheme) -> Unit = {}) {
        viewModelScope.launch {
            themeManager.importThemeFromUri(sourceUri)
                .onSuccess { imported ->
                    _messages.emit("Тема «${imported.name}» импортирована")
                    onImported(imported)
                }
                .onFailure { _messages.emit(it.message ?: "Неверный файл темы JSON") }
        }
    }
}
