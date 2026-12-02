package com.example.bugtracker.data.remote

import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Simulated REST backend so the demo works without a real server.
 * Toggle [online] from the UI to reproduce failed syncs and retries.
 */
object FakeServerInterceptor : Interceptor {
    val online = MutableStateFlow(true)
    private val store = ConcurrentHashMap<Long, IssueDto>()
    private val ids = AtomicLong(100)
    private val gson = Gson()
    private val json = "application/json".toMediaType()

    override fun intercept(chain: Interceptor.Chain): Response {
        if (!online.value) throw IOException("Network unreachable (simulated offline mode)")
        val req = chain.request()
        val segs = req.url.pathSegments.filter { it.isNotEmpty() }   // [api, issues, {id}]
        val id = segs.getOrNull(2)?.toLongOrNull()
        val body = req.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }

        val (code, payload) = when (req.method) {
            "GET" -> 200 to gson.toJson(store.values.toList())
            "POST" -> {
                val dto = gson.fromJson(body, IssueDto::class.java).copy(id = ids.incrementAndGet())
                store[dto.id!!] = dto; 201 to gson.toJson(dto)
            }
            "PUT" -> if (id != null && store.containsKey(id)) {
                val dto = gson.fromJson(body, IssueDto::class.java).copy(id = id)
                store[id] = dto; 200 to gson.toJson(dto)
            } else 404 to "{}"
            "DELETE" -> if (id != null && store.remove(id) != null) 204 to "" else 404 to "{}"
            else -> 405 to "{}"
        }
        return Response.Builder()
            .request(req).protocol(Protocol.HTTP_1_1).code(code).message("Fake $code")
            .body(payload.toResponseBody(json))
            .build()
    }
}
