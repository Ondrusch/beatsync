package com.beatsync.app.data

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class EqState(
    val enabled: Boolean = false,
    val presetName: String = "Normal",
    val bassBoostPct: Int = 0, // 0..100
    val bandLevels: List<Int> = listOf(0, 0, 0, 0, 0), // -100..100 (percentual relativo)
    val bandLabels: List<String> = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz"),
)

class AudioFxManager {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    val presets: Map<String, Pair<List<Int>, Int>> = linkedMapOf(
        "Normal" to (listOf(0, 0, 0, 0, 0) to 0),
        "Som Automotivo" to (listOf(85, 55, 10, 45, 70) to 85),
        "Sertanejo" to (listOf(35, 25, 40, 30, 20) to 35),
        "Pop" to (listOf(20, 45, 55, 35, 15) to 30),
        "Rock" to (listOf(65, 30, -10, 45, 70) to 50),
        "Eletrônica" to (listOf(80, 40, 15, 55, 75) to 75),
    )

    fun attachToSession(audioSessionId: Int) {
        release()
        if (audioSessionId <= 0) return
        runCatching {
            val eq = Equalizer(0, audioSessionId)
            val bands = eq.numberOfBands.toInt().coerceAtMost(5)
            val labels = List(bands) { i ->
                val hz = eq.getCenterFreq(i.toShort()) / 1000
                if (hz >= 1000) "${hz / 1000}kHz" else "${hz}Hz"
            }
            equalizer = eq
            if (labels.isNotEmpty()) {
                _state.update { it.copy(bandLabels = labels) }
            }
        }
        runCatching {
            bassBoost = BassBoost(0, audioSessionId)
        }
        applyCurrentSettings()
    }

    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(enabled = enabled) }
        applyCurrentSettings()
    }

    fun selectPreset(name: String) {
        val (bands, bass) = presets[name] ?: return
        _state.update {
            it.copy(
                enabled = name != "Normal" || it.enabled,
                presetName = name,
                bandLevels = bands,
                bassBoostPct = bass,
            )
        }
        applyCurrentSettings()
    }

    fun setBandLevel(bandIndex: Int, pct: Int) {
        val clamped = pct.coerceIn(-100, 100)
        _state.update { cur ->
            val updated = cur.bandLevels.toMutableList()
            if (bandIndex in updated.indices) updated[bandIndex] = clamped
            cur.copy(enabled = true, presetName = "Personalizado", bandLevels = updated)
        }
        applyCurrentSettings()
    }

    fun setBassBoost(pct: Int) {
        val clamped = pct.coerceIn(0, 100)
        _state.update { it.copy(enabled = true, bassBoostPct = clamped) }
        applyCurrentSettings()
    }

    private fun applyCurrentSettings() {
        val s = _state.value
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = s.enabled
                val range = eq.bandLevelRange
                val minLvl = range[0].toInt()
                val maxLvl = range[1].toInt()
                val count = eq.numberOfBands.toInt().coerceAtMost(s.bandLevels.size)
                for (i in 0 until count) {
                    val pct = s.bandLevels[i]
                    val target = if (pct >= 0) {
                        (maxLvl * (pct / 100f)).toInt()
                    } else {
                        (minLvl * (-pct / 100f)).toInt()
                    }
                    eq.setBandLevel(i.toShort(), target.coerceIn(minLvl, maxLvl).toShort())
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = s.enabled && s.bassBoostPct > 0
                if (bb.strengthSupported) {
                    val strength = (s.bassBoostPct * 10).coerceIn(0, 1000).toShort()
                    bb.setStrength(strength)
                }
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
    }
}
