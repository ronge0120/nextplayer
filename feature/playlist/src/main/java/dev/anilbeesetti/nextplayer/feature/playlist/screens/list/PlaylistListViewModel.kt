package dev.anilbeesetti.nextplayer.feature.playlist.screens.list

import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.common.service.system.SystemService
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UDocumentPermissionManager
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UParser
import dev.anilbeesetti.nextplayer.core.data.playlist.M3UWriter
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.media.sync.MediaSynchronizer
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylist
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.ActionState
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class PlaylistListViewModel(
    private val playlistRepository: PlaylistRepository,
    private val mediaRepository: MediaRepository,
    private val m3uParser: M3UParser,
    private val documentPermissionManager: M3UDocumentPermissionManager,
    private val mediaSynchronizer: MediaSynchronizer,
    private val systemService: SystemService,
    @InjectedParam internal var output: Output,
) : MviViewModel<PlaylistListUiState, PlaylistUiAction>() {

    data class Output(val openPlaylist: (Long) -> Unit, val openSettings: () -> Unit)

    private var linkedCreationJob: Job? = null

    private val stateInternal = MutableStateFlow(value = PlaylistListUiState())
    override val state: StateFlow<PlaylistListUiState> = stateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            playlistRepository.observePlaylists().collect { playlists ->
                stateInternal.update {
                    it.copy(playlistsDataState = DataState.Success(value = playlists))
                }
            }
        }
    }

    override fun onAction(action: PlaylistUiAction) {
        when (action) {
            is PlaylistUiAction.Synchronize -> synchronize()

            is PlaylistUiAction.ExportAll -> exportAll()

            is PlaylistUiAction.ClearExport -> stateInternal.update {
                it.copy(exportAllPayload = null)
            }

            is PlaylistUiAction.CreateM3UFile -> createM3UFile(action.uri)

            is PlaylistUiAction.OnSettingsClick -> output.openSettings()

            is PlaylistUiAction.OnPlaylistClick -> output.openPlaylist(action.playlist.id)

            is PlaylistUiAction.ShowCreationChooser -> showCreationDialog(
                PlaylistCreationDialog.CHOOSER,
            )

            is PlaylistUiAction.ChooseLocalPlaylist -> showCreationDialog(
                PlaylistCreationDialog.LOCAL_NAME,
            )

            is PlaylistUiAction.ChooseM3UUrl -> showCreationDialog(PlaylistCreationDialog.M3U_URL)

            is PlaylistUiAction.DismissCreation -> showCreationDialog(PlaylistCreationDialog.NONE)

            is PlaylistUiAction.ShowRenameDialogFor -> stateInternal.update {
                it.copy(
                    showRenameDialogFor = action.playlist,
                    saveActionState = ActionState.Idle,
                )
            }

            is PlaylistUiAction.DismissRenameDialog -> stateInternal.update {
                it.copy(
                    showRenameDialogFor = null,
                    saveActionState = ActionState.Idle,
                )
            }

            is PlaylistUiAction.ShowDeleteDialogFor -> stateInternal.update {
                it.copy(
                    showDeleteDialogFor = action.playlist,
                    saveActionState = ActionState.Idle,
                )
            }

            is PlaylistUiAction.DismissDeleteDialog -> stateInternal.update {
                it.copy(
                    showDeleteDialogFor = null,
                    saveActionState = ActionState.Idle,
                )
            }

            is PlaylistUiAction.CreateLocal -> createLocal(action.name)

            is PlaylistUiAction.CreateM3UUrl -> createM3UUrl(action.url)

            is PlaylistUiAction.Rename -> rename(
                action.playlistId,
                action.name,
            )

            is PlaylistUiAction.Delete -> delete(action.playlistId)
        }
    }

    private fun exportAll() {
        if (state.value.saveActionState.isRunning) return
        viewModelScope.launch {
            stateInternal.update { it.copy(saveActionState = ActionState.Running) }
            try {
                val playlists = (state.value.playlistsDataState as? DataState.Success)
                    ?.value
                    .orEmpty()
                val bytes = ByteArrayOutputStream().use { output ->
                    ZipOutputStream(output).use { zip ->
                        playlists.forEach { summary ->
                            val playlist = playlistRepository.getPlaylist(
                                summary.id,
                            ) ?: return@forEach
                            val safeName = playlist.name.map { character ->
                                if (character in "\\/:*?\"<>|") '_' else character
                            }.joinToString("").ifBlank { "playlist-${playlist.id}" }
                            val playlistWithDisplayTitles = playlist.copy(
                                items = playlist.items.map { item ->
                                    val title = item.title?.takeIf(String::isNotBlank)
                                        ?: mediaRepository.getVideoByUri(item.uri)?.displayName
                                    if (title == null) item else item.copy(title = title)
                                },
                            )
                            zip.putNextEntry(ZipEntry("${playlist.id}_$safeName.m3u"))
                            zip.write(
                                M3UWriter.write(playlistWithDisplayTitles)
                                    .toByteArray(Charsets.UTF_8),
                            )
                            zip.closeEntry()
                        }
                    }
                    output.toByteArray()
                }
                stateInternal.update {
                    it.copy(
                        saveActionState = ActionState.Success,
                        exportAllPayload = Base64.encodeToString(
                            bytes,
                            Base64.NO_WRAP,
                        ),
                    )
                }
            } catch (cancellation: CancellationException) {
                stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
                throw cancellation
            } catch (error: Throwable) {
                stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
                showToast(R.string.playlist_save_failed)
            }
        }
    }

    private fun synchronize() {
        mediaSynchronizer.startSync()
    }

    private fun createM3UFile(uri: Uri) {
        if (linkedCreationJob?.isActive == true) return
        linkedCreationJob = viewModelScope.launch {
            stateInternal.update { it.copy(saveActionState = ActionState.Running) }
            try {
                val parsedPlaylist = m3uParser.parseUri(uri = uri).getOrThrow()
                val playlist = parsedPlaylist.matchLocalVideos(
                    videos = mediaRepository.fetchVideos(),
                )
                require(playlist.items.isNotEmpty()) {
                    "No M3U entries matched local video names"
                }
                val playlistId = playlistRepository.createLocalFromM3U(playlist)
                stateInternal.update {
                    it.copy(
                        creationDialog = PlaylistCreationDialog.NONE,
                        saveActionState = ActionState.Success,
                    )
                }
                output.openPlaylist(playlistId)
            } catch (cancellation: CancellationException) {
                stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
                throw cancellation
            } catch (error: Throwable) {
                stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
                val message = error.message?.takeIf(String::isNotBlank)
                    ?: systemService.getString(R.string.playlist_save_failed)
                systemService.showToast(
                    text = message,
                    duration = Toast.LENGTH_SHORT,
                )
            }
        }
    }

    private fun showCreationDialog(dialog: PlaylistCreationDialog) {
        stateInternal.update {
            it.copy(
                creationDialog = dialog,
                saveActionState = ActionState.Idle,
            )
        }
    }

    private fun createLocal(name: String) {
        save {
            val playlistId = playlistRepository.create(name = name)
            stateInternal.update { it.copy(creationDialog = PlaylistCreationDialog.NONE) }
            output.openPlaylist(playlistId)
        }
    }

    private fun createM3UUrl(url: String) {
        if (linkedCreationJob?.isActive == true) return
        val source = url.trim()
        linkedCreationJob = viewModelScope.launch {
            createM3U(
                type = PlaylistType.M3U_URL,
                source = source,
                showInlineError = true,
            ) { m3uParser.parseUrl(url = source) }
        }
    }

    private suspend fun createM3U(
        type: PlaylistType,
        source: String,
        showInlineError: Boolean,
        parse: suspend () -> Result<M3UPlaylist>,
    ) {
        stateInternal.update { it.copy(saveActionState = ActionState.Running) }
        try {
            val playlist = parse().getOrThrow()
            val playlistId = playlistRepository.createM3U(
                type = type,
                source = source,
                playlist = playlist,
            )
            stateInternal.update {
                it.copy(
                    creationDialog = PlaylistCreationDialog.NONE,
                    saveActionState = ActionState.Success,
                )
            }
            output.openPlaylist(playlistId)
        } catch (cancellation: CancellationException) {
            stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
            throw cancellation
        } catch (error: Throwable) {
            val message = error.message?.takeIf(predicate = String::isNotBlank)
                ?: systemService.getString(R.string.playlist_save_failed)
            if (showInlineError) {
                stateInternal.update {
                    it.copy(
                        saveActionState = ActionState.Failed(
                            value = Error(
                                message,
                                error,
                            ),
                        ),
                    )
                }
            } else {
                stateInternal.update {
                    it.copy(
                        creationDialog = PlaylistCreationDialog.NONE,
                        saveActionState = ActionState.Idle,
                    )
                }
                systemService.showToast(
                    text = message,
                    duration = Toast.LENGTH_SHORT,
                )
            }
        }
    }

    private fun rename(playlistId: Long, name: String) {
        save {
            playlistRepository.rename(
                playlistId = playlistId,
                name = name,
            )
            stateInternal.update { it.copy(showRenameDialogFor = null) }
        }
    }

    private fun delete(playlistId: Long) {
        viewModelScope.launch {
            try {
                val playlist = playlistRepository.getPlaylist(playlistId = playlistId)
                playlistRepository.delete(playlistId = playlistId)
                if (
                    playlist?.type == PlaylistType.M3U_FILE &&
                    playlistRepository.countFilePlaylistsBySource(playlist.source.orEmpty()) == 0
                ) {
                    playlist.source?.let(
                        block = Uri::parse,
                    )?.let(block = documentPermissionManager::release)
                }
                stateInternal.update { it.copy(showDeleteDialogFor = null) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                showToast(R.string.playlist_delete_failed)
            }
        }
    }

    private fun save(block: suspend () -> Unit) {
        if (state.value.saveActionState.isRunning) return
        viewModelScope.launch {
            stateInternal.update { it.copy(saveActionState = ActionState.Running) }
            try {
                block()
                stateInternal.update { it.copy(saveActionState = ActionState.Success) }
            } catch (cancellation: CancellationException) {
                stateInternal.update { it.copy(saveActionState = ActionState.Idle) }
                throw cancellation
            } catch (error: Throwable) {
                stateInternal.update {
                    it.copy(
                        saveActionState = ActionState.Failed(
                            value = Error(
                                systemService.getString(R.string.playlist_save_failed),
                                error,
                            ),
                        ),
                    )
                }
            }
        }
    }

    private fun showToast(messageRes: Int) {
        systemService.showToast(
            text = systemService.getString(stringResId = messageRes),
            duration = Toast.LENGTH_SHORT,
        )
    }
}

enum class PlaylistCreationDialog {
    NONE,
    CHOOSER,
    LOCAL_NAME,
    M3U_URL,
}

data class PlaylistListUiState(
    val playlistsDataState: DataState<List<PlaylistSummary>> = DataState.Loading,
    val saveActionState: ActionState = ActionState.Idle,
    val creationDialog: PlaylistCreationDialog = PlaylistCreationDialog.NONE,
    val showRenameDialogFor: PlaylistSummary? = null,
    val showDeleteDialogFor: PlaylistSummary? = null,
    val exportAllPayload: String? = null,
)

sealed interface PlaylistUiAction {
    data object Synchronize : PlaylistUiAction
    data object ExportAll : PlaylistUiAction
    data object ClearExport : PlaylistUiAction
    data class CreateM3UFile(val uri: Uri) : PlaylistUiAction

    data object OnSettingsClick : PlaylistUiAction
    data class OnPlaylistClick(val playlist: PlaylistSummary) : PlaylistUiAction
    data object ShowCreationChooser : PlaylistUiAction
    data object ChooseLocalPlaylist : PlaylistUiAction
    data object ChooseM3UUrl : PlaylistUiAction
    data object DismissCreation : PlaylistUiAction
    data class ShowRenameDialogFor(val playlist: PlaylistSummary) : PlaylistUiAction
    data object DismissRenameDialog : PlaylistUiAction
    data class ShowDeleteDialogFor(val playlist: PlaylistSummary) : PlaylistUiAction
    data object DismissDeleteDialog : PlaylistUiAction
    data class CreateLocal(val name: String) : PlaylistUiAction
    data class CreateM3UUrl(val url: String) : PlaylistUiAction
    data class Rename(val playlistId: Long, val name: String) : PlaylistUiAction
    data class Delete(val playlistId: Long) : PlaylistUiAction
}
