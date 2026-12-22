package com.beatsync.app.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.documentfile.provider.DocumentFile
import java.io.File

/**
 * Ferramentas avançadas para a biblioteca offline:
 * - Exportação para Pendrive USB-C / OTG no modo Pioneer (sequencial numerado)
 * - Verificador de integridade (arquivos corrompidos ou 0 KB)
 * - Editor de tags ID3 e capa offline via FFmpeg nativo (-c:a copy, sem perda!)
 * - Definir qualquer música ou trecho cortado como Toque do celular
 */
object LibraryToolsHelper {

    fun exportFolderToOtgPioneer(
        context: Context,
        tracks: List<LibraryTrack>,
        destTreeUri: Uri,
        folderName: String,
        onProgress: (Int, Int) -> Unit,
    ): Pair<Int, String> {
        val root = DocumentFile.fromTreeUri(context, destTreeUri)
            ?: return 0 to "Não foi possível abrir a pasta do pendrive."
        val safeFolder = TitleFormatter.sanitizeFileName(folderName.ifBlank { "BeatSync_Pioneer" })
        val subDir = root.findFile(safeFolder)?.takeIf { it.isDirectory }
            ?: root.createDirectory(safeFolder)
            ?: root

        val total = tracks.size
        var copied = 0
        val buf = ByteArray(64 * 1024)

        tracks.forEachIndexed { idx, tr ->
            onProgress(idx + 1, total)
            val ext = tr.displayPath.substringAfterLast('.', "mp3").lowercase()
            val cleanTitle = TitleFormatter.sanitizeFileName("${tr.title} - ${tr.artist}")
            val fileName = String.format("%02d. %s.%s", idx + 1, cleanTitle, ext)
            val mime = when (ext) {
                "m4a" -> "audio/mp4"
                "opus" -> "audio/opus"
                "flac" -> "audio/flac"
                else -> "audio/mpeg"
            }

            runCatching {
                subDir.findFile(fileName)?.delete()
                val outDoc = subDir.createFile(mime, fileName) ?: return@runCatching
                val srcUri = Uri.parse(tr.uri)
                val inp = if (srcUri.scheme == "file" && srcUri.path != null) {
                    File(srcUri.path!!).inputStream()
                } else {
                    context.contentResolver.openInputStream(srcUri)
                } ?: return@runCatching

                inp.use { ins ->
                    context.contentResolver.openOutputStream(outDoc.uri)?.use { outs ->
                        while (true) {
                            val r = ins.read(buf)
                            if (r <= 0) break
                            outs.write(buf, 0, r)
                        }
                        outs.flush()
                    }
                }
                copied++
                // Pequeno atraso para garantir ordem de entrada FAT32 no rádio Pioneer
                Thread.sleep(25L)
            }
        }
        return copied to "✓ $copied/$total faixa(s) exportada(s) em '$safeFolder' (Modo Pioneer)!"
    }

    fun findCorruptedTracks(context: Context, tracks: List<LibraryTrack>): List<LibraryTrack> {
        val bad = mutableListOf<LibraryTrack>()
        for (tr in tracks) {
            if (tr.sizeBytes < 16_384L) {
                bad.add(tr)
                continue
            }
            val ok = runCatching {
                val mmr = MediaMetadataRetriever()
                try {
                    val uri = Uri.parse(tr.uri)
                    if (uri.scheme == "file" && uri.path != null) {
                        mmr.setDataSource(uri.path)
                    } else {
                        mmr.setDataSource(context, uri)
                    }
                    val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    dur > 1000L
                } finally {
                    runCatching { mmr.release() }
                }
            }.getOrDefault(false)
            if (!ok) bad.add(tr)
        }
        return bad
    }

    private fun resolveNativeFfmpegEnv(context: Context): Pair<String, String>? {
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val baseDir = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val ffmpegUsr = File(baseDir, "ffmpeg/usr")
        val pythonUsr = File(baseDir, "python/usr")
        val bin = listOf(
            File(nativeLibDir, "libffmpeg.so"),
            File(ffmpegUsr, "bin/ffmpeg"),
        ).firstOrNull { it.isFile } ?: return null
        val ldDirs = listOf(
            File(pythonUsr, "lib"),
            File(ffmpegUsr, "lib"),
            File(nativeLibDir),
        ).filter { it.isDirectory }.joinToString(":") { it.absolutePath }
        return bin.absolutePath to ldDirs
    }

    fun editTrackTagsAndCover(
        context: Context,
        track: LibraryTrack,
        newTitle: String,
        newArtist: String,
        newAlbum: String,
        newCoverUri: Uri?,
    ): Pair<Boolean, String> {
        val (ffmpeg, ldPath) = resolveNativeFfmpegEnv(context)
            ?: return false to "FFmpeg nativo indisponível."
        val ext = track.displayPath.substringAfterLast('.', "mp3").lowercase()
        val tmpDir = File(context.cacheDir, "tag_edit_${System.currentTimeMillis()}").apply { mkdirs() }
        return try {
            val inFile = File(tmpDir, "in.$ext")
            val outFile = File(tmpDir, "out.$ext")
            val srcUri = Uri.parse(track.uri)
            val inp = if (srcUri.scheme == "file" && srcUri.path != null) {
                File(srcUri.path!!).inputStream()
            } else {
                context.contentResolver.openInputStream(srcUri)
            } ?: return false to "Não foi possível ler o arquivo original."
            inp.use { ins -> inFile.outputStream().use { ins.copyTo(it) } }

            val coverFile: File? = if (newCoverUri != null) {
                val cf = File(tmpDir, "cover.jpg")
                context.contentResolver.openInputStream(newCoverUri)?.use { ins ->
                    cf.outputStream().use { ins.copyTo(it) }
                }
                if (cf.isFile && cf.length() > 500) cf else null
            } else null

            val cmd = mutableListOf(ffmpeg, "-y", "-hide_banner", "-loglevel", "error", "-i", inFile.absolutePath)
            if (coverFile != null) {
                cmd.addAll(listOf("-i", coverFile.absolutePath, "-map", "0:a:0", "-map", "1:v:0", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"))
            } else {
                cmd.addAll(listOf("-map", "0"))
            }
            cmd.addAll(listOf("-c:a", "copy"))
            if (ext == "mp3") cmd.addAll(listOf("-id3v2_version", "3"))
            if (newTitle.isNotBlank()) cmd.addAll(listOf("-metadata", "title=${newTitle.trim()}"))
            if (newArtist.isNotBlank()) cmd.addAll(listOf("-metadata", "artist=${newArtist.trim()}"))
            if (newAlbum.isNotBlank()) cmd.addAll(listOf("-metadata", "album=${newAlbum.trim()}"))
            cmd.add(outFile.absolutePath)

            val pb = ProcessBuilder(cmd)
            if (ldPath.isNotBlank()) {
                val curLd = pb.environment()["LD_LIBRARY_PATH"].orEmpty()
                pb.environment()["LD_LIBRARY_PATH"] = if (curLd.isBlank()) ldPath else "$ldPath:$curLd"
            }
            val proc = pb.start()
            val code = proc.waitFor()
            if (code != 0 || !outFile.isFile || outFile.length() < 4096) {
                return false to "FFmpeg não conseguiu atualizar as tags (código $code)."
            }

            // Grava de volta no arquivo original
            if (srcUri.scheme == "file" && srcUri.path != null) {
                val target = File(srcUri.path!!)
                outFile.inputStream().use { ins -> target.outputStream().use { ins.copyTo(it) } }
            } else {
                context.contentResolver.openOutputStream(srcUri, "wt")?.use { outs ->
                    outFile.inputStream().use { it.copyTo(outs) }
                } ?: return false to "Sem permissão para sobrescrever o arquivo."
            }
            true to "✓ Tags/capa atualizadas com sucesso!"
        } catch (e: Exception) {
            false to "Erro ao editar tags: ${e.message}"
        } finally {
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    fun setAsRingtone(context: Context, track: LibraryTrack): Pair<Boolean, String> {
        if (!Settings.System.canWrite(context)) {
            runCatching {
                val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            return false to "Ative 'Modificar configurações do sistema' para o BeatSync e tente novamente."
        }
        return runCatching {
            val ext = track.displayPath.substringAfterLast('.', "mp3").lowercase()
            val safeName = TitleFormatter.sanitizeFileName("${track.title} - ${track.artist}") + ".$ext"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.TITLE, track.title)
                put(MediaStore.MediaColumns.MIME_TYPE, if (ext == "m4a") "audio/mp4" else "audio/mpeg")
                put(MediaStore.Audio.Media.IS_RINGTONE, true)
                put(MediaStore.Audio.Media.IS_NOTIFICATION, false)
                put(MediaStore.Audio.Media.IS_ALARM, false)
                put(MediaStore.Audio.Media.IS_MUSIC, false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES + "/BeatSync")
                }
            }
            val destUri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return false to "Não foi possível criar arquivo em Toques."
            val srcUri = Uri.parse(track.uri)
            val inp = if (srcUri.scheme == "file" && srcUri.path != null) {
                File(srcUri.path!!).inputStream()
            } else {
                context.contentResolver.openInputStream(srcUri)
            } ?: return false to "Arquivo de áudio inacessível."

            inp.use { ins ->
                context.contentResolver.openOutputStream(destUri)?.use { outs ->
                    ins.copyTo(outs)
                }
            }
            RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, destUri)
            true to "✓ '${track.title}' definido como toque do celular!"
        }.getOrElse { e ->
            false to "Erro ao definir toque: ${e.message}"
        }
    }
}
