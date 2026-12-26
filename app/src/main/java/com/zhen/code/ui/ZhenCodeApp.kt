package com.zhen.code.ui

import androidx.compose.foundation.Image
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import android.provider.OpenableColumns
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zhen.code.R
import com.zhen.code.data.ChatMessage
import com.zhen.code.data.ChatViewModel
import com.zhen.code.data.ProviderConfig
import com.zhen.code.data.WorkspaceEntry

@Composable
fun ZhenCodeApp(chatViewModel: ChatViewModel = viewModel()) {
    val state by chatViewModel.state.collectAsState()
    val context = LocalContext.current
    var prompt by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showWorkspace by rememberSaveable { mutableStateOf(false) }
    var deleteEntry by remember { mutableStateOf<WorkspaceEntry?>(null) }
    var workspaceNotice by remember { mutableStateOf<String?>(null) }
    var confirmNewConversation by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val attachmentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        uris.take(5).forEach { uri ->
            val name = queryAttachmentName(context, uri)
            val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val content = readTextAttachment(context, uri)
            if (content == null) {
                chatViewModel.addUnsupportedAttachment(name, mimeType)
            } else {
                chatViewModel.addTextAttachment(name, mimeType, content)
            }
        }
    }
    val workspacePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            chatViewModel.setWorkspace(uri.toString())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialThemeBackground)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_zhen_mark),
                contentDescription = "Símbolo de Zhen Code",
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("ZHEN CODE", fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text(
                    text = if (state.workspaceUri == null) state.config.model
                    else "${state.config.model}  ·  Workspace",
                    color = Color(0xFFA6A3A0),
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            IconButton(onClick = { confirmNewConversation = true }, enabled = !state.generating) {
                Text("＋", fontSize = 25.sp, color = Color(0xFFF7C928))
            }
            IconButton(onClick = { showHistory = true }) {
                Text("≡", fontSize = 23.sp, color = Color(0xFFD7D4CE))
            }
            IconButton(onClick = {
                if (state.workspaceUri == null) workspacePicker.launch(null)
                else showWorkspace = true
            }) {
                Text("▣", fontSize = 17.sp, color = if (state.workspaceUri == null) Color(0xFF8F8C86) else Color(0xFFF7C928))
            }
            IconButton(onClick = { showSettings = true }) {
                Text("⚙", fontSize = 19.sp, color = Color(0xFFD7D4CE))
            }
        }
        HorizontalDivider(color = Color(0xFF252527))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.messages.isEmpty()) {
                EmptyWelcome(
                    configured = state.configured,
                    onSetup = { showSettings = true },
                    onPrompt = { prompt = it },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 20.dp,
                        bottom = 20.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(state.messages, key = { it.id }) { message ->
                        MessageBubble(message) { text -> clipboard.setText(AnnotatedString(text)) }
                    }
                }
            }
        }

        state.error?.let { error ->
            Text(
                text = error,
                color = Color(0xFFFF8585),
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }
        state.notice?.let { notice ->
            Text(
                text = notice,
                color = Color(0xFFF7C928),
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
            )
        }

        if (state.attachments.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.attachments.forEach { attachment ->
                    Surface(
                        color = Color(0xFF202023),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                attachment.name.take(22),
                                color = Color(0xFFD7D4CE),
                                fontSize = 11.sp,
                            )
                            TextButton(onClick = { chatViewModel.removeAttachment(attachment.name) }) {
                                Text("×", color = Color(0xFFF7C928), fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        Composer(
            prompt = prompt,
            generating = state.generating,
            onAttach = {
                attachmentPicker.launch(
                    arrayOf(
                        "text/*",
                        "application/json",
                        "application/xml",
                        "application/pdf",
                        "application/javascript",
                    ),
                )
            },
            onPromptChange = { prompt = it },
            onSend = {
                if (chatViewModel.send(prompt)) prompt = ""
            },
            onStop = chatViewModel::stopGeneration,
        )
    }

    if (showSettings) {
        ProviderSettingsDialog(
            config = state.config,
            onDismiss = { showSettings = false },
            onClearApiKey = chatViewModel::clearApiKey,
            onSave = { config, key ->
                chatViewModel.saveConfiguration(config, key)
                showSettings = false
            },
            onTest = chatViewModel::testConnection,
        )
    }

    if (confirmNewConversation) {
        AlertDialog(
            onDismissRequest = { confirmNewConversation = false },
            title = { Text("Nueva conversación") },
            text = { Text("La conversación actual no se guarda en el historial y se borrará de esta pantalla.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        chatViewModel.newConversation()
                        confirmNewConversation = false
                    },
                ) { Text("Nueva conversación") }
            },
            dismissButton = {
                TextButton(onClick = { confirmNewConversation = false }) { Text("Cancelar") }
            },
        )
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text("Conversaciones", fontWeight = FontWeight.SemiBold) },
            text = {
                if (state.conversations.isEmpty()) {
                    Text("Aún no hay conversaciones guardadas.", color = Color(0xFFB6B3AD))
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().height(360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.conversations.forEach { conversation ->
                            Surface(
                                color = Color(0xFF171719),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            chatViewModel.openConversation(conversation)
                                            showHistory = false
                                        }
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        conversation.title,
                                        color = Color(0xFFF1EFEB),
                                        fontSize = 14.sp,
                                        maxLines = 2,
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { chatViewModel.deleteConversation(conversation.id) }) {
                                            Text("Eliminar", color = Color(0xFFFF8585), fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistory = false }) { Text("Cerrar") }
            },
        )
    }

    if (showWorkspace) {
        AlertDialog(
            onDismissRequest = { showWorkspace = false },
            title = { Text("Workspace", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().height(420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.workspacePath.ifBlank { "Raíz" },
                            modifier = Modifier.weight(1f),
                            color = Color(0xFFA6A3A0),
                            fontSize = 12.sp,
                        )
                        TextButton(onClick = chatViewModel::goToWorkspaceRoot) { Text("Raíz") }
                        TextButton(onClick = { workspacePicker.launch(null) }) { Text("Cambiar") }
                    }
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (state.workspaceEntries.isEmpty()) {
                            Text("La carpeta está vacía.", color = Color(0xFFB6B3AD))
                        }
                        state.workspaceEntries.forEach { entry ->
                            Surface(
                                color = Color(0xFF171719),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        (if (entry.directory) "▸ " else "") + entry.name,
                                        modifier = Modifier.weight(1f).clickable {
                                            chatViewModel.openWorkspaceEntry(entry)
                                            if (!entry.directory) showWorkspace = false
                                        },
                                        color = Color(0xFFF1EFEB),
                                        fontSize = 13.sp,
                                    )
                                    TextButton(onClick = { deleteEntry = entry }) {
                                        Text("Eliminar", color = Color(0xFFFF8585), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showWorkspace = false }) { Text("Cerrar") }
            },
        )
    }

    state.editingFileName?.let { fileName ->
        AlertDialog(
            onDismissRequest = chatViewModel::closeWorkspaceFile,
            title = { Text(fileName, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = state.editingFileContent,
                    onValueChange = chatViewModel::updateWorkspaceFileContent,
                    modifier = Modifier.fillMaxWidth().height(440.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = Color(0xFFF1EFEB),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    chatViewModel.saveWorkspaceFile { message -> workspaceNotice = message }
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = chatViewModel::closeWorkspaceFile) { Text("Cerrar") }
            },
        )
    }

    deleteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteEntry = null },
            title = { Text("Eliminar ${entry.name}") },
            text = { Text("Esta operación elimina el elemento del workspace seleccionado. No se podrá deshacer desde Zhen Code.") },
            confirmButton = {
                TextButton(onClick = {
                    chatViewModel.deleteWorkspaceEntry(entry) { message -> workspaceNotice = message }
                    deleteEntry = null
                }) { Text("Eliminar", color = Color(0xFFFF8585)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteEntry = null }) { Text("Cancelar") }
            },
        )
    }

    workspaceNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = { workspaceNotice = null },
            title = { Text("Workspace") },
            text = { Text(notice) },
            confirmButton = {
                TextButton(onClick = { workspaceNotice = null }) { Text("Aceptar") }
            },
        )
    }
}

@Composable
private fun EmptyWelcome(
    configured: Boolean,
    onSetup: () -> Unit,
    onPrompt: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_zhen_mark),
            contentDescription = null,
            modifier = Modifier.size(88.dp),
        )
        Spacer(Modifier.height(22.dp))
        Text(
            text = "¿En qué trabajamos hoy?",
            fontSize = 23.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(9.dp))
        Text(
            text = if (configured) "Tu espacio para pensar, crear y programar." else "Configura un proveedor para empezar a conversar.",
            color = Color(0xFFA6A3A0),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        if (!configured) {
            Button(
                onClick = onSetup,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF7C928)),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Configurar proveedor", color = Color(0xFF17140A), fontWeight = FontWeight.SemiBold)
            }
        } else {
            listOf("Explícame este concepto", "Ayúdame a diseñar una función").forEach { suggestion ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onPrompt(suggestion) },
                    color = Color(0xFF141416),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(suggestion, modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, onCopy: (String) -> Unit) {
    val user = message.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (user) Alignment.End else Alignment.Start,
    ) {
        Text(
            if (user) "TÚ" else "ZHEN",
            color = if (user) Color(0xFFB4B0AA) else Color(0xFFF7C928),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.height(6.dp))
        Surface(
            color = if (user) Color(0xFF202023) else Color.Transparent,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(if (user) 0.92f else 1f),
        ) {
            Column(Modifier.padding(if (user) 13.dp else 0.dp)) {
                if (message.reasoning.isNotBlank()) {
                    Text(
                        "Razonamiento disponible",
                        color = Color(0xFFE4C85A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        message.reasoning,
                        color = Color(0xFFAAA69E),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 5.dp, bottom = 8.dp),
                    )
                }
                if (message.content.isNotBlank()) {
                    val codeOnly = "```" in message.content
                    Text(
                        message.content,
                        fontSize = if (codeOnly) 13.sp else 15.sp,
                        lineHeight = 22.sp,
                        fontFamily = if (codeOnly) FontFamily.Monospace else FontFamily.Default,
                        color = Color(0xFFF1EFEB),
                    )
                    if (!user) {
                        TextButton(onClick = { onCopy(message.content) }) {
                            Text("Copiar", color = Color(0xFFB7B3AB), fontSize = 12.sp)
                        }
                    }
                } else if (!user && message.reasoning.isBlank()) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color(0xFFF7C928),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Composer(
    prompt: String,
    generating: Boolean,
    onAttach: () -> Unit,
    onPromptChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        androidx.compose.material3.IconButton(
            onClick = onAttach,
            enabled = !generating,
            modifier = Modifier.size(42.dp),
        ) {
            Text("＋", color = Color(0xFFF7C928), fontSize = 19.sp)
        }
        Spacer(Modifier.width(4.dp))
        Surface(
            modifier = Modifier.weight(1f),
            color = Color(0xFF171719),
            shape = RoundedCornerShape(22.dp),
        ) {
            BasicTextField(
                value = prompt,
                onValueChange = onPromptChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                enabled = !generating,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = Color(0xFFF4F2EE),
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                maxLines = 5,
                decorationBox = { inner ->
                    Box {
                        if (prompt.isEmpty()) {
                            Text("Escribe un mensaje…", color = Color(0xFF898680), fontSize = 15.sp)
                        }
                        inner()
                    }
                },
            )
        }
        Spacer(Modifier.width(9.dp))
        androidx.compose.material3.FloatingActionButton(
            onClick = if (generating) onStop else onSend,
            modifier = Modifier.size(50.dp),
            containerColor = if (generating) Color(0xFF303034) else Color(0xFFF7C928),
            contentColor = if (generating) Color.White else Color(0xFF17140A),
            shape = CircleShape,
        ) {
            Text(if (generating) "■" else "↑", fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ProviderSettingsDialog(
    config: ProviderConfig,
    onDismiss: () -> Unit,
    onClearApiKey: () -> Boolean,
    onSave: (ProviderConfig, String) -> Unit,
    onTest: (ProviderConfig, String, (String) -> Unit) -> Unit,
) {
    var endpoint by rememberSaveable(config.endpoint) { mutableStateOf(config.endpoint) }
    var model by rememberSaveable(config.model) { mutableStateOf(config.model) }
    var apiKey by remember { mutableStateOf("") }
    var connectTimeout by rememberSaveable(config.connectTimeoutSeconds) {
        mutableStateOf(config.connectTimeoutSeconds.toString())
    }
    var initialTimeout by rememberSaveable(config.initialResponseTimeoutSeconds) {
        mutableStateOf(config.initialResponseTimeoutSeconds.toString())
    }
    var idleTimeout by rememberSaveable(config.streamIdleTimeoutSeconds) {
        mutableStateOf(config.streamIdleTimeoutSeconds.toString())
    }
    var generationTimeout by rememberSaveable(config.generationTimeoutSeconds) {
        mutableStateOf(config.generationTimeoutSeconds.toString())
    }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Proveedor de IA", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().height(470.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Text(
                    "OpenAI y APIs compatibles. La clave se guarda cifrada con Android Keystore y no se incluye en los registros.",
                    fontSize = 12.sp,
                    color = Color(0xFFB6B3AD),
                )
                OutlinedTextField(endpoint, { endpoint = it }, label = { Text("Endpoint HTTPS") }, singleLine = true)
                OutlinedTextField(model, { model = it }, label = { Text("Modelo") }, singleLine = true)
                OutlinedTextField(
                    apiKey,
                    { apiKey = it },
                    label = { Text("API key (vacía para conservar la guardada)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                TimeoutField("Tiempo de conexión (segundos)", connectTimeout) { connectTimeout = it }
                TimeoutField("Primera respuesta (0 = sin límite)", initialTimeout) { initialTimeout = it }
                TimeoutField("Inactividad del stream (0 = sin límite)", idleTimeout) { idleTimeout = it }
                TimeoutField("Duración total (0 = sin límite)", generationTimeout) { generationTimeout = it }
                Text(
                    "La clave solo se envía al endpoint configurado. Esta versión admite adjuntos de texto y workspace SAF; no incluye ejecución autónoma de herramientas.",
                    color = Color(0xFFAAA69E),
                    fontSize = 11.sp,
                )
                TextButton(onClick = {
                    if (onClearApiKey()) {
                        apiKey = ""
                        testResult = "Se eliminó la API key guardada."
                    } else {
                        testResult = "No se pudo eliminar la API key guardada."
                    }
                }) {
                    Text("Eliminar API key guardada", color = Color(0xFFFF8585))
                }
                testResult?.let { Text(it, color = Color(0xFFF7C928), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Row {
                TextButton(
                    enabled = !testing && endpoint.isNotBlank() && model.isNotBlank(),
                    onClick = {
                        testing = true
                        onTest(
                            makeConfig(config, endpoint, model, connectTimeout, initialTimeout, idleTimeout, generationTimeout),
                            apiKey,
                        ) {
                            testResult = it
                            testing = false
                        }
                    },
                ) { Text(if (testing) "Probando…" else "Probar") }
                Button(
                    onClick = {
                        onSave(
                            makeConfig(
                                config,
                                endpoint,
                                model,
                                connectTimeout,
                                initialTimeout,
                                idleTimeout,
                                generationTimeout,
                            ),
                            apiKey,
                        )
                    },
                    enabled = endpoint.isNotBlank() && model.isNotBlank(),
                ) { Text("Guardar") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

@Composable
private fun TimeoutField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { candidate -> if (candidate.all(Char::isDigit)) onChange(candidate) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

private fun makeConfig(
    previous: ProviderConfig,
    endpoint: String,
    model: String,
    connectTimeout: String,
    initialTimeout: String,
    idleTimeout: String,
    generationTimeout: String,
) = previous.copy(
    endpoint = endpoint,
    model = model,
    connectTimeoutSeconds = connectTimeout.toIntOrNull() ?: previous.connectTimeoutSeconds,
    initialResponseTimeoutSeconds = initialTimeout.toIntOrNull() ?: 0,
    streamIdleTimeoutSeconds = idleTimeout.toIntOrNull() ?: 0,
    generationTimeoutSeconds = generationTimeout.toIntOrNull() ?: 0,
)

private val MaterialThemeBackground = Color(0xFF0A0A0B)

private fun queryAttachmentName(context: Context, uri: android.net.Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (column >= 0 && cursor.moveToFirst()) return cursor.getString(column).orEmpty().ifBlank { "archivo" }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "archivo"
}

private fun readTextAttachment(context: Context, uri: android.net.Uri): String? {
    val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
    if (mimeType.startsWith("image/") || mimeType == "application/pdf") return null
    return try {
        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
            reader.readText().take(250_000)
        }
    } catch (_: Exception) {
        null
    }
}
