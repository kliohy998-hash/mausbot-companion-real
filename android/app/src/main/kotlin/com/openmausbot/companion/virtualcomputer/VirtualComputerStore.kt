package com.openmausbot.companion.virtualcomputer

import android.content.Context
import android.content.SharedPreferences
import com.openmausbot.companion.storage.KeystoreTokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * On-device-only storage for the virtual-computer setup.
 *
 * Provider API keys and the E2B sandbox access token are secrets: they live in
 * the same Keystore-backed EncryptedSharedPreferences file as the pairing
 * device token (`companion_device_token`), which backup_rules.xml and
 * data_extraction_rules.xml already exclude from cloud backup and device
 * transfer. Nothing here is embedded in the APK, nothing is sent anywhere
 * except the chosen provider's own API host, and no key is ever put in chat,
 * logs or memory facts.
 *
 * An adult types the key on the phone itself. The UI only shows
 * "saved / not saved", never the key value back.
 */
class VirtualComputerStore(
    private val prefsProvider: () -> SharedPreferences,
    private val io: CoroutineContext = Dispatchers.IO,
) {
    constructor(context: Context) : this(
        prefsProvider = { KeystoreTokenStore.openPrefs(context.applicationContext) },
    )

    private val prefs: SharedPreferences by lazy(prefsProvider)

    data class Saved(
        val provider: Provider = Provider.INSTABOX,
        val instaboxKeySaved: Boolean = false,
        val e2bKeySaved: Boolean = false,
        val instaboxMachineId: String? = null,
        val e2bSandboxId: String? = null,
        val e2bTemplate: String = DEFAULT_E2B_TEMPLATE,
    )

    enum class Provider { INSTABOX, E2B }

    suspend fun load(): Saved = runIo {
        Saved(
            provider = runCatching {
                Provider.valueOf(
                    prefs.getString(KEY_PROVIDER, Provider.INSTABOX.name) ?: Provider.INSTABOX.name,
                )
            }.getOrDefault(Provider.INSTABOX),
            instaboxKeySaved = !prefs.getString(KEY_INSTABOX_KEY, null).isNullOrBlank(),
            e2bKeySaved = !prefs.getString(KEY_E2B_KEY, null).isNullOrBlank(),
            instaboxMachineId = prefs.getString(KEY_INSTABOX_MACHINE_ID, null)?.takeIf { it.isNotBlank() },
            e2bSandboxId = prefs.getString(KEY_E2B_SANDBOX_ID, null)?.takeIf { it.isNotBlank() },
            e2bTemplate = prefs.getString(KEY_E2B_TEMPLATE, null)?.takeIf { it.isNotBlank() }
                ?: DEFAULT_E2B_TEMPLATE,
        )
    }

    suspend fun key(provider: Provider): String? = runIo {
        prefs.getString(if (provider == Provider.INSTABOX) KEY_INSTABOX_KEY else KEY_E2B_KEY, null)
            ?.takeIf { it.isNotBlank() }
    }

    suspend fun e2bEnvdToken(): String? = runIo {
        prefs.getString(KEY_E2B_ENVD_TOKEN, null)?.takeIf { it.isNotBlank() }
    }

    suspend fun saveProvider(provider: Provider) {
        runIo { check(prefs.edit().putString(KEY_PROVIDER, provider.name).commit()) }
    }

    suspend fun saveInstaboxKey(key: String) {
        runIo { check(prefs.edit().putString(KEY_INSTABOX_KEY, key.trim()).commit()) }
    }

    suspend fun saveE2bKey(key: String, template: String) {
        runIo {
            check(
                prefs.edit()
                    .putString(KEY_E2B_KEY, key.trim())
                    .putString(KEY_E2B_TEMPLATE, template.trim().ifBlank { DEFAULT_E2B_TEMPLATE })
                    .commit(),
            )
        }
    }

    suspend fun saveInstaboxMachineId(id: String?) {
        runIo {
            val e = prefs.edit()
            if (id.isNullOrBlank()) e.remove(KEY_INSTABOX_MACHINE_ID) else e.putString(KEY_INSTABOX_MACHINE_ID, id)
            check(e.commit())
        }
    }

    suspend fun saveE2bSandbox(id: String?, envdToken: String?) {
        runIo {
            val e = prefs.edit()
            if (id.isNullOrBlank()) e.remove(KEY_E2B_SANDBOX_ID) else e.putString(KEY_E2B_SANDBOX_ID, id)
            if (envdToken.isNullOrBlank()) e.remove(KEY_E2B_ENVD_TOKEN) else e.putString(KEY_E2B_ENVD_TOKEN, envdToken)
            check(e.commit())
        }
    }

    suspend fun clearKey(provider: Provider) {
        runIo {
            val e = prefs.edit()
            if (provider == Provider.INSTABOX) {
                e.remove(KEY_INSTABOX_KEY).remove(KEY_INSTABOX_MACHINE_ID)
            } else {
                e.remove(KEY_E2B_KEY).remove(KEY_E2B_SANDBOX_ID).remove(KEY_E2B_ENVD_TOKEN)
            }
            check(e.commit())
        }
    }

    private suspend fun <T> runIo(block: () -> T): T {
    try {
        return withContext(io) { block() }
    } catch (cancellation: CancellationException) {
        throw cancellation
    }
}

companion object {
    const val DEFAULT_E2B_TEMPLATE = "base"
    const val DEFAULT_INSTABOX_TEMPLATE = "agent-browser"
    private const val KEY_PROVIDER = "virtual.provider"
    private const val KEY_INSTABOX_KEY = "virtual.instabox.key"
    private const val KEY_E2B_KEY = "virtual.e2b.key"
    private const val KEY_INSTABOX_MACHINE_ID = "virtual.instabox.machineId"
    private const val KEY_E2B_SANDBOX_ID = "virtual.e2b.sandboxId"
    private const val KEY_E2B_ENVD_TOKEN = "virtual.e2b.envdToken"
    private const val KEY_E2B_TEMPLATE = "virtual.e2b.template"
}
}
