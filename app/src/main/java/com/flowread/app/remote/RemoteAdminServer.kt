package com.flowread.app.remote

import com.flowread.app.data.ArticleImporter
import com.flowread.app.data.ArticleRepository
import com.flowread.app.domain.TextFileDecoder
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Small LAN-only HTTP server for importing and deleting articles from a browser.
 *
 * Deliberately dependency-free: one listening socket, a request parser and a
 * handful of JSON endpoints. Access is protected by a random key that the app
 * shows in the settings screen; the key is remembered in an HttpOnly cookie
 * after the page loads, so the management UI can stay simple.
 */
class RemoteAdminServer(
    private val repository: ArticleRepository,
    private val importer: ArticleImporter,
    private val accessKey: String,
    val port: Int,
    private val scope: CoroutineScope,
) {

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    fun start(): Result<Unit> {
        if (serverSocket != null) return Result.success(Unit)
        return runCatching {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port), 20)
            serverSocket = socket
            acceptJob = scope.launch(Dispatchers.IO) { acceptLoop(socket) }
        }.onFailure {
            runCatching { serverSocket?.close() }
            serverSocket = null
            acceptJob = null
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private suspend fun acceptLoop(server: ServerSocket) {
        while (currentCoroutineContext().isActive) {
            val client = try {
                server.accept()
            } catch (_: Exception) {
                break
            }
            scope.launch(Dispatchers.IO) { handleClient(client) }
        }
    }

    private suspend fun handleClient(client: Socket) {
        client.use { socket ->
            socket.soTimeout = SOCKET_TIMEOUT_MS
            val output = BufferedOutputStream(socket.getOutputStream())
            try {
                val request = readRequest(socket)
                val response = route(request)
                writeResponse(output, response)
            } catch (error: HttpError) {
                writeResponse(output, errorResponse(error.status, error.message ?: "请求失败"))
            } catch (_: Exception) {
                writeResponse(output, errorResponse(500, "服务器处理请求时出错"))
            }
        }
    }

    private suspend fun route(request: HttpRequest): ServerResponse {
        val path = request.path
        if (request.method == "GET" && path == "/favicon.ico") {
            return ServerResponse(204, "text/plain; charset=utf-8", ByteArray(0))
        }
        if (!request.authorized) {
            throw HttpError(401, "访问密钥无效，请使用设置页显示的完整链接")
        }
        if (request.method == "GET" && (path == "/" || path == "/index.html")) {
            return ServerResponse(
                status = 200,
                contentType = "text/html; charset=utf-8",
                body = RemoteAdminPage.html().toByteArray(Charsets.UTF_8),
                headers = listOf(
                    "Set-Cookie: flowread_key=$accessKey; Path=/; HttpOnly; SameSite=Strict; Max-Age=604800",
                ),
            )
        }
        return when {
            request.method == "GET" && path == "/api/health" ->
                json(200, """{"ok":true}""")

            request.method == "GET" && path == "/api/articles" ->
                json(200, articlesJson())

            request.method == "POST" && path == "/api/import" ->
                importResponse(request)

            request.method == "POST" && path == "/api/create" ->
                createResponse(request)

            request.method == "POST" && path == "/api/delete" ->
                deleteResponse(request)

            else -> throw HttpError(404, "找不到该地址")
        }
    }

    private suspend fun articlesJson(): String {
        val rows = repository.observeRows().first()
        return buildString {
            append("""{"articles":[""")
            rows.forEachIndexed { index, row ->
                if (index > 0) append(',')
                append("""{"id":""").append(row.article.id)
                append(""","title":""").append(jsonString(row.article.title))
                append(""","sentences":""").append(row.sentenceCount)
                append(""","createdAt":""").append(row.article.createdAt)
                append('}')
            }
            append("]}")
        }
    }

    private suspend fun importResponse(request: HttpRequest): ServerResponse {
        val contentType = request.headers["content-type"].orEmpty()
        if (!contentType.startsWith("multipart/form-data", ignoreCase = true)) {
            throw HttpError(415, "请使用 multipart/form-data 上传文件")
        }
        val files = parseMultipart(request.body, contentType)
        if (files.isEmpty()) throw HttpError(400, "没有找到上传的 TXT 文件")
        if (files.size > MAX_FILES) throw HttpError(413, "一次最多导入 $MAX_FILES 个文件")

        val results = mutableListOf<ImportResultJson>()
        for (file in files) {
            val result = if (!file.name.lowercase(Locale.ROOT).endsWith(".txt")) {
                ImportResultJson(file.name, null, null, false, "只支持 .txt 文件")
            } else {
                runCatching {
                    val text = TextFileDecoder.decode(file.bytes)
                    importer.importText(file.name, text)
                }.fold(
                    onSuccess = { imported ->
                        ImportResultJson(
                            name = file.name,
                            title = imported.title,
                            sentences = imported.sentenceCount,
                            ok = true,
                            error = null,
                        )
                    },
                    onFailure = { error ->
                        ImportResultJson(
                            name = file.name,
                            title = null,
                            sentences = null,
                            ok = false,
                            error = error.message ?: "导入失败",
                        )
                    },
                )
            }
            results += result
        }

        val imported = results.count { it.ok }
        val failed = results.size - imported
        val body = buildString {
            append("""{"imported":""").append(imported)
            append(""","failed":""").append(failed)
            append(""","results":[""")
            results.forEachIndexed { index, result ->
                if (index > 0) append(',')
                append("""{"name":""").append(jsonString(result.name))
                if (result.title != null) {
                    append(""","title":""").append(jsonString(result.title))
                }
                if (result.sentences != null) {
                    append(""","sentences":""").append(result.sentences)
                }
                append(""","ok":""").append(result.ok)
                if (result.error != null) {
                    append(""","error":""").append(jsonString(result.error))
                }
                append('}')
            }
            append("]}")
        }
        return json(200, body)
    }

    private suspend fun createResponse(request: HttpRequest): ServerResponse {
        val fields = parseQuery(String(request.body, Charsets.UTF_8))
        val content = fields["content"].orEmpty()
        if (content.isBlank()) throw HttpError(400, "请输入文章内容")

        val imported = runCatching {
            importer.importText(
                fileName = null,
                content = content,
                explicitTitle = fields["title"],
            )
        }.getOrElse { error ->
            throw HttpError(400, error.message ?: "创建文章失败")
        }

        val body = buildString {
            append("""{"id":""").append(imported.id)
            append(""","title":""").append(jsonString(imported.title))
            append(""","sentences":""").append(imported.sentenceCount)
            append(""","translated":""").append(imported.translatedCount)
            append(""","translationFailed":""").append(imported.translationFailed)
            append('}')
        }
        return json(200, body)
    }

    private suspend fun deleteResponse(request: HttpRequest): ServerResponse {
        val ids = parseDeleteIds(request)
        if (ids.isEmpty()) throw HttpError(400, "没有指定要删除的文章")
        ids.forEach { id -> runCatching { repository.deleteArticle(id) } }
        return json(200, """{"deleted":${ids.size}}""")
    }

    private fun parseDeleteIds(request: HttpRequest): List<Long> {
        val body = String(request.body, Charsets.UTF_8)
        val contentType = request.headers["content-type"].orEmpty()
        val raw = if (contentType.contains("application/json", ignoreCase = true)) {
            Regex("\"ids\"\\s*:\\s*\\[([^\\]]*)]")
                .find(body)
                ?.groupValues
                ?.get(1)
                .orEmpty()
        } else {
            parseQuery(body)["ids"].orEmpty()
        }
        return Regex("\\d+")
            .findAll(raw)
            .map { it.value.toLong() }
            .distinct()
            .take(MAX_DELETE_IDS)
            .toList()
    }

    private fun parseMultipart(body: ByteArray, contentType: String): List<UploadedFile> {
        val boundary = Regex("boundary=\"?([^\";]+)", RegexOption.IGNORE_CASE)
            .find(contentType)
            ?.groupValues
            ?.get(1)
            ?: throw HttpError(400, "上传格式不正确")
        val delimiter = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val files = mutableListOf<UploadedFile>()
        var cursor = indexOf(body, delimiter, 0)

        while (cursor >= 0) {
            var contentStart = cursor + delimiter.size
            if (startsWith(body, CRLF, contentStart)) contentStart += 2
            if (startsWith(body, DASH_DASH, contentStart)) break

            val headerEnd = indexOf(body, CRLF_CRLF, contentStart)
            if (headerEnd < 0) break
            val headers = String(body, contentStart, headerEnd - contentStart, Charsets.UTF_8)
            val dataStart = headerEnd + CRLF_CRLF.size
            val nextBoundary = indexOf(body, CRLF_DASH_DASH + boundary.toByteArray(), dataStart)
            if (nextBoundary < 0) break

            val disposition = headers.lineSequence()
                .firstOrNull { it.startsWith("Content-Disposition", ignoreCase = true) }
                .orEmpty()
            val fileName = Regex("filename=\"([^\"]*)\"")
                .find(disposition)
                ?.groupValues
                ?.get(1)
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
            if (!fileName.isNullOrBlank()) {
                files += UploadedFile(
                    name = fileName,
                    bytes = body.copyOfRange(dataStart, nextBoundary),
                )
            }

            cursor = indexOf(body, delimiter, nextBoundary + 2)
        }
        return files
    }

    private fun readRequest(socket: Socket): HttpRequest {
        val input = socket.getInputStream()
        val headerBytes = ByteArrayOutputStream()
        var tail = 0
        while (true) {
            val byte = input.read()
            if (byte < 0) throw HttpError(400, "请求不完整")
            headerBytes.write(byte)
            tail = (tail shl 8) or byte
            if (tail == HEADER_END) break
            if (headerBytes.size() > MAX_HEADER_BYTES) throw HttpError(431, "请求头过大")
        }

        val headerText = String(headerBytes.toByteArray(), Charsets.UTF_8)
        val lines = headerText.split("\r\n")
        val requestLine = lines.firstOrNull().orEmpty().split(' ')
        if (requestLine.size < 2) throw HttpError(400, "请求格式不正确")
        val method = requestLine[0].uppercase(Locale.ROOT)
        val target = requestLine[1]

        val headers = lines.drop(1)
            .takeWhile { it.isNotEmpty() }
            .mapNotNull { line ->
                val colon = line.indexOf(':')
                if (colon <= 0) {
                    null
                } else {
                    line.substring(0, colon).trim().lowercase(Locale.ROOT) to
                        line.substring(colon + 1).trim()
                }
            }
            .toMap()

        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length > MAX_BODY_BYTES) throw HttpError(413, "上传内容过大（上限 32 MB）")
        val body = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(body, offset, length - offset)
            if (read < 0) throw HttpError(400, "请求内容不完整")
            offset += read
        }

        val uri = runCatching { URI(target) }.getOrNull() ?: throw HttpError(400, "地址不正确")
        val path = uri.path.orEmpty().ifBlank { "/" }
        val query = parseQuery(uri.rawQuery)
        val cookieKey = cookieValue(headers["cookie"], "flowread_key")
        val key = query["key"] ?: headers["x-flowread-key"] ?: cookieKey

        return HttpRequest(
            method = method,
            path = path,
            headers = headers,
            body = body,
            authorized = key != null && key == accessKey,
        )
    }

    private fun parseQuery(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            raw.split('&')
                .mapNotNull { pair ->
                    if (pair.isBlank()) return@mapNotNull null
                    val key = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
                    val value = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
                    key to value
                }
                .toMap()
        }.getOrDefault(emptyMap())
    }

    private fun cookieValue(cookie: String?, name: String): String? =
        cookie
            ?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')

    private fun json(status: Int, body: String): ServerResponse =
        ServerResponse(status, "application/json; charset=utf-8", body.toByteArray(Charsets.UTF_8))

    private fun errorResponse(status: Int, message: String): ServerResponse =
        json(status, """{"error":${jsonString(message)}}""")

    private fun writeResponse(output: OutputStream, response: ServerResponse) {
        val head = buildString {
            append("HTTP/1.1 ").append(response.status).append(' ')
            append(statusText(response.status)).append("\r\n")
            append("Content-Type: ").append(response.contentType).append("\r\n")
            append("Content-Length: ").append(response.body.size).append("\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            response.headers.forEach { append(it).append("\r\n") }
            append("\r\n")
        }
        output.write(head.toByteArray(Charsets.UTF_8))
        output.write(response.body)
        output.flush()
    }

    private fun statusText(status: Int): String = when (status) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        413 -> "Payload Too Large"
        415 -> "Unsupported Media Type"
        431 -> "Request Header Fields Too Large"
        else -> "Internal Server Error"
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, from: Int): Int {
        if (needle.isEmpty()) return from
        val last = haystack.size - needle.size
        var index = from.coerceAtLeast(0)
        while (index <= last) {
            var match = true
            for (offset in needle.indices) {
                if (haystack[index + offset] != needle[offset]) {
                    match = false
                    break
                }
            }
            if (match) return index
            index++
        }
        return -1
    }

    private fun startsWith(haystack: ByteArray, needle: ByteArray, offset: Int): Boolean {
        if (offset < 0 || offset + needle.size > haystack.size) return false
        for (index in needle.indices) {
            if (haystack[offset + index] != needle[index]) return false
        }
        return true
    }

    private fun jsonString(value: String): String = buildString {
        append('"')
        for (char in value) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') {
                    append("\\u").append(char.code.toString(16).padStart(4, '0'))
                } else {
                    append(char)
                }
            }
        }
        append('"')
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray,
        val authorized: Boolean,
    )

    private data class ServerResponse(
        val status: Int,
        val contentType: String,
        val body: ByteArray,
        val headers: List<String> = emptyList(),
    )

    private data class UploadedFile(val name: String, val bytes: ByteArray)

    private data class ImportResultJson(
        val name: String,
        val title: String?,
        val sentences: Int?,
        val ok: Boolean,
        val error: String?,
    )

    private class HttpError(val status: Int, message: String) : Exception(message)

    private companion object {
        const val MAX_HEADER_BYTES = 32 * 1024
        const val MAX_BODY_BYTES = 32 * 1024 * 1024
        const val MAX_FILES = 50
        const val MAX_DELETE_IDS = 1_000
        const val SOCKET_TIMEOUT_MS = 60_000
        const val HEADER_END = 0x0D0A0D0A
        val CRLF = "\r\n".toByteArray(Charsets.ISO_8859_1)
        val CRLF_CRLF = "\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        val CRLF_DASH_DASH = "\r\n--".toByteArray(Charsets.ISO_8859_1)
        val DASH_DASH = "--".toByteArray(Charsets.ISO_8859_1)
    }
}
