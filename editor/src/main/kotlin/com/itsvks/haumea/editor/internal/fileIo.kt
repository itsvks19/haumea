package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.SaveOptions
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.event.TextChanged
import com.itsvks.haumea.native.RopeBuilder
import com.itsvks.haumea.text.Buffer
import com.itsvks.haumea.text.BufferSnapshot
import com.itsvks.haumea.text.LineEnding
import com.itsvks.haumea.text.detectLineEnding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Writer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import kotlin.math.min

private const val BYTE_TAB: Byte = 0x09
private const val BYTE_LF: Byte = 0x0A
private const val BYTE_CR: Byte = 0x0D
private const val BYTE_SPACE: Byte = 0x20

/**
 * Streams UTF-8 byte chunks through optional [SaveOptions] cleanup transforms while keeping every
 * emitted slice valid UTF-8.
 */
internal fun streamUtf8ChunksWithHygiene(
    readNextChunk: () -> ByteArray,
    options: SaveOptions,
    lineEnding: LineEnding,
    emit: (ByteArray, Int, Int) -> Unit,
) {
    val trim = options.trimTrailingWhitespace
    val ensureEol = options.ensureFinalNewline

    if (!trim && !ensureEol) {
        while (true) {
            val chunk = readNextChunk()
            if (chunk.isEmpty()) break
            emit(chunk, 0, chunk.size)
        }
        return
    }

    var pendingWs = if (trim) ByteArray(64) else ByteArray(0)
    var pendingLen = 0
    var sawOutput = false
    var lastByte: Byte = 0

    while (true) {
        val chunk = readNextChunk()
        if (chunk.isEmpty()) break
        if (!trim) {
            emit(chunk, 0, chunk.size)
            sawOutput = true
            lastByte = chunk[chunk.size - 1]
            continue
        }

        var runStart = 0
        for (i in chunk.indices) {
            when (val b = chunk[i]) {
                BYTE_SPACE, BYTE_TAB -> {
                    if (i > runStart) {
                        if (pendingLen > 0) {
                            emit(pendingWs, 0, pendingLen)
                            pendingLen = 0
                        }
                        emit(chunk, runStart, i - runStart)
                        sawOutput = true
                        lastByte = chunk[i - 1]
                    }
                    if (pendingLen == pendingWs.size) {
                        pendingWs = pendingWs.copyOf(pendingWs.size * 2)
                    }
                    pendingWs[pendingLen++] = b
                    runStart = i + 1
                }

                BYTE_LF, BYTE_CR -> {
                    if (i > runStart) {
                        if (pendingLen > 0) emit(pendingWs, 0, pendingLen)
                        emit(chunk, runStart, i - runStart)
                        sawOutput = true
                    }
                    // discard any pending trailing spaces/tabs before the line break
                    pendingLen = 0
                    emit(chunk, i, 1)
                    sawOutput = true
                    lastByte = b
                    runStart = i + 1
                }

                else -> {
                    if (pendingLen > 0) {
                        emit(pendingWs, 0, pendingLen)
                        sawOutput = true
                        lastByte = pendingWs[pendingLen - 1]
                        pendingLen = 0
                    }
                }
            }
        }
        if (runStart < chunk.size) {
            if (pendingLen > 0) {
                emit(pendingWs, 0, pendingLen)
                pendingLen = 0
            }
            emit(chunk, runStart, chunk.size - runStart)
            sawOutput = true
            lastByte = chunk[chunk.size - 1]
        }
    }

    if (ensureEol && sawOutput && lastByte != BYTE_LF && lastByte != BYTE_CR) {
        val eol = lineEnding.separator.toByteArray(StandardCharsets.UTF_8)
        emit(eol, 0, eol.size)
    }
}

internal fun streamUtf8ChunksToOutput(
    readNextChunk: () -> ByteArray,
    output: OutputStream,
    options: SaveOptions = SaveOptions(),
    lineEnding: LineEnding = LineEnding.LF,
    charset: Charset = StandardCharsets.UTF_8,
) {
    if (charset == StandardCharsets.UTF_8) {
        streamUtf8ChunksWithHygiene(
            readNextChunk = readNextChunk,
            options = options,
            lineEnding = lineEnding,
            emit = { buf, off, len -> output.write(buf, off, len) },
        )
        output.flush()
        return
    }

    val encoder = charset.newEncoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)

    // intentionally do not close writer so caller retains ownership of [output]
    val writer = OutputStreamWriter(output, encoder)
    streamUtf8ChunksWithHygiene(
        readNextChunk = readNextChunk,
        options = options,
        lineEnding = lineEnding,
        emit = { buf, off, len -> writer.write(String(buf, off, len, StandardCharsets.UTF_8)) },
    )
    writer.flush()
    output.flush()
}

internal fun BufferSnapshot.streamTo(
    output: OutputStream,
    chunkBytes: Int,
    options: SaveOptions = SaveOptions(),
    lineEnding: LineEnding = LineEnding.LF,
    charset: Charset = StandardCharsets.UTF_8,
) {
    if (!isValid) return

    val safeChunk = chunkBytes.coerceAtLeast(1024)
    var byteOffset = 0L
    streamUtf8ChunksToOutput(
        readNextChunk = {
            val chunk = readChunk(byteOffset, safeChunk)
            byteOffset += chunk.size
            chunk
        },
        output = output,
        options = options,
        lineEnding = lineEnding,
        charset = charset,
    )
}

internal fun BufferSnapshot.streamTo(
    writer: Writer,
    chunkBytes: Int,
    options: SaveOptions = SaveOptions(),
    lineEnding: LineEnding = LineEnding.LF,
) {
    if (!isValid) return
    val safeChunk = chunkBytes.coerceAtLeast(1024)
    var byteOffset = 0L
    streamUtf8ChunksWithHygiene(
        readNextChunk = {
            val chunk = readChunk(byteOffset, safeChunk)
            byteOffset += chunk.size
            chunk
        },
        options = options,
        lineEnding = lineEnding,
        emit = { buf, off, len -> writer.write(String(buf, off, len, StandardCharsets.UTF_8)) },
    )
    writer.flush()
}

internal fun EditorState.writeToOutputImpl(
    output: OutputStream,
    chunkBytes: Int,
    options: SaveOptions,
    charset: Charset,
) {
    val snapshot = buffer.snapshot()
    val ending = lineEnding
    try {
        snapshot.streamTo(output, chunkBytes, options, ending, charset)
    } finally {
        snapshot.free()
    }
}

internal fun EditorState.writeToWriterImpl(writer: Writer, chunkBytes: Int, options: SaveOptions) {
    val snapshot = buffer.snapshot()
    val ending = lineEnding
    try {
        snapshot.streamTo(writer, chunkBytes, options, ending)
    } finally {
        snapshot.free()
    }
}

internal suspend fun EditorState.writeToAsyncImpl(
    output: OutputStream,
    chunkBytes: Int,
    options: SaveOptions,
    charset: Charset,
): Int {
    val snapshot = buffer.snapshot()
    val savedRev = revision
    val ending = lineEnding
    try {
        withContext(Dispatchers.IO) {
            snapshot.streamTo(output, chunkBytes, options, ending, charset)
        }
    } finally {
        snapshot.free()
    }
    return savedRev
}

internal suspend fun EditorState.saveToFileImpl(
    file: File,
    chunkBytes: Int,
    options: SaveOptions,
    charset: Charset,
): Int {
    val snapshot = buffer.snapshot()
    val savedRev = revision
    val ending = lineEnding
    try {
        withContext(Dispatchers.IO) {
            file.outputStream().buffered().use { out ->
                snapshot.streamTo(out, chunkBytes, options, ending, charset)
            }
        }
    } finally {
        snapshot.free()
    }
    return savedRev
}

/**
 * Streams bytes from [input] decoded with [charset] into valid UTF-8 chunks without splitting
 * surrogate pairs across chunk boundaries.
 */
internal fun streamDecodedToUtf8Bytes(
    input: InputStream,
    charset: Charset,
    chunkBytes: Int,
    checkActive: () -> Unit = {},
    emitUtf8: (ByteArray, Int) -> Unit,
) {
    val safeChunk = chunkBytes.coerceAtLeast(1)

    if (charset == StandardCharsets.UTF_8) {
        val buf = ByteArray(safeChunk)
        while (true) {
            checkActive()
            val n = input.read(buf)
            if (n <= 0) break
            emitUtf8(buf, n)
        }
        return
    }

    val decoder = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)

    val reader = InputStreamReader(input, decoder)
    val charBuf = CharArray(safeChunk)
    var carryHighSurrogate = '\u0000'
    var hasCarry = false
    while (true) {
        checkActive()
        val n = reader.read(charBuf, 0, charBuf.size)
        if (n <= 0) break
        val text = if (hasCarry) {
            hasCarry = false
            buildString(n + 1) {
                append(carryHighSurrogate)
                appendRange(charBuf, 0, n)
            }
        } else {
            String(charBuf, 0, n)
        }
        val toEmit = if (text.isNotEmpty() && Character.isHighSurrogate(text[text.length - 1])) {
            carryHighSurrogate = text[text.length - 1]
            hasCarry = true
            text.substring(0, text.length - 1)
        } else {
            text
        }
        if (toEmit.isNotEmpty()) {
            val utf8 = toEmit.toByteArray(StandardCharsets.UTF_8)
            emitUtf8(utf8, utf8.size)
        }
    }
    if (hasCarry) {
        val utf8 = carryHighSurrogate.toString().toByteArray(StandardCharsets.UTF_8)
        emitUtf8(utf8, utf8.size)
    }
}

private fun buildDocFromInputStream(
    input: InputStream,
    langId: String,
    chunkBytes: Int,
    charset: Charset,
    checkActive: () -> Unit,
): Buffer {
    val safeChunk = chunkBytes.coerceAtLeast(1024)
    val builder = RopeBuilder()
    var transferred = false
    try {
        streamDecodedToUtf8Bytes(
            input = input,
            charset = charset,
            chunkBytes = safeChunk,
            checkActive = checkActive,
            emitUtf8 = { buf, len -> builder.pushBytes(buf, len) },
        )
        val doc = builder.finish(langId, parseNow = false)
        transferred = true
        return doc
    } finally {
        if (!transferred) {
            builder.free()
        }
    }
}

internal fun EditorState.installLoadedDoc(newBuffer: Buffer) {
    if (!newBuffer.isValid) return
    if (closed) {
        newBuffer.close()
        return
    }
    val oldLen = length
    cancelActiveParse()
    foldJob?.cancel()
    foldJob = null
    clearUndo()
    val old = buffer
    buffer = newBuffer
    old.close()

    length = buffer.length
    lineCount = buffer.lineCount
    val probeEnd = min(length, 4 * 1024)
    lineEnding = if (probeEnd > 0) detectLineEnding(buffer.substring(0, probeEnd)) else lineEnding
    extraCursors = emptyList()
    cursor = 0
    anchor = 0
    scrollX = 0f
    setScrollYD(0.0)
    composingStart = -1
    composingEnd = -1
    revision++
    textVersion++
    invalidateLayouts()
    resetVisualIndex(lineCount)
    dismissPopups()
    scheduleVcsDiff(debounceMs = 0L)
    if (searchState.isActive) {
        scheduleAsyncSearch(
            query = searchState.query,
            options = searchState.options,
            selectFirst = false,
            fromOffset = 0,
            debounceMs = 0L,
        )
    }
    if (buffer.hasGrammar) {
        scheduleAsyncParse()
    }
    version++
    touchCaret()
    if (hasEventListeners) {
        emit(TextChanged(0, oldLen, "", lineCount))
        emit(SelectionChanged(0, 0, 0, 0))
    }
    imeSync?.invoke()
}

internal suspend fun EditorState.loadFromStreamImpl(
    input: InputStream,
    chunkBytes: Int,
    charset: Charset,
) {
    val langId = language.id
    val parentJob = currentCoroutineContext()[Job]
    val docPtr = withContext(Dispatchers.IO) {
        buildDocFromInputStream(input, langId, chunkBytes, charset) { parentJob?.ensureActive() }
    }
    installLoadedDoc(docPtr)
}

internal suspend fun EditorState.loadFromFileImpl(
    file: File,
    chunkBytes: Int,
    charset: Charset,
) {
    val langId = language.id
    val parentJob = currentCoroutineContext()[Job]
    val docPtr = withContext(Dispatchers.IO) {
        file.inputStream().buffered().use { input ->
            buildDocFromInputStream(input, langId, chunkBytes, charset) { parentJob?.ensureActive() }
        }
    }
    installLoadedDoc(docPtr)
}
