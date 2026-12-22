package com.beatsync.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.Locale

class LibraryScanner(private val context: Context) {

    private val audioExts = setOf("mp3", "m4a", "flac", "opus", "ogg", "wav")

    fun scan(settings: AppSettings): List<LibraryTrack> {
        val result = mutableListOf<LibraryTrack>()

        // 1) Se houver pasta personalizada via SAF
        if (settings.customTreeUri.isNotBlank()) {
            runCatching {
                val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(settings.customTreeUri))
                if (rootDoc != null && rootDoc.isDirectory) {
                    scanDocDir(rootDoc, settings.customFolderLabel.ifBlank { "Pasta personalizada" }, result)
                }
            }
            if (result.isNotEmpty()) return result.sortedBy { it.folderName.lowercase(Locale.ROOT) + "|" + it.title.lowercase(Locale.ROOT) }
        }

        // 2) Escaneia Music/BeatSync via MediaStore (Android 10+) ou diretório público (Android < 10)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.RELATIVE_PATH,
            )
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val args = arrayOf("%BeatSync%")
            val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

            runCatching {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    sortOrder,
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val displayName = cursor.getString(nameCol) ?: continue
                        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        if (ext !in audioExts) continue

                        val rawTitle = cursor.getString(titleCol).orEmpty().ifBlank {
                            displayName.substringBeforeLast('.')
                        }
                        val rawArtist = cursor.getString(artistCol).orEmpty().let {
                            if (it.isBlank() || it == "<unknown>") "BeatSync" else it
                        }
                        val durMs = cursor.getLong(durCol)
                        val size = cursor.getLong(sizeCol)
                        val relPath = cursor.getString(pathCol).orEmpty().trimEnd('/')
                        val folder = relPath.substringAfter("BeatSync/", "").ifBlank { "Geral" }
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

                        result.add(
                            LibraryTrack(
                                id = id.toString(),
                                title = rawTitle,
                                artist = rawArtist,
                                folderName = folder,
                                durationSec = (durMs / 1000L).toInt(),
                                sizeBytes = size,
                                uri = uri.toString(),
                                displayPath = "$relPath/$displayName",
                            )
                        )
                    }
                }
            }
        } else {
            val baseDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "BeatSync")
            if (baseDir.isDirectory) {
                scanLegacyDir(baseDir, "Geral", result)
            }
        }

        return result
    }

    private fun scanDocDir(dir: DocumentFile, folderName: String, out: MutableList<LibraryTrack>) {
        for (doc in dir.listFiles()) {
            if (doc.isDirectory) {
                scanDocDir(doc, doc.name ?: folderName, out)
            } else if (doc.isFile) {
                val name = doc.name ?: continue
                val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                if (ext !in audioExts) continue
                val stem = name.substringBeforeLast('.')
                val parts = stem.split(" - ", limit = 2)
                val title = parts[0].replace(Regex("""^\d+\.\s*"""), "").trim().ifBlank { stem }
                val artist = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "BeatSync" }
                out.add(
                    LibraryTrack(
                        id = doc.uri.toString().hashCode().toString(),
                        title = title,
                        artist = artist,
                        folderName = folderName,
                        durationSec = 0,
                        sizeBytes = doc.length(),
                        uri = doc.uri.toString(),
                        displayPath = "$folderName/$name",
                    )
                )
            }
        }
    }

    private fun scanLegacyDir(dir: File, folderName: String, out: MutableList<LibraryTrack>) {
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) {
                scanLegacyDir(f, f.name, out)
            } else if (f.isFile && f.extension.lowercase(Locale.ROOT) in audioExts) {
                val stem = f.nameWithoutExtension
                val parts = stem.split(" - ", limit = 2)
                val title = parts[0].replace(Regex("""^\d+\.\s*"""), "").trim().ifBlank { stem }
                val artist = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "BeatSync" }
                out.add(
                    LibraryTrack(
                        id = f.absolutePath.hashCode().toString(),
                        title = title,
                        artist = artist,
                        folderName = folderName,
                        durationSec = 0,
                        sizeBytes = f.length(),
                        uri = Uri.fromFile(f).toString(),
                        displayPath = f.absolutePath,
                    )
                )
            }
        }
    }

    fun renameTrack(track: LibraryTrack, newTitle: String, newArtist: String): Boolean {
        val t = newTitle.trim()
        val a = newArtist.trim().ifBlank { track.artist }
        if (t.isBlank()) return false
        return runCatching {
            val uri = Uri.parse(track.uri)
            val ext = track.displayPath.substringAfterLast('.', "mp3")
            val newFileName = TitleFormatter.sanitizeFileName("$t - $a") + ".$ext"
            when (uri.scheme) {
                "content" -> {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    if (doc != null && doc.exists() && doc.renameTo(newFileName)) {
                        true
                    } else {
                        val values = ContentValues().apply {
                            put(MediaStore.Audio.Media.TITLE, t)
                            put(MediaStore.Audio.Media.ARTIST, a)
                            put(MediaStore.Audio.Media.DISPLAY_NAME, newFileName)
                        }
                        context.contentResolver.update(uri, values, null, null) > 0
                    }
                }
                "file" -> {
                    val oldFile = File(uri.path ?: return false)
                    val dest = File(oldFile.parentFile, newFileName)
                    oldFile.renameTo(dest)
                }
                else -> false
            }
        }.getOrDefault(false)
    }

    fun deleteTrack(track: LibraryTrack): Boolean {
        return runCatching {
            val uri = Uri.parse(track.uri)
            when (uri.scheme) {
                "content" -> {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    if (doc != null && doc.exists() && doc.delete()) {
                        true
                    } else {
                        context.contentResolver.delete(uri, null, null) > 0
                    }
                }
                "file" -> File(uri.path ?: return false).delete()
                else -> false
            }
        }.getOrDefault(false)
    }
}
