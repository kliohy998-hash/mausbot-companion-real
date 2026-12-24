package com.openmausbot.companion.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.R
import com.openmausbot.companion.virtualcomputer.VirtualComputerClient
import com.openmausbot.companion.virtualcomputer.VirtualComputerStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The virtual-computer home: Instabox or E2B, configured entirely on this phone.
 *
 * No pairing with a physical computer is required to reach this screen. The
 * provider API key is typed by an adult on the phone, stored only in the
 * app's encrypted on-device preferences, and never shown back or bundled in
 * the APK. The official-site button only opens the provider's own site in the
 * browser; the app never collects the provider password itself.
 */
@Composable
fun VirtualComputerScreen(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val store = LocalCompanion.current.virtualComputerStore
    val client = remember { VirtualComputerClient() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var saved by remember { mutableStateOf(VirtualComputerStore.Saved()) }
    var provider by remember { mutableStateOf(VirtualComputerStore.Provider.INSTABOX) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf("") }
    var e2bTemplate by remember { mutableStateOf(VirtualComputerStore.DEFAULT_E2B_TEMPLATE) }
    var command by remember { mutableStateOf("uname -a && whoami && pwd") }
    var message by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var stdout by remember { mutableStateOf("") }
    var stderr by remember { mutableStateOf("") }
    var exitCode by remember { mutableStateOf<Int?>(null) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var botProvider by remember { mutableStateOf(VirtualComputerStore.BotProvider.OPENAI) }
    var botBaseUrl by remember { mutableStateOf(VirtualComputerStore.BotProvider.OPENAI.defaultBaseUrl) }
    var botModel by remember { mutableStateOf(VirtualComputerStore.BotProvider.OPENAI.defaultModel) }
    var botKeyInput by remember { mutableStateOf("") }
    var botPrompt by remember { mutableStateOf("oi") }
    var botMessage by remember { mutableStateOf<String?>(null) }
    var botOutput by remember { mutableStateOf("") }

    val providerName = if (provider == VirtualComputerStore.Provider.INSTABOX) "Instabox" else "E2B"
    val keySaved = if (provider == VirtualComputerStore.Provider.INSTABOX) {
        saved.instaboxKeySaved
    } else {
        saved.e2bKeySaved
    }
    val machineId = if (provider == VirtualComputerStore.Provider.INSTABOX) {
        saved.instaboxMachineId
    } else {
        saved.e2bSandboxId
    }
    val botKeySaved = saved.botKeySaved

    val noKeyMessage = stringResource(R.string.vc_no_key)
    val noMachineMessage = stringResource(R.string.vc_no_machine)
    val noCommandMessage = stringResource(R.string.vc_no_command)
    val enterKeyMessage = stringResource(R.string.vc_enter_key)
    val keySavedMessage = stringResource(R.string.vc_key_saved_message)
    val keyRemovedMessage = stringResource(R.string.vc_key_removed_message)
    val tokenMissingMessage = stringResource(R.string.vc_e2b_token_missing)
    val genericErrorMessage = stringResource(R.string.vc_failed_plain)
    val botNoKeyMessage = stringResource(R.string.vc_bot_no_key)
    val botEnterBaseUrlMessage = stringResource(R.string.vc_bot_enter_base_url)
    val botEnterModelMessage = stringResource(R.string.vc_bot_enter_model)
    val botNoPromptMessage = stringResource(R.string.vc_bot_no_prompt)
    val botSavedMessage = stringResource(R.string.vc_bot_saved_message)
    val botRemovedMessage = stringResource(R.string.vc_bot_removed_message)

    LaunchedEffect(store) {
        try {
            saved = store.load()
            provider = saved.provider
            e2bTemplate = saved.e2bTemplate
            botProvider = saved.botProvider
            botBaseUrl = saved.botBaseUrl
            botModel = saved.botModel
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
        } finally {
            loaded = true
        }
    }

    fun applyOutcome(outcome: VirtualComputerClient.Outcome) {
        message = outcome.messagePt
        if (outcome.stdout.isNotEmpty()) stdout = outcome.stdout
        if (outcome.stderr.isNotEmpty()) stderr = outcome.stderr
        if (outcome.exitCode != null) exitCode = outcome.exitCode
        if (outcome.statusText != null) statusText = outcome.statusText
    }

    fun applyBotOutcome(outcome: VirtualComputerClient.Outcome) {
        botMessage = outcome.messagePt
        if (outcome.stdout.isNotEmpty()) botOutput = outcome.stdout
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (onBack != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HeaderBackButton(onBack)
                Text(
                    text = stringResource(R.string.vc_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            HorizontalDivider()
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (onBack == null) {
                Text(
                    text = stringResource(R.string.vc_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(R.string.vc_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = secondaryTint,
            )

            VirtualSection(title = stringResource(R.string.vc_provider)) {
                ProviderChoice(
                    label = stringResource(R.string.vc_provider_instabox),
                    selected = provider == VirtualComputerStore.Provider.INSTABOX,
                    enabled = loaded && !busy,
                    onSelect = {
                        if (provider != VirtualComputerStore.Provider.INSTABOX) {
                            provider = VirtualComputerStore.Provider.INSTABOX
                            keyInput = ""
                            statusText = null
                            message = null
                            scope.launch {
                                try {
                                    store.saveProvider(provider)
                                    saved = store.load()
                                    e2bTemplate = saved.e2bTemplate
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                                }
                            }
                        }
                    },
                )
                ProviderChoice(
                    label = stringResource(R.string.vc_provider_e2b),
                    selected = provider == VirtualComputerStore.Provider.E2B,
                    enabled = loaded && !busy,
                    onSelect = {
                        if (provider != VirtualComputerStore.Provider.E2B) {
                            provider = VirtualComputerStore.Provider.E2B
                            keyInput = ""
                            statusText = null
                            message = null
                            scope.launch {
                                try {
                                    store.saveProvider(provider)
                                    saved = store.load()
                                    e2bTemplate = saved.e2bTemplate
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                                }
                            }
                        }
                    },
                )
            }

            VirtualSection(title = stringResource(R.string.vc_key_section, providerName)) {
                Text(
                    text = stringResource(
                        if (keySaved) R.string.vc_key_saved else R.string.vc_key_not_saved,
                    ),
                    color = secondaryTint,
                )
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = { Text(stringResource(R.string.vc_key_label, providerName)) },
                    singleLine = true,
                    enabled = loaded && !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (provider == VirtualComputerStore.Provider.E2B) {
                    OutlinedTextField(
                        value = e2bTemplate,
                        onValueChange = { e2bTemplate = it },
                        label = { Text(stringResource(R.string.vc_e2b_template)) },
                        singleLine = true,
                        enabled = loaded && !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.vc_instabox_template),
                        color = secondaryTint,
                        fontSize = 13.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    if (keyInput.isBlank()) {
                                        message = enterKeyMessage
                                    } else {
                                        if (provider == VirtualComputerStore.Provider.INSTABOX) {
                                            store.saveInstaboxKey(keyInput)
                                        } else {
                                            store.saveE2bKey(keyInput, e2bTemplate)
                                        }
                                        keyInput = ""
                                        saved = store.load()
                                        message = keySavedMessage
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = loaded && !busy,
                    ) {
                        Text(stringResource(R.string.vc_save_key))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    store.clearKey(provider)
                                    keyInput = ""
                                    statusText = null
                                    saved = store.load()
                                    message = keyRemovedMessage
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = loaded && !busy && keySaved,
                    ) {
                        Text(stringResource(R.string.vc_clear_key))
                    }
                }
                OutlinedButton(
                    onClick = {
                        val url = if (provider == VirtualComputerStore.Provider.INSTABOX) {
                            "https://instabox.sh"
                        } else {
                            "https://e2b.dev/dashboard"
                        }
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                    enabled = loaded && !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.vc_open_official_site, providerName))
                }
                Text(
                    text = stringResource(R.string.vc_note),
                    color = secondaryTint,
                    fontSize = 13.sp,
                )
            }

            VirtualSection(title = stringResource(R.string.vc_bot_section)) {
                Text(
                    text = stringResource(R.string.vc_bot_note),
                    color = secondaryTint,
                )
                Text(
                    text = stringResource(R.string.vc_bot_provider),
                    fontWeight = FontWeight.SemiBold,
                )
                ProviderChoice(
                    label = stringResource(R.string.vc_bot_provider_openai),
                    selected = botProvider == VirtualComputerStore.BotProvider.OPENAI,
                    enabled = loaded && !busy,
                    onSelect = {
                        if (botProvider != VirtualComputerStore.BotProvider.OPENAI) {
                            botProvider = VirtualComputerStore.BotProvider.OPENAI
                            botBaseUrl = VirtualComputerStore.BotProvider.OPENAI.defaultBaseUrl
                            botModel = VirtualComputerStore.BotProvider.OPENAI.defaultModel
                            botKeyInput = ""
                            botMessage = null
                        }
                    },
                )
                ProviderChoice(
                    label = stringResource(R.string.vc_bot_provider_deepseek),
                    selected = botProvider == VirtualComputerStore.BotProvider.DEEPSEEK,
                    enabled = loaded && !busy,
                    onSelect = {
                        if (botProvider != VirtualComputerStore.BotProvider.DEEPSEEK) {
                            botProvider = VirtualComputerStore.BotProvider.DEEPSEEK
                            botBaseUrl = VirtualComputerStore.BotProvider.DEEPSEEK.defaultBaseUrl
                            botModel = VirtualComputerStore.BotProvider.DEEPSEEK.defaultModel
                            botKeyInput = ""
                            botMessage = null
                        }
                    },
                )
                ProviderChoice(
                    label = stringResource(R.string.vc_bot_provider_openrouter),
                    selected = botProvider == VirtualComputerStore.BotProvider.OPENROUTER,
                    enabled = loaded && !busy,
                    onSelect = {
                        if (botProvider != VirtualComputerStore.BotProvider.OPENROUTER) {
                            botProvider = VirtualComputerStore.BotProvider.OPENROUTER
                            botBaseUrl = VirtualComputerStore.BotProvider.OPENROUTER.defaultBaseUrl
                            botModel = VirtualComputerStore.BotProvider.OPENROUTER.defaultModel
                            botKeyInput = ""
                            botMessage = null
                        }
                    },
                )
                ProviderChoice(
                    label = stringResource(R.string.vc_bot_provider_custom),
                    selected = botProvider == VirtualComputerStore.BotProvider.CUSTOM,
                    enabled = loaded && !busy,
                    onSelect = {
                        if (botProvider != VirtualComputerStore.BotProvider.CUSTOM) {
                            botProvider = VirtualComputerStore.BotProvider.CUSTOM
                            if (saved.botProvider == VirtualComputerStore.BotProvider.CUSTOM) {
                                botBaseUrl = saved.botBaseUrl
                                botModel = saved.botModel
                            }
                            botKeyInput = ""
                            botMessage = null
                        }
                    },
                )
                Text(
                    text = stringResource(
                        if (botKeySaved) R.string.vc_bot_key_saved else R.string.vc_bot_key_not_saved,
                    ),
                    color = secondaryTint,
                )
                OutlinedTextField(
                    value = botBaseUrl,
                    onValueChange = { botBaseUrl = it },
                    label = { Text(stringResource(R.string.vc_bot_base_url)) },
                    singleLine = true,
                    enabled = loaded && !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = botModel,
                    onValueChange = { botModel = it },
                    label = { Text(stringResource(R.string.vc_bot_model)) },
                    singleLine = true,
                    enabled = loaded && !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = botKeyInput,
                    onValueChange = { botKeyInput = it },
                    label = { Text(stringResource(R.string.vc_bot_key_label)) },
                    singleLine = true,
                    enabled = loaded && !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    if (botBaseUrl.isBlank()) {
                                        botMessage = botEnterBaseUrlMessage
                                    } else if (botModel.isBlank()) {
                                        botMessage = botEnterModelMessage
                                    } else {
                                        store.saveBotConfig(
                                            botProvider,
                                            botBaseUrl,
                                            botModel,
                                            botKeyInput.ifBlank { null },
                                        )
                                        botKeyInput = ""
                                        saved = store.load()
                                        botMessage = botSavedMessage
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    botMessage = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = loaded && !busy,
                    ) {
                        Text(stringResource(R.string.vc_bot_save))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    store.clearBotKey()
                                    botKeyInput = ""
                                    saved = store.load()
                                    botMessage = botRemovedMessage
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    botMessage = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = loaded && !busy && botKeySaved,
                    ) {
                        Text(stringResource(R.string.vc_bot_clear_key))
                    }
                }
                OutlinedTextField(
                    value = botPrompt,
                    onValueChange = { botPrompt = it },
                    label = { Text(stringResource(R.string.vc_bot_prompt_label)) },
                    enabled = loaded && !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val key = store.botKey()
                                if (key == null) {
                                    botMessage = botNoKeyMessage
                                } else if (botBaseUrl.isBlank()) {
                                    botMessage = botEnterBaseUrlMessage
                                } else if (botModel.isBlank()) {
                                    botMessage = botEnterModelMessage
                                } else if (botPrompt.isBlank()) {
                                    botMessage = botNoPromptMessage
                                } else {
                                    val outcome = client.botChat(key, botBaseUrl, botModel, botPrompt)
                                    applyBotOutcome(outcome)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                botMessage = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = loaded && !busy && botKeySaved && botBaseUrl.isNotBlank() &&
                        botModel.isNotBlank() && botPrompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.vc_bot_test))
                }
                if (botMessage != null || botOutput.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.vc_bot_output),
                        fontWeight = FontWeight.SemiBold,
                    )
                    botMessage?.let { Text(text = it) }
                    if (botOutput.isNotEmpty()) {
                        SelectionContainer {
                            Text(
                                text = botOutput,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }
            }

            VirtualSection(title = stringResource(R.string.vc_status_section)) {
                SelectionContainer {
                    Text(
                        text = if (machineId == null) {
                            stringResource(R.string.vc_none)
                        } else if (provider == VirtualComputerStore.Provider.INSTABOX) {
                            stringResource(R.string.vc_machine_instabox, machineId)
                        } else {
                            stringResource(R.string.vc_machine_e2b, machineId)
                        },
                    )
                }
                if (statusText != null) {
                    Text(text = statusText.orEmpty(), color = secondaryTint)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    val key = store.key(provider)
                                    val id = machineId
                                    if (key == null) {
                                        message = noKeyMessage
                                    } else if (id == null) {
                                        message = noMachineMessage
                                    } else {
                                        val outcome = if (provider == VirtualComputerStore.Provider.INSTABOX) {
                                            client.instaboxStatus(key, id)
                                        } else {
                                            client.e2bStatus(key, id)
                                        }
                                        applyOutcome(outcome)
                                        if (provider == VirtualComputerStore.Provider.E2B && !outcome.envdAccessToken.isNullOrBlank()) {
                                            store.saveE2bSandbox(id, outcome.envdAccessToken)
                                        }
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = loaded && !busy && machineId != null,
                    ) {
                        Text(stringResource(R.string.vc_check_status))
                    }
                    if (provider == VirtualComputerStore.Provider.E2B) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val key = store.key(provider)
                                        val id = machineId
                                        if (key == null) {
                                            message = noKeyMessage
                                        } else if (id == null) {
                                            message = noMachineMessage
                                        } else {
                                            val outcome = client.e2bConnect(key, id)
                                            applyOutcome(outcome)
                                            if (outcome.ok && !outcome.envdAccessToken.isNullOrBlank()) {
                                                store.saveE2bSandbox(id, outcome.envdAccessToken)
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            enabled = loaded && !busy && machineId != null,
                        ) {
                            Text(stringResource(R.string.vc_connect_again))
                        }
                    }
                }
                OutlinedButton(
                    onClick = { confirmingDelete = true },
                    enabled = loaded && !busy && machineId != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.vc_delete))
                }
            }

            VirtualSection(title = stringResource(R.string.vc_command_section)) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text(stringResource(R.string.vc_command_label)) },
                    enabled = loaded && !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val key = store.key(provider)
                                val id = machineId
                                if (key == null) {
                                    message = noKeyMessage
                                } else if (id == null) {
                                    message = noMachineMessage
                                } else if (command.isBlank()) {
                                    message = noCommandMessage
                                } else if (provider == VirtualComputerStore.Provider.INSTABOX) {
                                    val outcome = client.instaboxExec(key, id, command.trim())
                                    applyOutcome(outcome)
                                } else {
                                    var token = store.e2bEnvdToken()
                                    if (token.isNullOrBlank()) {
                                        val connected = client.e2bConnect(key, id)
                                        if (!connected.ok) {
                                            applyOutcome(connected)
                                            return@launch
                                        }
                                        token = connected.envdAccessToken.orEmpty()
                                        if (token.isNotBlank()) store.saveE2bSandbox(id, token)
                                    }
                                    if (token.isNullOrBlank()) {
                                        val statusOutcome = client.e2bStatus(key, id)
                                        token = statusOutcome.envdAccessToken.orEmpty()
                                        if (token.isNotBlank()) store.saveE2bSandbox(id, token)
                                    }
                                    if (token.isNullOrBlank()) {
                                        message = tokenMissingMessage
                                    } else {
                                        val outcome = client.e2bExec(id, token, command.trim())
                                        applyOutcome(outcome)
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = loaded && !busy && machineId != null && command.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.vc_run))
                }
                if (message != null || stdout.isNotEmpty() || stderr.isNotEmpty() || exitCode != null) {
                    Text(
                        text = stringResource(R.string.vc_output),
                        fontWeight = FontWeight.SemiBold,
                    )
                    message?.let { Text(text = it) }
                    if (exitCode != null) {
                        Text(
                            text = stringResource(R.string.vc_exit_code, exitCode.toString()),
                            color = secondaryTint,
                        )
                    }
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (stdout.isNotEmpty()) {
                                Text(
                                    text = stdout,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                            if (stderr.isNotEmpty()) {
                                Text(
                                    text = stderr,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (busy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.vc_working))
                }
            } else {
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val key = store.key(provider)
                                if (key == null) {
                                    message = noKeyMessage
                                } else if (provider == VirtualComputerStore.Provider.INSTABOX) {
                                    val outcome = client.instaboxCreate(key)
                                    applyOutcome(outcome)
                                    if (outcome.ok && !outcome.machineId.isNullOrBlank()) {
                                        store.saveInstaboxMachineId(outcome.machineId)
                                        saved = store.load()
                                    }
                                } else {
                                    val outcome = client.e2bCreate(key, e2bTemplate)
                                    applyOutcome(outcome)
                                    if (outcome.ok && !outcome.sandboxId.isNullOrBlank()) {
                                        store.saveE2bSandbox(outcome.sandboxId, outcome.envdAccessToken)
                                        saved = store.load()
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = loaded && keySaved,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.vc_create))
                }
            }
        }
    }

    if (confirmingDelete) {
        val idToDelete = machineId
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(R.string.vc_delete_confirm_title)) },
            text = { Text(stringResource(R.string.vc_delete_confirm_message, providerName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingDelete = false
                        if (idToDelete == null) return@TextButton
                        scope.launch {
                            busy = true
                            try {
                                val key = store.key(provider)
                                if (key == null) {
                                    message = noKeyMessage
                                } else {
                                    val outcome = if (provider == VirtualComputerStore.Provider.INSTABOX) {
                                        client.instaboxDelete(key, idToDelete).also { result ->
                                            if (result.ok) store.saveInstaboxMachineId(null)
                                        }
                                    } else {
                                        client.e2bDelete(key, idToDelete).also { result ->
                                            if (result.ok) store.saveE2bSandbox(null, null)
                                        }
                                    }
                                    applyOutcome(outcome)
                                    if (outcome.ok) {
                                        statusText = null
                                        saved = store.load()
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                message = error.message?.takeIf { it.isNotBlank() } ?: genericErrorMessage
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.vc_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) {
                    Text(stringResource(R.string.mobile_cancel_77dfd213))
                }
            },
        )
    }
}

@Composable
private fun VirtualSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = secondaryTint,
        )
        content()
    }
}

@Composable
private fun ProviderChoice(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(text = label)
    }
}
