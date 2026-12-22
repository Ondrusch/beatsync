package com.beatsync.app.data

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import com.beatsync.app.MediaPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random

data class PlayerState(
    val currentTrack: TrackItem? = null,
    val queue: List<TrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isPreview: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val shuffleEnabled: Boolean = false,
    val repeatEnabled: Boolean = false,
    val radioAutoplayEnabled: Boolean = true,
    val sleepRemainingSec: Int = 0,
    val sleepAtEndOfTrack: Boolean = false,
)

class MiniPlayerManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo = StorageRepo(context.applicationContext)
    private var mediaPlayer: MediaPlayer? = null
    private var fadingOutPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null
    private var sleepJob: Job? = null
    private var crossfadeJob: Job? = null
    private var streamLoadJob: Job? = null
    private var preloadJob: Job? = null
    private var crossfadeTriggeredForTrackId: String? = null
    private var queue: List<TrackItem> = emptyList()
    private var currentIndex: Int = -1
    private var listenTickCounter: Int = 0
    private var activeSlot: Int = 0
    private var preloadedTrackId: String? = null
    private var preloadedFile: File? = null
    val audioFx = AudioFxManager()

    @Volatile
    var crossfadeSec: Int = 0

    var onTrackStarted: ((TrackItem) -> Unit)? = null
    var streamResolver: (suspend (TrackItem, File) -> Boolean)? = null
    var radioFetcher: (suspend (TrackItem, Set<String>) -> List<TrackItem>)? = null
    var onStreamError: ((String) -> Unit)? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    init {
        MediaPlaybackService.onPlayPauseCallback = { scope.launch { togglePlayPause() } }
        MediaPlaybackService.onNextCallback = { scope.launch { playNext() } }
        MediaPlaybackService.onPrevCallback = { scope.launch { playPrevious() } }
        MediaPlaybackService.onStopCallback = { scope.launch { stop() } }
    }

    fun playTrack(track: TrackItem, playableList: List<TrackItem>, fadeInMs: Int = 0): Boolean {
        val uriStr = track.savedUri
        val pathStr = track.savedFilePath
        if (uriStr.isNullOrBlank() && pathStr.isNullOrBlank()) return false

        queue = playableList.filter { !it.savedUri.isNullOrBlank() || !it.savedFilePath.isNullOrBlank() }
        currentIndex = queue.indexOfFirst { it.id == track.id }
        if (currentIndex < 0) {
            queue = listOf(track)
            currentIndex = 0
        }

        if (fadeInMs <= 0) {
            releasePlayerOnly()
        } else {
            // Mantém o player anterior fazendo fade-out enquanto o novo entra
            releaseFadingOutOnly()
            fadingOutPlayer = mediaPlayer
            mediaPlayer = null
        }

        crossfadeTriggeredForTrackId = null
        return try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                if (!uriStr.isNullOrBlank() && uriStr.startsWith("content://")) {
                    setDataSource(context, Uri.parse(uriStr))
                } else if (!pathStr.isNullOrBlank() && File(pathStr).isFile) {
                    setDataSource(pathStr)
                } else if (!uriStr.isNullOrBlank()) {
                    setDataSource(context, Uri.parse(uriStr))
                } else {
                    return false
                }
                setOnCompletionListener {
                    if (_state.value.sleepAtEndOfTrack) {
                        _state.update { it.copy(isPlaying = false, sleepAtEndOfTrack = false, positionMs = it.durationMs) }
                        syncMediaNotification()
                    } else {
                        playNext()
                    }
                }
                prepare()
                audioFx.attachToSession(audioSessionId)
                val spd = _state.value.playbackSpeed
                if (spd != 1.0f) {
                    runCatching { playbackParams = playbackParams.setSpeed(spd) }
                }
                if (fadeInMs > 0) setVolume(0.05f, 0.05f) else setVolume(1f, 1f)
                start()
            }
            mediaPlayer = mp
            val dur = mp.duration.coerceAtLeast(1)
            _state.update {
                it.copy(
                    currentTrack = track,
                    queue = queue,
                    currentIndex = currentIndex,
                    isPlaying = true,
                    isPreview = false,
                    positionMs = 0,
                    durationMs = dur,
                )
            }
            onTrackStarted?.invoke(track)
            if (!track.savedUri.isNullOrBlank()) {
                repo.saveLastPlayedUri(track.savedUri)
            }
            syncMediaNotification()
            if (fadeInMs > 0) {
                runCrossfadeRamp(fadingOutPlayer, mp, fadeInMs)
            }
            startTicker()
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    /**
     * Toca uma prévia já baixada em arquivo temporário no cache (100% imune a HTTP 403 do MediaPlayer
     * com seek instantâneo e início em ~0.3s!).
     */
    fun playLocalPreview(track: TrackItem, previewFile: File): Boolean {
        if (!previewFile.isFile || previewFile.length() < 4096L) return false
        releasePlayerOnly()
        queue = listOf(track)
        currentIndex = 0
        crossfadeTriggeredForTrackId = track.id

        return try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(previewFile.absolutePath)
                setOnCompletionListener {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                    syncMediaNotification()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepare()
                audioFx.attachToSession(audioSessionId)
                setVolume(1f, 1f)
                start()
            }
            mediaPlayer = mp
            val dur = mp.duration.coerceAtLeast(1)
            _state.update {
                it.copy(
                    currentTrack = track,
                    queue = listOf(track),
                    currentIndex = 0,
                    isPlaying = true,
                    isPreview = true,
                    positionMs = 0,
                    durationMs = dur,
                )
            }
            syncMediaNotification()
            startTicker()
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    /**
     * Toca uma prévia por streaming direto (sem baixar arquivo) para conferir a música antes de baixar!
     */
    fun playRemotePreview(track: TrackItem, stream: DirectAudioStream): Boolean {
        releasePlayerOnly()
        queue = listOf(track)
        currentIndex = 0
        crossfadeTriggeredForTrackId = track.id

        return try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(context, Uri.parse(stream.url), mapOf("User-Agent" to stream.userAgent))
                setOnPreparedListener { readyMp ->
                    audioFx.attachToSession(readyMp.audioSessionId)
                    readyMp.setVolume(1f, 1f)
                    readyMp.start()
                    _state.update {
                        it.copy(
                            currentTrack = track,
                            queue = listOf(track),
                            currentIndex = 0,
                            isPlaying = true,
                            isPreview = true,
                            positionMs = 0,
                            durationMs = readyMp.duration.coerceAtLeast(1),
                        )
                    }
                    syncMediaNotification()
                    startTicker()
                }
                setOnCompletionListener {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                    syncMediaNotification()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
            _state.update {
                it.copy(
                    currentTrack = track,
                    queue = listOf(track),
                    currentIndex = 0,
                    isPlaying = false,
                    isPreview = true,
                    positionMs = 0,
                    durationMs = (track.durationSec * 1000).coerceAtLeast(1),
                )
            }
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    private fun runCrossfadeRamp(oldMp: MediaPlayer?, newMp: MediaPlayer, durationMs: Int) {
        crossfadeJob?.cancel()
        crossfadeJob = scope.launch {
            val steps = 20
            val stepDelay = (durationMs / steps).coerceAtLeast(50).toLong()
            for (i in 1..steps) {
                val frac = i.toFloat() / steps.toFloat()
                runCatching { newMp.setVolume(frac, frac) }
                runCatching { oldMp?.setVolume((1f - frac).coerceAtLeast(0f), (1f - frac).coerceAtLeast(0f)) }
                delay(stepDelay)
            }
            releaseFadingOutOnly()
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.75f, 2.0f)
        _state.update { it.copy(playbackSpeed = clamped) }
        mediaPlayer?.let { mp ->
            runCatching {
                val wasPlaying = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(clamped)
                if (!wasPlaying && mp.isPlaying) mp.pause()
            }
        }
    }

    /**
     * Toca uma playlist inteira (ou faixa avulsa) em streaming direto sem precisar baixar!
     * Usa 2 arquivos de cache alternados (~5 MB máx.) + pré-carregamento da próxima faixa.
     */
    fun playStreamQueue(tracks: List<TrackItem>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        queue = tracks
        val effectiveIdx = if (shuffle && startIndex == 0 && tracks.size > 1) {
            Random.nextInt(tracks.size)
        } else {
            startIndex.coerceIn(0, tracks.lastIndex)
        }
        currentIndex = effectiveIdx
        _state.update { it.copy(shuffleEnabled = shuffle) }
        playQueueItemAt(effectiveIdx)
    }

    private fun isLocalPlayable(track: TrackItem): Boolean {
        return !track.savedUri.isNullOrBlank() || (!track.savedFilePath.isNullOrBlank() && File(track.savedFilePath).isFile)
    }

    private fun playQueueItemAt(index: Int, fadeInMs: Int = 0) {
        if (index !in queue.indices) return
        val target = queue[index]
        if (isLocalPlayable(target)) {
            streamLoadJob?.cancel()
            preloadJob?.cancel()
            playTrack(target, queue, fadeInMs = fadeInMs)
        } else {
            playStreamAtIndex(index)
        }
    }

    private fun slotFile(slot: Int): File = File(context.cacheDir, "beatsync_stream_slot$slot.m4a")

    private fun playStreamAtIndex(index: Int, consecutiveFailures: Int = 0) {
        if (index !in queue.indices) return
        val track = queue[index]
        currentIndex = index
        streamLoadJob?.cancel()
        preloadJob?.cancel()
        releasePlayerOnly()

        _state.update {
            it.copy(
                currentTrack = track,
                queue = queue,
                currentIndex = index,
                isPlaying = false,
                isPreview = true,
                isBuffering = true,
                positionMs = 0,
                durationMs = (track.durationSec * 1000).coerceAtLeast(1),
            )
        }
        syncMediaNotification()

        streamLoadJob = scope.launch {
            val readyFile: File? = if (preloadedTrackId == track.id && preloadedFile?.isFile == true && (preloadedFile?.length() ?: 0L) > 4096L) {
                val f = preloadedFile
                activeSlot = if (f?.name?.endsWith("slot1.m4a") == true) 1 else 0
                preloadedTrackId = null
                preloadedFile = null
                f
            } else {
                activeSlot = 1 - activeSlot
                val target = slotFile(activeSlot)
                val ok = withContext(Dispatchers.IO) {
                    runCatching { streamResolver?.invoke(track, target) == true }.getOrDefault(false)
                }
                if (ok && target.isFile && target.length() > 4096L) target else null
            }

            if (!isActive) return@launch
            if (readyFile == null) {
                if (queue.size > 1 && consecutiveFailures < 2) {
                    val nextIdx = computeNextIndex()
                    if (nextIdx in queue.indices && nextIdx != index) {
                        playStreamAtIndex(nextIdx, consecutiveFailures + 1)
                        return@launch
                    }
                }
                _state.update { it.copy(isBuffering = false, isPlaying = false) }
                onStreamError?.invoke("Áudio indisponível para '${track.title}'.")
                return@launch
            }

            startPreparedStreamFile(track, readyFile)
        }
    }

    private fun startPreparedStreamFile(track: TrackItem, audioFile: File) {
        releasePlayerOnly()
        crossfadeTriggeredForTrackId = track.id
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(audioFile.absolutePath)
                setOnCompletionListener {
                    if (_state.value.sleepAtEndOfTrack) {
                        _state.update { it.copy(isPlaying = false, sleepAtEndOfTrack = false, positionMs = it.durationMs) }
                        syncMediaNotification()
                    } else if (queue.size > 1 || _state.value.repeatEnabled || _state.value.radioAutoplayEnabled) {
                        playNext()
                    } else {
                        _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                        syncMediaNotification()
                    }
                }
                setOnErrorListener { _, _, _ ->
                    if (queue.size > 1) playNext() else stop()
                    true
                }
                prepare()
                audioFx.attachToSession(audioSessionId)
                val spd = _state.value.playbackSpeed
                if (spd != 1.0f) {
                    runCatching { playbackParams = playbackParams.setSpeed(spd) }
                }
                setVolume(1f, 1f)
                start()
            }
            mediaPlayer = mp
            val dur = mp.duration.coerceAtLeast(1)
            _state.update {
                it.copy(
                    currentTrack = track,
                    queue = queue,
                    currentIndex = currentIndex,
                    isPlaying = true,
                    isPreview = true,
                    isBuffering = false,
                    positionMs = 0,
                    durationMs = dur,
                )
            }
            onTrackStarted?.invoke(track)
            syncMediaNotification()
            startTicker()
        } catch (_: Exception) {
            _state.update { it.copy(isBuffering = false, isPlaying = false) }
            onStreamError?.invoke("Não foi possível reproduzir '${track.title}'.")
        }
    }

    private fun triggerPreloadNextIfNeeded() {
        if (preloadJob?.isActive == true) return
        val nextIdx = computeNextIndex()
        if (nextIdx !in queue.indices || nextIdx == currentIndex) return
        val nextTrack = queue[nextIdx]
        if (isLocalPlayable(nextTrack) || preloadedTrackId == nextTrack.id) return
        val preloadSlot = 1 - activeSlot
        val target = slotFile(preloadSlot)
        preloadJob = scope.launch(Dispatchers.IO) {
            val ok = runCatching { streamResolver?.invoke(nextTrack, target) == true }.getOrDefault(false)
            if (ok && target.isFile && target.length() > 4096L) {
                preloadedTrackId = nextTrack.id
                preloadedFile = target
            }
        }
    }

    fun playAtIndex(index: Int) {
        if (index in queue.indices) {
            playQueueItemAt(index)
        }
    }

    /**
     * Insere uma faixa logo após a música atual ("Tocar a seguir") sem perder o resto da fila.
     */
    fun playNextInQueue(track: TrackItem) {
        if (queue.isEmpty() || currentIndex !in queue.indices) {
            if (isLocalPlayable(track)) {
                playTrack(track, listOf(track))
            } else {
                playStreamQueue(listOf(track), startIndex = 0)
            }
            return
        }
        val updated = queue.toMutableList()
        val insertPos = (currentIndex + 1).coerceAtMost(updated.size)
        updated.add(insertPos, track)
        queue = updated
        preloadedTrackId = null
        preloadedFile = null
        _state.update { it.copy(queue = queue) }
    }

    fun removeFromQueue(index: Int) {
        if (index !in queue.indices || index == currentIndex) return
        val updated = queue.toMutableList()
        updated.removeAt(index)
        if (index < currentIndex) currentIndex--
        queue = updated
        _state.update { it.copy(queue = queue, currentIndex = currentIndex) }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) return
        val updated = queue.toMutableList()
        val item = updated.removeAt(fromIndex)
        updated.add(toIndex, item)
        currentIndex = when {
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
        queue = updated
        _state.update { it.copy(queue = queue, currentIndex = currentIndex) }
    }

    fun seekTo(positionMs: Int) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0, _state.value.durationMs.coerceAtLeast(1))
        runCatching {
            mp.seekTo(clamped)
            _state.update { it.copy(positionMs = clamped) }
            syncMediaNotification()
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        val totalSec = minutes * 60
        _state.update { it.copy(sleepRemainingSec = totalSec, sleepAtEndOfTrack = false) }
        sleepJob = scope.launch {
            var rem = totalSec
            while (isActive && rem > 0) {
                delay(1000L)
                rem--
                _state.update { it.copy(sleepRemainingSec = rem) }
                if (rem in 1..3) {
                    val vol = rem / 4f
                    runCatching { mediaPlayer?.setVolume(vol, vol) }
                }
            }
            if (isActive) {
                runCatching {
                    mediaPlayer?.let { mp ->
                        if (mp.isPlaying) mp.pause()
                        mp.setVolume(1f, 1f)
                    }
                }
                _state.update { it.copy(isPlaying = false, sleepRemainingSec = 0) }
                syncMediaNotification()
            }
        }
    }

    fun setSleepAtEndOfTrack() {
        cancelSleepTimer()
        _state.update { it.copy(sleepAtEndOfTrack = true, sleepRemainingSec = 0) }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        runCatching { mediaPlayer?.setVolume(1f, 1f) }
        _state.update { it.copy(sleepRemainingSec = 0, sleepAtEndOfTrack = false) }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun toggleRepeat() {
        _state.update { it.copy(repeatEnabled = !it.repeatEnabled) }
    }

    fun toggleRadioAutoplay() {
        _state.update { it.copy(radioAutoplayEnabled = !it.radioAutoplayEnabled) }
    }

    /**
     * Carrega automaticamente as músicas offline do aparelho (lembrando da última tocada)
     * para o Widget e o Auto-Play Bluetooth funcionarem mesmo com o app fechado!
     */
    fun playOfflineAuto(startOffset: Int = 0) {
        scope.launch {
            val tracks = withContext(Dispatchers.IO) {
                runCatching {
                    val settings = repo.loadSettings()
                    LibraryScanner(context).scan(settings).mapIndexed { i, lt -> lt.toTrackItem(i + 1) }
                }.getOrDefault(emptyList())
            }
            if (tracks.isEmpty()) return@launch
            val lastUri = repo.getLastPlayedUri()
            val baseIdx = if (lastUri.isNotBlank()) {
                tracks.indexOfFirst { it.savedUri == lastUri }.takeIf { it >= 0 } ?: 0
            } else 0
            val targetIdx = ((baseIdx + startOffset) % tracks.size + tracks.size) % tracks.size
            playTrack(tracks[targetIdx], tracks)
        }
    }

    fun resumeOrPlayOffline() {
        val mp = mediaPlayer
        if (mp != null) {
            runCatching {
                if (!mp.isPlaying) {
                    mp.setVolume(1f, 1f)
                    mp.start()
                    _state.update { it.copy(isPlaying = true) }
                    startTicker()
                    syncMediaNotification()
                }
            }
        } else {
            playOfflineAuto(0)
        }
    }

    fun pauseIfPlaying() {
        val mp = mediaPlayer ?: return
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
                _state.update { it.copy(isPlaying = false) }
                syncMediaNotification()
            }
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer
        if (mp == null) {
            playOfflineAuto(0)
            return
        }
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
                _state.update { it.copy(isPlaying = false) }
            } else {
                mp.setVolume(1f, 1f)
                mp.start()
                _state.update { it.copy(isPlaying = true) }
                startTicker()
            }
            syncMediaNotification()
        }
    }

    private fun computeNextIndex(): Int {
        if (queue.isEmpty()) return -1
        val cur = _state.value
        return when {
            cur.shuffleEnabled && queue.size > 1 -> {
                var r = Random.nextInt(queue.size)
                if (r == currentIndex) r = (r + 1) % queue.size
                r
            }
            currentIndex + 1 in queue.indices -> currentIndex + 1
            cur.repeatEnabled -> 0
            else -> -1
        }
    }

    fun playNext(useCrossfade: Boolean = false) {
        if (queue.isEmpty()) {
            playOfflineAuto(startOffset = 1)
            return
        }
        val nextIdx = computeNextIndex()
        if (nextIdx in queue.indices) {
            val fadeMs = if (useCrossfade && crossfadeSec > 0) crossfadeSec * 1000 else 0
            playQueueItemAt(nextIdx, fadeInMs = fadeMs)
        } else if (_state.value.isPreview && _state.value.radioAutoplayEnabled && radioFetcher != null) {
            val seed = _state.value.currentTrack ?: return
            _state.update { it.copy(isBuffering = true, isPlaying = false) }
            val playedKeys = queue.map { "${it.title.lowercase()}|${it.artist.lowercase()}" }.toSet()
            scope.launch {
                val more = withContext(Dispatchers.IO) {
                    runCatching { radioFetcher?.invoke(seed, playedKeys).orEmpty() }.getOrDefault(emptyList())
                }
                if (more.isNotEmpty()) {
                    val startAt = queue.size
                    queue = queue + more
                    playStreamAtIndex(startAt)
                } else {
                    _state.update { it.copy(isBuffering = false, isPlaying = false, positionMs = it.durationMs) }
                    syncMediaNotification()
                }
            }
        } else {
            _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
            syncMediaNotification()
        }
    }

    fun playPrevious() {
        if (queue.isEmpty()) {
            playOfflineAuto(startOffset = -1)
            return
        }
        val prevIdx = if (currentIndex > 0) currentIndex - 1 else if (_state.value.repeatEnabled) queue.lastIndex else 0
        playQueueItemAt(prevIdx)
    }

    fun stop() {
        streamLoadJob?.cancel()
        preloadJob?.cancel()
        preloadedTrackId = null
        preloadedFile = null
        cancelSleepTimer()
        releasePlayerOnly()
        _state.update {
            PlayerState(
                playbackSpeed = it.playbackSpeed,
                shuffleEnabled = it.shuffleEnabled,
                repeatEnabled = it.repeatEnabled,
            )
        }
        MediaPlaybackService.stop(context)
    }

    private fun syncMediaNotification() {
        val st = _state.value
        val tr = st.currentTrack ?: return
        MediaPlaybackService.updateNotification(
            context = context,
            title = tr.title,
            artist = tr.artist,
            isPlaying = st.isPlaying,
            durationMs = st.durationMs.toLong(),
            positionMs = st.positionMs.toLong(),
            savedUri = tr.savedUri,
        )
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null) {
                    runCatching {
                        if (mp.isPlaying) {
                            listenTickCounter++
                            if (listenTickCounter >= 14) { // ~5 segundos tocando
                                listenTickCounter = 0
                                repo.addListenSeconds(5L)
                            }
                            val pos = mp.currentPosition
                            val dur = mp.duration.coerceAtLeast(1)
                            _state.update {
                                it.copy(
                                    isPlaying = true,
                                    positionMs = pos,
                                    durationMs = dur,
                                )
                            }
                            // Pré-carrega a próxima faixa de streaming 25s antes de acabar (ou após 12s tocando)
                            if (_state.value.isPreview && queue.size > 1 && (pos > 12_000 || (dur - pos) < 25_000)) {
                                triggerPreloadNextIfNeeded()
                            }
                            // Crossfade automático nos últimos N segundos da faixa
                            val cfMs = crossfadeSec * 1000
                            val curTrack = _state.value.currentTrack
                            if (cfMs > 0 && curTrack != null && !_state.value.isPreview &&
                                !_state.value.sleepAtEndOfTrack &&
                                dur > cfMs + 4000 &&
                                (dur - pos) in 300..cfMs &&
                                crossfadeTriggeredForTrackId != curTrack.id &&
                                computeNextIndex() >= 0
                            ) {
                                crossfadeTriggeredForTrackId = curTrack.id
                                playNext(useCrossfade = true)
                            }
                        }
                    }
                }
                delay(350L)
            }
        }
    }

    private fun releaseFadingOutOnly() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        fadingOutPlayer?.let { old ->
            runCatching { if (old.isPlaying) old.stop() }
            runCatching { old.release() }
        }
        fadingOutPlayer = null
    }

    private fun releasePlayerOnly() {
        tickerJob?.cancel()
        tickerJob = null
        releaseFadingOutOnly()
        audioFx.release()
        mediaPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
    }
}
