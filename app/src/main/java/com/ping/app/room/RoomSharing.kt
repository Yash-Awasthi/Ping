package com.ping.app.room

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.ping.app.room.RoomProtocol.FileMeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * What this phone offers the room: the files, how to read each one, and the folder walker that turns
 * a picked tree into a flat listing.
 *
 * The hub only has to say "the listing changed"; a guest re-announces it upwards and a host re-merges
 * everyone's. Keeping the openers here means a file the picker has since lost still fails at transfer
 * time with a refused stream rather than at share time with nothing.
 */
internal class RoomSharing(
    // Resolved on use: a room with nothing shared never needs the resolver, and a unit test can drive
    // the hub with a context that has none.
    private val resolver: () -> ContentResolver,
    private val scope: CoroutineScope,
    private val host: Host,
) {
    internal interface Host {
        fun state(): RoomState

        fun setShared(shared: List<FileMeta>)

        /** Tell whoever is in the room that this phone's listing changed. */
        fun listingChanged()
    }

    private val openers = ConcurrentHashMap<String, () -> InputStream?>()
    private var nextLocalId = 1

    fun addFiles(uris: List<Uri>) {
        scope.launch {
            // Hashing a file reads it whole, so nothing of that lands on the control thread.
            val metas = withContext(Dispatchers.IO) { uris.mapNotNull { uri -> describe(uri)?.let { it to uri } } }
            metas.forEach { (meta, uri) -> addShared(meta) { resolver().openInputStream(uri) } }
        }
    }

    /**
     * Offers every file under a picked folder, subfolders included, up to the per-member cap. Each
     * file keeps its folder path, starting with the picked folder's own name.
     */
    fun addFolder(tree: Uri) {
        scope.launch {
            val files = withContext(Dispatchers.IO) { listTree(tree) }
            files.forEach { (doc, meta) -> addShared(meta) { resolver().openInputStream(doc) } }
        }
    }

    /** Offers a file whose bytes come from [opener] each time someone asks for it. */
    fun addShared(
        meta: FileMeta,
        opener: () -> InputStream?,
    ) {
        scope.launch {
            if (openers.size >= RoomProtocol.MAX_FILES_PER_MEMBER) return@launch
            val id = "f${nextLocalId++}"
            openers[id] = opener
            host.setShared(host.state().shared + meta.copy(id = id))
            host.listingChanged()
        }
    }

    fun removeShared(localId: String) {
        scope.launch {
            openers.remove(localId)
            host.setShared(host.state().shared.filterNot { it.id == localId })
            host.listingChanged()
        }
    }

    /** The bytes for a file this phone offers, or null once the picker no longer grants them. */
    fun opener(localId: String): InputStream? = openers[localId]?.let { runCatching { it() }.getOrNull() }

    /** A new room starts with an empty shared list and its own numbering. */
    fun reset() {
        openers.clear()
        nextLocalId = 1
    }

    private fun listTree(tree: Uri): List<Pair<Uri, FileMeta>> {
        val out = mutableListOf<Pair<Uri, FileMeta>>()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val columns =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
            )
        val rootName =
            runCatching {
                resolver()
                    .query(
                        DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
                        columns,
                        null,
                        null,
                        null,
                    )?.use { c -> if (c.moveToFirst()) c.getString(1) else null }
            }.getOrNull()
        val pending = ArrayDeque(listOf(rootId to RoomProtocol.childPath("", rootName)))
        while (pending.isNotEmpty() && out.size < RoomProtocol.MAX_FILES_PER_MEMBER) {
            val (dirId, path) = pending.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId)
            runCatching {
                resolver().query(children, columns, null, null, null)?.use { c ->
                    while (c.moveToNext() && out.size < RoomProtocol.MAX_FILES_PER_MEMBER) {
                        val id = c.getString(0)
                        if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                            pending += id to RoomProtocol.childPath(path, c.getString(1))
                            continue
                        }
                        val size = if (c.isNull(3)) continue else c.getLong(3)
                        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        out += doc to
                            FileMeta(
                                "",
                                RoomProtocol.safeName(c.getString(1)),
                                size,
                                path,
                                digest(doc, size),
                            )
                    }
                }
            }.onFailure { Timber.w(it, "Could not list folder") }
        }
        return out
    }

    private fun describe(uri: Uri): FileMeta? =
        runCatching {
            var name: String? = null
            var size = -1L
            resolver().query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let {
                        size = c.getLong(it)
                    }
                }
            }
            if (size < 0) size = resolver().openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
            if (size < 0) {
                null
            } else {
                FileMeta("", RoomProtocol.safeName(name ?: uri.lastPathSegment), size, sha256 = digest(uri, size))
            }
        }.getOrNull()

    /**
     * The digest this phone advertises for [uri]. Bytes it cannot read, and files past
     * [RoomProtocol.MAX_HASH], give "": the receiver still verifies the stream trailer.
     */
    private fun digest(
        uri: Uri,
        size: Long,
    ): String =
        if (size > RoomProtocol.MAX_HASH) {
            ""
        } else {
            runCatching { resolver().openInputStream(uri)?.use(RoomProtocol::digestHex) }.getOrNull().orEmpty()
        }
}
