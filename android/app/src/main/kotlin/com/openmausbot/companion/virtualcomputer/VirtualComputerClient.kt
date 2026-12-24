package com.openmausbot.companion.virtualcomputer

import kotlinx.coroutines.CancellationException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.UUID

/**
 * Real HTTP client for the two virtual-computer providers named by the user.
 *
 * Instabox (official docs, instabox.sh/docs):
 * - base https://api.instabox.sh ; auth header X-API-Key (or Bearer)
 * - create: POST /v1/machines + Idempotency-Key header, body
 *   {"name": "...", "templateId": "agent-browser"} -> 202 operation
 *   with machineId and operation id; poll GET /v1/operations/{id}
 * - exec: POST /v1/machines/{id}/exec {"cmd": "...", "timeoutSeconds": 60}
 *   -> stdout / stderr / exitCode (sandbox must be running)
 * - kill: DELETE /v1/machines/{id}; list: GET /v1/machines
 *
 * E2B (official docs, docs.e2b.dev):
 * - base https://api.e2b.app ; auth header X-API-Key
 * - create: POST /v2/sandboxes {"templateID": "base", "timeout": 600}
 *   -> sandboxID + envdAccessToken
 * - connect/resume and kill/delete sandboxes under /v2/sandboxes/{id}
 * - exec without an SDK: POST https://sandbox.e2b.app/process.Process/Start
 *   with Connect-framed application/connect+json bytes and headers
 *   E2b-Sandbox-Id, E2b-Sandbox-Port: 49983, X-Access-Token: envdAccessToken
 *
 * Fresh client written from those documented contracts (Apache-2.0 lineage of
 * this app preserved; no GPL code copied). No key is embedded: every call
 * takes the key the adult saved on this phone only.
 */
class VirtualComputerClient(
    private val io: CoroutineContext = Dispatchers.IO,
) {
    data class Outcome(
        val ok: Boolean,
        val messagePt: String,
        val stdout: String = "",
        val stderr: String = "",
        val exitCode: Int? = null,
        val machineId: String? = null,
        val sandboxId: String? = null,
        val envdAccessToken: String? = null,
        val statusText: String? = null,
    )

    // ---------------- Instabox ----------------

    suspend fun instaboxCreate(apiKey: String): Outcome = runIo {
        val body = JSONObject()
            .put("name", "mausbot-virtual")
            .put("templateId", VirtualComputerStore.DEFAULT_INSTABOX_TEMPLATE)
        val res = http(
            method = "POST",
            url = "$INSTABOX_BASE/v1/machines",
            headers = mapOf(
                "X-API-Key" to apiKey,
                "Content-Type" to "application/json",
                "Idempotency-Key" to UUID.randomUUID().toString(),
            ),
            body = body.toString().toByteArray(Charsets.UTF_8),
        )
        if (res.code !in 200..299) return@runIo httpError("Instabox", res)
        val json = parseObject(res.text)
            ?: return@runIo fail("Instabox respondeu algo que não consegui ler (HTTP ${res.code}).")
        val machineId = json.optStringAny("machineId", "machine_id", "id")
        val operationId = json.optStringAny("operationId", "operation_id")
            .ifBlank { if (json.has("type")) json.optStringAny("id") else "" }
        if (machineId.isBlank() && operationId.isBlank()) {
            return@runIo fail("Instabox não devolveu o ID da máquina. Resposta: ${truncate(res.text)}")
        }
        if (operationId.isNotBlank()) {
            val polled = pollInstaboxOperation(apiKey, operationId)
            if (!polled.ok) return@runIo polled.copy(machineId = machineId.ifBlank { null })
        }
        ok(
            messagePt = "Computador virtual Instabox criado: $machineId",
            machineId = machineId.ifBlank { null },
        )
    }

    suspend fun instaboxStatus(apiKey: String, machineId: String): Outcome = runIo {
        val single = http(
            method = "GET",
            url = "$INSTABOX_BASE/v1/machines/$machineId",
            headers = mapOf("X-API-Key" to apiKey),
            body = null,
        )
        if (single.code in 200..299) {
            val st = statusFromJson(parseObject(single.text))
            return@runIo ok(
                messagePt = "Estado Instabox: ${st ?: truncate(single.text)}",
                machineId = machineId, statusText = st,
            )
        }
        // Fallback documented in the SDK quickstart: list machines.
        val list = http(
            method = "GET",
            url = "$INSTABOX_BASE/v1/machines",
            headers = mapOf("X-API-Key" to apiKey),
            body = null,
        )
        if (list.code !in 200..299) return@runIo httpError("Instabox", single)
        val found = findInArrayOrObject(list.text, machineId)
        val st = statusFromJson(found)
        ok(
            messagePt = if (found != null) "Estado Instabox: ${st ?: "máquina encontrada na lista"}"
            else "Máquina $machineId não apareceu na lista do Instabox.",
            machineId = machineId, statusText = st,
        )
    }

    suspend fun instaboxExec(apiKey: String, machineId: String, command: String): Outcome = runIo {
        val payload = JSONObject().put("cmd", command).put("timeoutSeconds", 60)
        val res = http(
            method = "POST",
            url = "$INSTABOX_BASE/v1/machines/$machineId/exec",
            headers = mapOf("X-API-Key" to apiKey, "Content-Type" to "application/json"),
            body = payload.toString().toByteArray(Charsets.UTF_8),
            timeoutSec = 75,
        )
        if (res.code !in 200..299) {
            val hint = if (res.code == 409) " A máquina precisa estar running; use Verificar estado ou crie de novo." else ""
            return@runIo httpError("Instabox", res, hint)
        }
        val json = parseObject(res.text) ?: return@runIo fail("Instabox: resposta do comando ilegível.")
        val exit = when {
            json.has("exitCode") -> json.optInt("exitCode")
            json.has("exit_code") -> json.optInt("exit_code")
            else -> null
        }
        Outcome(
            ok = true,
            messagePt = if (json.optBoolean("timedOut", false)) "O comando estourou o tempo (60s) e foi encerrado."
                else "Comando executado no Instabox (código ${exit ?: "?"}).",
            stdout = json.optString("stdout"),
            stderr = json.optString("stderr"),
            exitCode = exit,
            machineId = machineId,
        )
    }

    suspend fun instaboxDelete(apiKey: String, machineId: String): Outcome = runIo {
        val res = http(
            method = "DELETE",
            url = "$INSTABOX_BASE/v1/machines/$machineId",
            headers = mapOf(
                "X-API-Key" to apiKey,
                "Idempotency-Key" to UUID.randomUUID().toString(),
            ),
            body = null,
        )
        if (res.code !in 200..299 && res.code != 404) return@runIo httpError("Instabox", res)
        ok("Computador virtual Instabox apagado: $machineId", machineId = machineId)
    }

    private suspend fun pollInstaboxOperation(apiKey: String, operationId: String): Outcome {
        repeat(12) { attempt ->
            val res = http(
                method = "GET",
                url = "$INSTABOX_BASE/v1/operations/$operationId?wait=10s",
                headers = mapOf("X-API-Key" to apiKey),
                body = null,
                timeoutSec = 20,
            )
            if (res.code in 200..299) {
                val json = parseObject(res.text)
                val state = statusFromJson(json)?.lowercase().orEmpty()
                when {
                    state.contains("succeed") || state.contains("success") ||
                        state.contains("complete") || state.contains("done") ->
                        return ok("Instabox terminou de criar a máquina.")
                    state.contains("fail") || state.contains("error") ->
                        return fail("O Instabox falhou ao criar a máquina: ${truncate(res.text)}")
                }
            }
            if (attempt < 11) delay(4_000)
        }
        return fail("O Instabox ainda está criando a máquina (operação $operationId). Toque em Verificar estado em instantes.")
    }

    // ---------------- E2B ----------------

    suspend fun e2bCreate(apiKey: String, template: String): Outcome = runIo {
        val body = JSONObject()
            .put("templateID", template.ifBlank { VirtualComputerStore.DEFAULT_E2B_TEMPLATE })
            .put("timeout", 600)
        val res = http(
            method = "POST",
            url = "$E2B_BASE/v2/sandboxes",
            headers = mapOf("X-API-Key" to apiKey, "Content-Type" to "application/json"),
            body = body.toString().toByteArray(Charsets.UTF_8),
        )
        if (res.code !in 200..299) return@runIo httpError("E2B", res)
        val json = parseObject(res.text) ?: return@runIo fail("E2B: resposta de criação ilegível.")
        val sandboxId = json.optStringAny("sandboxID", "sandboxId", "id")
        if (sandboxId.isBlank()) return@runIo fail("E2B não devolveu o ID do sandbox. Resposta: ${truncate(res.text)}")
        Outcome(
            ok = true,
            messagePt = "Computador virtual E2B criado: $sandboxId",
            sandboxId = sandboxId,
            envdAccessToken = json.optStringAny("envdAccessToken", "envd_access_token").ifBlank { null },
        )
    }

    suspend fun e2bConnect(apiKey: String, sandboxId: String): Outcome = runIo {
        val res = http(
            method = "POST",
            url = "$E2B_BASE/v2/sandboxes/$sandboxId/connect",
            headers = mapOf("X-API-Key" to apiKey, "Content-Type" to "application/json"),
            body = JSONObject().put("timeout", 600).toString().toByteArray(Charsets.UTF_8),
        )
        if (res.code !in 200..299) return@runIo httpError("E2B", res)
        val json = parseObject(res.text)
        Outcome(
            ok = true,
            messagePt = "E2B conectado ao sandbox $sandboxId.",
            sandboxId = sandboxId,
            envdAccessToken = json?.optStringAny("envdAccessToken", "envd_access_token")?.ifBlank { null },
        )
    }

    suspend fun e2bStatus(apiKey: String, sandboxId: String): Outcome = runIo {
        val res = http(
            method = "GET",
            url = "$E2B_BASE/v2/sandboxes/$sandboxId",
            headers = mapOf("X-API-Key" to apiKey),
            body = null,
        )
        if (res.code !in 200..299) return@runIo httpError("E2B", res)
        val json = parseObject(res.text)
        val st = statusFromJson(json)
        Outcome(
            ok = true,
            messagePt = "Estado E2B: ${st ?: truncate(res.text)}",
            sandboxId = sandboxId,
            statusText = st,
            envdAccessToken = json?.optStringAny("envdAccessToken", "envd_access_token")?.ifBlank { null },
        )
    }

    suspend fun e2bDelete(apiKey: String, sandboxId: String): Outcome = runIo {
        var res = http(
            method = "DELETE",
            url = "$E2B_BASE/v2/sandboxes/$sandboxId",
            headers = mapOf("X-API-Key" to apiKey),
            body = null,
        )
        if (res.code == 404) {
            res = http(
                method = "DELETE",
                url = "$E2B_BASE/sandboxes/$sandboxId",
                headers = mapOf("X-API-Key" to apiKey),
                body = null,
            )
        }
        if (res.code !in 200..299 && res.code != 404) return@runIo httpError("E2B", res)
        ok("Sandbox E2B apagado: $sandboxId", sandboxId = sandboxId)
    }

    /**
     * Runs [command] via /bin/sh -c in the sandbox through envd's Connect
     * streaming RPC, exactly as the official Python example frames it.
     * Returns collected stdout/stderr (base64 in the wire JSON) and exit code.
     */
    suspend fun e2bExec(
        sandboxId: String,
        envdAccessToken: String,
        command: String,
    ): Outcome = runIo {
        val message = JSONObject()
            .put(
                "process",
                JSONObject().put("cmd", "/bin/sh").put("args", JSONArray().put("-c").put(command)),
            )
            .put("stdin", false)
        val payload = message.toString().toByteArray(Charsets.UTF_8)
        val framed = ByteArrayOutputStream().apply {
            write(0)
            write((payload.size ushr 24) and 0xFF)
            write((payload.size ushr 16) and 0xFF)
            write((payload.size ushr 8) and 0xFF)
            write(payload.size and 0xFF)
            write(payload)
        }.toByteArray()
        val res = http(
            method = "POST",
            url = "https://sandbox.e2b.app/process.Process/Start",
            headers = mapOf(
                "Content-Type" to "application/connect+json",
                "Connect-Protocol-Version" to "1",
                "Connect-Timeout-Ms" to "60000",
                "E2b-Sandbox-Id" to sandboxId,
                "E2b-Sandbox-Port" to "49983",
                "X-Access-Token" to envdAccessToken,
            ),
            body = framed,
            timeoutSec = 75,
        )
        if (res.code !in 200..299) {
            return@runIo Outcome(
                ok = false,
                messagePt = "E2B recusou o comando (HTTP ${res.code}): ${truncate(res.text)} " +
                    "Se o sandbox pausou, toque em Conectar de novo e rode outra vez.",
                sandboxId = sandboxId,
            )
        }
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        var exitCode: Int? = null
        var wireError: String? = null
        val bytes = res.bytes
        var offset = 0
        while (offset + 5 <= bytes.size) {
            val flags = bytes[offset].toInt() and 0xFF
            val len = ((bytes[offset + 1].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 8) or
                (bytes[offset + 4].toInt() and 0xFF)
            offset += 5
            if (len < 0 || offset + len > bytes.size) break
            val text = String(bytes, offset, len, Charsets.UTF_8)
            offset += len
            val obj = runCatching { JSONObject(text) }.getOrNull() ?: continue
            collectEvent(obj, stdout, stderr)
            exitCode = findExitCode(obj) ?: exitCode
            obj.optJSONObject("error")?.let { wireError = it.optStringAny("message", "code") }
            if (flags and 2 != 0) break
        }
        Outcome(
            ok = wireError == null,
            messagePt = when {
                wireError != null -> "E2B: $wireError"
                exitCode != null -> "Comando executado no E2B (código $exitCode)."
                else -> "Comando enviado ao E2B; a resposta não trouxe código de saída."
            },
            stdout = stdout.toString(),
            stderr = stderr.toString(),
            exitCode = exitCode,
            sandboxId = sandboxId,
        )
    }

    /**
     * One real OpenAI-compatible chat completion for the bot, using only the
     * provider/base URL/model/key an adult saved on this phone. There is no
     * embedded key and no simulated answer: without configuration the caller
     * never reaches this call, and any provider refusal is shown as-is.
     */
    suspend fun botChat(
        apiKey: String,
        baseUrl: String,
        model: String,
        prompt: String,
    ): Outcome = runIo {
        val trimmedBase = baseUrl.trim().trimEnd('/')
        if (trimmedBase.isBlank()) {
            return@runIo fail("Digite o endereço (Base URL) do provedor do bot primeiro.")
        }
        val endpoint = if (trimmedBase.endsWith("/chat/completions")) {
            trimmedBase
        } else {
            "$trimmedBase/chat/completions"
        }
        val body = JSONObject()
            .put("model", model.trim())
            .put("stream", false)
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", "Responda em português, de forma curta e útil."),
                    )
                    .put(JSONObject().put("role", "user").put("content", prompt.trim())),
            )
        val res = http(
            method = "POST",
            url = endpoint,
            headers = mapOf(
                "Authorization" to "Bearer $apiKey",
                "Content-Type" to "application/json",
            ),
            body = body.toString().toByteArray(Charsets.UTF_8),
            timeoutSec = 75,
        )
        if (res.code !in 200..299) return@runIo httpError("Bot IA", res)
        val json = parseObject(res.text)
            ?: return@runIo fail("Bot IA: resposta ilegível do provedor.")
        val first = json.optJSONArray("choices")?.optJSONObject(0)
        val content = first?.optJSONObject("message")?.optStringAny("content")?.trim().orEmpty()
            .ifBlank { first?.optStringAny("text")?.trim().orEmpty() }
        if (content.isBlank()) {
            return@runIo fail("Bot IA respondeu sem texto. Resposta: ${truncate(res.text)}")
        }
        Outcome(ok = true, messagePt = "Bot IA respondeu:", stdout = content)
    }

    private fun collectEvent(obj: JSONObject, stdout: StringBuilder, stderr: StringBuilder) {
        val data = obj.optJSONObject("data")
        if (data != null) {
            appendMaybeBase64(data.optString("stdout"), stdout)
            appendMaybeBase64(data.optString("stderr"), stderr)
            return
        }
        if (obj.has("stdout")) appendMaybeBase64(obj.optString("stdout"), stdout)
        if (obj.has("stderr")) appendMaybeBase64(obj.optString("stderr"), stderr)
        obj.keys().forEach { key ->
            val child = obj.optJSONObject(key)
            if (child != null && key != "end" && key != "error") collectEvent(child, stdout, stderr)
        }
    }

    private fun appendMaybeBase64(value: String, out: StringBuilder) {
        if (value.isEmpty()) return
        val decoded = runCatching {
            val bytes = Base64.getDecoder().decode(value)
            val text = String(bytes, Charsets.UTF_8)
            // Protobuf bytes fields arrive base64; only accept a decode that
            // re-encodes cleanly or yields printable text, else keep raw.
            if (text.any { it.code < 9 }) null else text
        }.getOrNull()
        out.append(decoded ?: value)
    }

    private fun findExitCode(obj: JSONObject): Int? {
        val end = obj.optJSONObject("end") ?: return null
        return when {
            end.has("exitCode") -> end.optInt("exitCode")
            end.has("exit_code") -> end.optInt("exit_code")
            end.has("code") -> end.optInt("code")
            else -> null
        }
    }

    private data class HttpResult(
        val code: Int,
        val text: String,
        val bytes: ByteArray,
    )

    private suspend fun <T> runIo(block: suspend () -> T): T {
        try {
            return withContext(io) { block() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        }
    }

    private fun http(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        timeoutSec: Int = 30,
    ): HttpResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = timeoutSec.coerceAtLeast(5) * 1_000
                useCaches = false
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
                if (body != null) {
                    doOutput = true
                    setFixedLengthStreamingMode(body.size)
                    outputStream.use { it.write(body) }
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..399) connection.inputStream else connection.errorStream
            val bytes = stream?.readBytes() ?: ByteArray(0)
            HttpResult(code, String(bytes, Charsets.UTF_8), bytes)
        } catch (error: Exception) {
            HttpResult(-1, error.message ?: error.javaClass.simpleName, ByteArray(0))
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseObject(text: String): JSONObject? =
        runCatching { JSONObject(text) }.getOrNull()

    private fun JSONObject.optStringAny(vararg keys: String): String {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                val value = optString(key)
                if (value.isNotBlank()) return value
            }
        }
        return ""
    }

    private fun statusFromJson(json: JSONObject?): String? {
        if (json == null) return null
        val direct = json.optStringAny(
            "state", "status", "phase", "lifecycleState", "lifecycle_state",
            "runState", "run_state", "result",
        )
        if (direct.isNotBlank()) return direct
        for (key in listOf("data", "machine", "sandbox", "result")) {
            val child = json.optJSONObject(key) ?: continue
            val nested = statusFromJson(child)
            if (nested != null) return nested
        }
        return null
    }

    private fun findInArrayOrObject(text: String, wantedId: String): JSONObject? {
        val rootObject = runCatching { JSONObject(text) }.getOrNull()
        if (rootObject != null) return findMachineObject(rootObject, wantedId)
        val rootArray = runCatching { JSONArray(text) }.getOrNull() ?: return null
        for (index in 0 until rootArray.length()) {
            val child = rootArray.optJSONObject(index) ?: continue
            findMachineObject(child, wantedId)?.let { return it }
        }
        return null
    }

    private fun findMachineObject(json: JSONObject, wantedId: String): JSONObject? {
        val id = json.optStringAny("id", "machineId", "machine_id", "sandboxID", "sandboxId")
        if (id == wantedId) return json
        for (arrayKey in listOf("machines", "items", "data", "sandboxes")) {
            val array = json.optJSONArray(arrayKey) ?: continue
            for (index in 0 until array.length()) {
                val child = array.optJSONObject(index) ?: continue
                findMachineObject(child, wantedId)?.let { return it }
            }
        }
        for (key in json.keys()) {
            val child = json.optJSONObject(key) ?: continue
            if (key == "data" || key == "machine" || key == "sandbox") {
                findMachineObject(child, wantedId)?.let { return it }
            }
        }
        return null
    }

    private fun ok(
        messagePt: String,
        machineId: String? = null,
        sandboxId: String? = null,
        statusText: String? = null,
    ): Outcome = Outcome(
        ok = true,
        messagePt = messagePt,
        machineId = machineId,
        sandboxId = sandboxId,
        statusText = statusText,
    )

    private fun fail(messagePt: String): Outcome = Outcome(ok = false, messagePt = messagePt)

    private fun httpError(provider: String, res: HttpResult, hint: String = ""): Outcome {
        if (res.code == -1) {
            return fail("$provider: não consegui falar com o servidor (${truncate(res.text, 180)}). Confira a internet e tente de novo.$hint")
        }
        val bodyHint = extractErrorHint(res.text)
        return fail("$provider recusou a solicitação (HTTP ${res.code})${if (bodyHint.isBlank()) "" else ": $bodyHint"}.$hint")
    }

    private fun extractErrorHint(text: String): String {
        val json = parseObject(text) ?: return truncate(text, 320)
        val direct = json.optStringAny("message", "errorMessage", "detail", "code", "title")
        if (direct.isNotBlank()) return truncate(direct, 320)
        val error = json.optJSONObject("error")
        if (error != null) {
            val nested = error.optStringAny("message", "code", "detail")
            if (nested.isNotBlank()) return truncate(nested, 320)
        }
        return truncate(text, 320)
    }

    private fun truncate(text: String, max: Int = 500): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        return if (clean.length <= max) clean else clean.take(max) + "…"
    }

    private companion object {
        const val INSTABOX_BASE = "https://api.instabox.sh"
        const val E2B_BASE = "https://api.e2b.app"
    }
}
