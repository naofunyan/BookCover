package com.naofunyan.bookcover.data

import android.util.Log
import com.naofunyan.bookcover.storage.DirectFileStorageAccessor
import com.naofunyan.bookcover.storage.StorageAccessor
import java.io.File

enum class KoReaderPatchResult {
    INSTALLED,
    ALREADY_UP_TO_DATE,
    REMOVED,
    ALREADY_ABSENT,
    ROOT_MISSING,
    SKIPPED_READ_ONLY,
    ERROR
}

/**
 * Manages the optional live-progress helper Lua patch inside KOReader's `patches/` folder so
 * document sidecars (`metadata.<ext>.lua`) flush ~1s after page turns instead of waiting for
 * sleep/exit. Only writes on direct-file flavors (`github`/`fdroid`) when KOReader is enabled.
 */
object KoReaderPatchManager {

    private const val TAG = "KoReaderPatchManager"
    const val PATCH_DIR_NAME = "patches"
    const val PATCH_FILE_NAME = "2-bookcover-live-progress.lua"
    internal const val PATCH_MARKER = "BookCover live progress helper patch for KOReader"
    private const val MAX_PATCH_BYTES = 16_384L

    internal val PATCH_LUA_CONTENT: String = """
        -- $PATCH_MARKER
        -- Flushes document progress (metadata.<ext>.lua) ~1s after page turns so
        -- BookCover updates Pictures/cover.png BEFORE Boox enters standby.

        local Event = require("ui/event")
        local ReaderUI = require("apps/reader/readerui")
        local UIManager = require("ui/uimanager")

        local FLUSH_DELAY_SECONDS = 1.0
        local RESUME_FLUSH_DELAY_SECONDS = 0.3

        local function scheduleBookCoverFlush(reader_ui, delay_seconds)
            if not reader_ui or not reader_ui.document then
                return
            end
            if not reader_ui._bookcover_flush_cb then
                reader_ui._bookcover_flush_cb = function()
                    if not reader_ui.document or not reader_ui.doc_settings then
                        return
                    end
                    reader_ui:handleEvent(Event:new("SaveSettings"))
                    reader_ui.doc_settings:flush()
                end
            end
            UIManager:unschedule(reader_ui._bookcover_flush_cb)
            UIManager:scheduleIn(delay_seconds or FLUSH_DELAY_SECONDS, reader_ui._bookcover_flush_cb)
        end

        local orig_onPageUpdate = ReaderUI.onPageUpdate
        function ReaderUI:onPageUpdate(pageno)
            scheduleBookCoverFlush(self)
            if orig_onPageUpdate then
                return orig_onPageUpdate(self, pageno)
            end
        end

        local orig_onPosUpdate = ReaderUI.onPosUpdate
        function ReaderUI:onPosUpdate(pos, pageno)
            scheduleBookCoverFlush(self)
            if orig_onPosUpdate then
                return orig_onPosUpdate(self, pos, pageno)
            end
        end

        local orig_onResume = ReaderUI.onResume
        function ReaderUI:onResume()
            scheduleBookCoverFlush(self, RESUME_FLUSH_DELAY_SECONDS)
            if orig_onResume then
                return orig_onResume(self)
            end
        end

        local orig_onCloseDocument = ReaderUI.onCloseDocument
        function ReaderUI:onCloseDocument()
            if self._bookcover_flush_cb then
                UIManager:unschedule(self._bookcover_flush_cb)
                self._bookcover_flush_cb = nil
            end
            if orig_onCloseDocument then
                return orig_onCloseDocument(self)
            end
        end
    """.trimIndent() + "\n"

    private fun resolveRootDir(customFolderPath: String?): String {
        val raw = customFolderPath?.takeIf { it.isNotBlank() } ?: KoReaderSource.DEFAULT_DATA_FOLDER
        return KoReaderSource.normalizeStoragePath(raw).trimEnd('/')
    }

    private fun canonicalPrefix(dir: File): String =
        dir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar

    private data class ResolvedPatchTarget(
        val patchesDir: File,
        val patchesCanonicalPrefix: String,
        val patchFile: File
    )

    private fun resolvePatchTarget(
        storageAccessor: DirectFileStorageAccessor,
        customFolderPath: String?,
        createPatchesDir: Boolean
    ): Pair<ResolvedPatchTarget?, KoReaderPatchResult?> {
        val rootDir = storageAccessor.resolveAllowedReadableDir(resolveRootDir(customFolderPath))
            ?: return null to KoReaderPatchResult.ROOT_MISSING

        val rootPrefix = canonicalPrefix(rootDir)
        val patchesDir = File(rootDir, PATCH_DIR_NAME)
        if (!patchesDir.exists()) {
            if (!createPatchesDir) {
                return null to KoReaderPatchResult.ALREADY_ABSENT
            }
            if (!patchesDir.mkdirs() && !patchesDir.isDirectory) {
                return null to KoReaderPatchResult.ERROR
            }
        } else if (!patchesDir.isDirectory) {
            return null to KoReaderPatchResult.ERROR
        }

        val patchesCanonical = patchesDir.canonicalPath
        if (!patchesCanonical.startsWith(rootPrefix)) {
            runCatching { Log.w(TAG, "Rejected patches directory escaping KOReader root") }
            return null to KoReaderPatchResult.ERROR
        }

        val patchesPrefix = patchesCanonical.trimEnd(File.separatorChar) + File.separatorChar
        val patchFile = File(patchesDir, PATCH_FILE_NAME)
        if (!patchFile.canonicalPath.startsWith(patchesPrefix)) {
            runCatching { Log.w(TAG, "Rejected patch file escaping patches directory") }
            return null to KoReaderPatchResult.ERROR
        }

        return ResolvedPatchTarget(patchesDir, patchesPrefix, patchFile) to null
    }

    fun ensurePatchInstalled(
        storageAccessor: StorageAccessor,
        customFolderPath: String? = null
    ): KoReaderPatchResult {
        if (storageAccessor !is DirectFileStorageAccessor || !storageAccessor.hasStoragePermission()) {
            return KoReaderPatchResult.SKIPPED_READ_ONLY
        }
        return try {
            val (target, earlyResult) = resolvePatchTarget(
                storageAccessor = storageAccessor,
                customFolderPath = customFolderPath,
                createPatchesDir = true
            )
            if (target == null) {
                return earlyResult ?: KoReaderPatchResult.ERROR
            }

            val patchFile = target.patchFile
            if (patchFile.exists() && patchFile.isFile) {
                val existing = runCatching { patchFile.readText(Charsets.UTF_8) }.getOrNull()
                if (existing == PATCH_LUA_CONTENT) {
                    return KoReaderPatchResult.ALREADY_UP_TO_DATE
                }
            }

            val tmpFile = File(target.patchesDir, "$PATCH_FILE_NAME.tmp")
            if (!tmpFile.canonicalPath.startsWith(target.patchesCanonicalPrefix)) {
                return KoReaderPatchResult.ERROR
            }
            tmpFile.writeText(PATCH_LUA_CONTENT, Charsets.UTF_8)
            if (!tmpFile.renameTo(patchFile)) {
                patchFile.writeText(PATCH_LUA_CONTENT, Charsets.UTF_8)
                tmpFile.delete()
            }
            KoReaderPatchResult.INSTALLED
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "Failed to install KOReader live-progress patch: ${e.javaClass.simpleName}") }
            runCatching { Log.d(TAG, "KOReader patch install error detail: ${e.message}") }
            KoReaderPatchResult.ERROR
        }
    }

    fun removePatchIfInstalled(
        storageAccessor: StorageAccessor,
        customFolderPath: String? = null
    ): KoReaderPatchResult {
        if (storageAccessor !is DirectFileStorageAccessor || !storageAccessor.hasStoragePermission()) {
            return KoReaderPatchResult.SKIPPED_READ_ONLY
        }
        return try {
            val (target, earlyResult) = resolvePatchTarget(
                storageAccessor = storageAccessor,
                customFolderPath = customFolderPath,
                createPatchesDir = false
            )
            if (target == null) {
                return when (earlyResult) {
                    KoReaderPatchResult.ROOT_MISSING,
                    KoReaderPatchResult.ALREADY_ABSENT -> KoReaderPatchResult.ALREADY_ABSENT
                    else -> KoReaderPatchResult.ERROR
                }
            }

            val patchFile = target.patchFile
            if (!patchFile.exists()) {
                return KoReaderPatchResult.ALREADY_ABSENT
            }
            if (!patchFile.isFile || patchFile.length() > MAX_PATCH_BYTES) {
                return KoReaderPatchResult.ALREADY_ABSENT
            }
            val content = runCatching { patchFile.readText(Charsets.UTF_8) }.getOrNull()
            if (content == null || !content.contains(PATCH_MARKER)) {
                return KoReaderPatchResult.ALREADY_ABSENT
            }

            if (patchFile.delete()) {
                KoReaderPatchResult.REMOVED
            } else {
                KoReaderPatchResult.ERROR
            }
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "Failed to remove KOReader live-progress patch: ${e.javaClass.simpleName}") }
            runCatching { Log.d(TAG, "KOReader patch remove error detail: ${e.message}") }
            KoReaderPatchResult.ERROR
        }
    }

    fun isPatchInstalled(
        storageAccessor: StorageAccessor,
        customFolderPath: String? = null
    ): Boolean {
        if (storageAccessor !is DirectFileStorageAccessor || !storageAccessor.hasStoragePermission()) {
            return false
        }
        return try {
            val (target, _) = resolvePatchTarget(
                storageAccessor = storageAccessor,
                customFolderPath = customFolderPath,
                createPatchesDir = false
            )
            val patchFile = target?.patchFile ?: return false
            if (!patchFile.exists() || !patchFile.isFile || patchFile.length() > MAX_PATCH_BYTES) {
                return false
            }
            patchFile.readText(Charsets.UTF_8).contains(PATCH_MARKER)
        } catch (_: Exception) {
            false
        }
    }
}
