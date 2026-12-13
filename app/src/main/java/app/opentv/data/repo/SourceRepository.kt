/*
 * This file is part of OpenTV.
 * Copyright (C) 2026 The OpenTV Contributors
 * Licensed under the GNU General Public License v3.0 or later.
 */
package app.opentv.data.repo

import app.opentv.data.db.SourceDao
import app.opentv.data.model.Source
import app.opentv.data.model.SourceKind
import app.opentv.data.parser.M3uParser
import app.opentv.data.remote.StalkerApi
import app.opentv.data.remote.XtreamApi
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class SourceRepository(
    private val dao: SourceDao,
    private val api: XtreamApi,
    private val stalkerApi: StalkerApi,
    private val http: OkHttpClient,
) {
    fun observeAll(): Flow<List<Source>> = dao.observeAll()

    suspend fun enabled(): List<Source> = dao.enabled()

    suspend fun byId(id: Long): Source? = dao.byId(id)

    suspend fun save(source: Source): Long = withContext(Dispatchers.IO) {
        val normalised = source.copy(url = normaliseUrl(source.url, source.kind))
        if (source.id == 0L) dao.insert(normalised)
        else {
            dao.update(normalised)
            source.id
        }
    }

    /** Checks credentials and, for M3U, downloads and parses the actual channel list. */
    suspend fun test(source: Source): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            when (source.kind) {
                SourceKind.XTREAM -> {
                    val info = api.authenticate(
                        source.copy(url = normaliseUrl(source.url, source.kind)),
                    )
                    buildString {
                        append("Connected")
                        info.username?.let { append(" as $it") }
                        info.maxConnections?.let { append(" · $it connection(s)") }
                        info.expiryMillis?.let {
                            append(" · expires ${java.text.DateFormat.getDateInstance().format(java.util.Date(it))}")
                        }
                    }
                }
                SourceKind.M3U -> testM3u(source)
                SourceKind.STALKER -> {
                    stalkerApi.handshakeTest(source.copy(url = normaliseUrl(source.url, source.kind)))
                    "Portal accepted the MAC address. Loading channels…"
                }
            }
        }
    }

    private fun testM3u(source: Source): String {
        val local = localFile(source.url)
        if (local != null) {
            when {
                !local.exists() -> error("No file at ${local.path}")
                !local.isFile -> error("${local.path} is a folder, not a playlist file")
                !local.canRead() -> error(
                    "${local.path} cannot be read. A file under " +
                        "Android/data/app.opentv/files needs no permission; elsewhere " +
                        "on shared storage it does.",
                )
                local.length() == 0L -> error("${local.name} is empty")
            }
            val parsed = local.inputStream().use { M3uParser.parse(it, source.id) }
            if (parsed.channels.isEmpty()) error("No channels found. This file is not a readable M3U playlist.")
            return "Playlist valid: ${parsed.channels.size} channel(s) found in ${local.name}."
        }

        val request = Request.Builder()
            .url(normaliseUrl(source.url, source.kind))
            .header("User-Agent", source.userAgent)
            .header("Accept", "application/x-mpegURL, application/vnd.apple.mpegurl, audio/x-mpegurl, text/plain, */*")
            .build()
        // A connection test must not inherit the catalogue client's five-minute ceiling.
        // A bad URL should fail promptly; the actual sync still uses the normal catalogue client.
        val probeClient = http.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        return probeClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Playlist download failed (HTTP ${response.code}).")
            val body = response.body ?: error("The server returned an empty response.")
            val contentType = body.contentType()?.toString().orEmpty()
            val parsed = M3uParser.parse(body.byteStream(), source.id)
            if (parsed.channels.isEmpty()) {
                if (contentType.contains("html", ignoreCase = true)) {
                    error("The URL returned an HTML page, not an M3U playlist. Use the direct playlist URL.")
                }
                error("No channels found in this playlist. Check that the URL points to an M3U file.")
            }
            "Playlist valid: ${parsed.channels.size} channel(s) found."
        }
    }

    companion object {
        /**
         * Users paste all sorts of things. Accept them all rather than making someone guess
         * the format: a trailing slash, a missing scheme, or a full `get.php` URL copied out
         * of a provider's welcome email.
         *
         * For an Xtream source we want the bare host, so API paths are stripped. For an M3U
         * source the URL *is* the playlist — stripping the path there would destroy it, which
         * is why [kind] is not optional.
         *
         * Pure and static so it can be tested without standing up the repository.
         */
        fun normaliseUrl(raw: String, kind: SourceKind): String {
            var url = raw.trim()
            if (url.isEmpty()) return url
            // A playlist can sit on the device itself — generated on a NAS and copied over, or
            // merged from other lists on a PC. Those have no server to be fetched from, and
            // prefixing a scheme turns file:///sdcard/x.m3u into http://file:///sdcard/x.m3u,
            // which no loader can make sense of.
            if (kind == SourceKind.M3U && isLocal(url)) return url
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
                url = "http://$url"
            }
            if (kind == SourceKind.M3U) return url
            // A Stalker portal URL is the portal path itself (e.g. .../stalker_portal or .../c) —
            // stripping Xtream API paths would be wrong; just tidy the trailing slash.
            if (kind == SourceKind.STALKER) return url.trimEnd('/')

            url = url.substringBefore("/player_api.php")
                .substringBefore("/panel_api.php")
                .substringBefore("/get.php")
                .substringBefore("/xmltv.php")
            return url.trimEnd('/')
        }

        /** Whether a playlist address is a file the device can open without a network. */
        fun isLocal(url: String): Boolean = url.trim().startsWith("file://", ignoreCase = true)

        /** The file behind a file:// URL, or null if the address is not one. */
        fun localFile(url: String): File? {
            if (!isLocal(url)) return null
            val trimmed = url.trim()
            runCatching { File(URI(trimmed)) }.getOrNull()?.let { return it }
            val path = trimmed.substring("file://".length)
            if (path.isEmpty()) return null
            return File(if (path.startsWith("/")) path else "/$path")
        }
    }
}
