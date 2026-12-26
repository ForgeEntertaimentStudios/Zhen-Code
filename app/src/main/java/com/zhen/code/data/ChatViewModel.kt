package com.zhen.code.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject

data class ChatMessage(
    val id: Long,
    val role: String,
    val content: String = "",
    val reasoning: String = "",
)

data class ChatUiState(
    val config: ProviderConfig = ProviderConfig(),
    val messages: List<ChatMessage> = emptyList(),
    val conversations: List<ConversationSummary> = emptyList(),
    val attachments: List<ChatAttachment> = emptyList(),
    val workspaceUri: String? = null,
    val workspaceEntries: List<WorkspaceEntry> = emptyList(),
    val workspacePath: String = "",
    val editingFileName: String? = null,
    val editingFileUri: String? = null,
    val editingFileContent: String = "",
    val generating: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val configured: Boolean = false,
)

data class ChatAttachment(
    val name: String,
    val mimeType: String,
    val content: String,
)

data class ConversationSummary(
    val id: String,
    val title: String,
    val messages: List<ChatMessage>,
)

data class WorkspaceEntry(
    val name: String,
    val uri: String,
    val directory: Boolean,
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("provider_config", Application.MODE_PRIVATE)
    private val conversationStore = application.getSharedPreferences("zhen_conversations", Application.MODE_PRIVATE)
    private val keyStore = SecureApiKeyStore(application)
    private val provider = OpenAiCompatibleProvider()
    private var activeRequest: Job? = null
    private var nextMessageId = 1L
    private val drafts = mutableMapOf<String, String>()
    private var workspaceDirectory: DocumentFile? = null

    private val _state = MutableStateFlow(
        ChatUiState(
            config = ProviderConfig(
                endpoint = preferences.getString("endpoint", "https://api.openai.com/v1").orEmpty(),
                model = preferences.getString("model", "gpt-4o-mini").orEmpty(),
                connectTimeoutSeconds = preferences.getInt("connect_timeout", 20),
                initialResponseTimeoutSeconds = preferences.getInt("initial_response_timeout", 120),
                streamIdleTimeoutSeconds = preferences.getInt("stream_idle_timeout", 0),
                generationTimeoutSeconds = preferences.getInt("generation_timeout", 0),
            ),
            conversations = loadConversations(),
            workspaceUri = preferences.getString("workspace_uri", null),
            configured = preferences.getBoolean("configured", false),
        ),
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    init {
        _state.value.workspaceUri?.let { uri ->
            val entries = loadWorkspaceEntries(Uri.parse(uri), null)
            _state.update { it.copy(workspaceEntries = entries) }
        }
    }

    fun saveConfiguration(config: ProviderConfig, apiKey: String) {
        val cleanConfig = config.copy(
            endpoint = config.endpoint.trim(),
            model = config.model.trim(),
            connectTimeoutSeconds = config.connectTimeoutSeconds.coerceIn(1, 600),
            initialResponseTimeoutSeconds = config.initialResponseTimeoutSeconds.coerceIn(0, 3600),
            streamIdleTimeoutSeconds = config.streamIdleTimeoutSeconds.coerceIn(0, 3600),
            generationTimeoutSeconds = config.generationTimeoutSeconds.coerceIn(0, 86_400),
        )
        try {
            if (apiKey.isNotBlank()) keyStore.write(apiKey.trim())
        } catch (error: IllegalStateException) {
            _state.update { it.copy(error = error.message ?: "No se pudo guardar la API key.") }
            return
        }
        preferences.edit()
            .putString("endpoint", cleanConfig.endpoint)
            .putString("model", cleanConfig.model)
            .putInt("connect_timeout", cleanConfig.connectTimeoutSeconds)
            .putInt("initial_response_timeout", cleanConfig.initialResponseTimeoutSeconds)
            .putInt("stream_idle_timeout", cleanConfig.streamIdleTimeoutSeconds)
            .putInt("generation_timeout", cleanConfig.generationTimeoutSeconds)
            .putBoolean("configured", true)
            .apply()
        _state.update { it.copy(config = cleanConfig, configured = true, notice = "Configuración guardada.", error = null) }
    }

    fun clearApiKey(): Boolean {
        try {
            keyStore.write("")
            _state.update { it.copy(notice = "Se eliminó la API key guardada.", error = null) }
            return true
        } catch (error: IllegalStateException) {
            _state.update { it.copy(error = error.message ?: "No se pudo eliminar la API key.") }
            return false
        }
    }

    fun setWorkspace(uri: String?) {
        preferences.edit().putString("workspace_uri", uri).apply()
        workspaceDirectory = uri?.let { DocumentFile.fromTreeUri(getApplication<Application>(), Uri.parse(it)) }
        val entries = loadWorkspaceEntries(Uri.parse(uri.orEmpty()), null)
        _state.update {
            it.copy(
                workspaceUri = uri,
                workspaceEntries = entries,
                workspacePath = "",
                notice = if (uri == null) "Workspace cerrado." else "Workspace importado.",
                error = null,
            )
        }
    }

    fun addTextAttachment(name: String, mimeType: String, content: String) {
        if (content.length > 250_000) {
            _state.update {
                it.copy(error = "El adjunto supera 250 KB. Selecciona un fragmento o archivo de texto más pequeño.")
            }
            return
        }
        val supported = mimeType.startsWith("text/")
            || mimeType in setOf("application/json", "application/xml", "application/pdf")
            || name.lowercase().substringAfterLast('.', "") in setOf(
                "txt", "md", "json", "xml", "kt", "kts", "java", "js", "ts",
                "tsx", "jsx", "py", "go", "rs", "swift", "c", "cpp", "h", "yaml", "yml",
            )
        if (!supported) {
            _state.update {
                it.copy(error = "Este formato no se puede convertir a texto con una precisión segura.")
            }
            return
        }
        val text = if (mimeType == "application/pdf") {
            "[PDF adjunto: $name]\nEl texto completo no pudo extraerse en esta versión. Selecciona una copia en texto para enviarla."
        } else content
        _state.update {
            it.copy(
                attachments = it.attachments + ChatAttachment(name = name, mimeType = mimeType, content = text),
                error = null,
            )
        }
    }

    fun addUnsupportedAttachment(name: String, mimeType: String) {
        val kind = mimeType.substringBefore('/')
        _state.update {
            it.copy(
                error = if (kind == "image") {
                    "Adjunto seleccionado: $name. Esta versión no envía imágenes porque no puede verificar la capacidad de visión del modelo."
                } else {
                    "Formato no compatible: $name. Convierte el documento a TXT, Markdown, JSON o código."
                },
            )
        }
    }

    fun removeAttachment(name: String) {
        _state.update { state ->
            state.copy(attachments = state.attachments.filterNot { it.name == name })
        }
    }

    fun newConversation() {
        if (_state.value.generating) return
        saveDraftedConversation()
        val nextId = "chat-${System.currentTimeMillis()}"
        drafts[nextId] = ""
        _state.update { it.copy(messages = emptyList(), error = null, notice = null) }
    }

    fun saveDraft(draft: String) {
        val current = _state.value
        if (current.messages.isEmpty()) return
        val id = "current"
        drafts[id] = draft
    }

    fun openConversation(summary: ConversationSummary) {
        if (_state.value.generating) return
        saveDraftedConversation()
        nextMessageId = (summary.messages.maxOfOrNull { it.id } ?: 0L) + 1L
        _state.update {
            it.copy(messages = summary.messages, attachments = emptyList(), error = null, notice = null)
        }
    }

    fun deleteConversation(id: String) {
        val next = loadConversations().filterNot { it.id == id }
        conversationStore.edit().putString(KEY_CONVERSATIONS, encodeConversations(next)).apply()
        _state.update {
            it.copy(conversations = next)
        }
    }

    fun openWorkspaceEntry(entry: WorkspaceEntry) {
        val uri = Uri.parse(entry.uri)
        val file = DocumentFile.fromSingleUri(getApplication<Application>(), uri) ?: return
        if (entry.directory) {
            val entries = loadWorkspaceEntries(uri, file)
            workspaceDirectory = file
            val name = file.name ?: "carpeta"
            _state.update {
                it.copy(
                    workspaceEntries = entries,
                    workspacePath = if (it.workspacePath.isBlank()) name else "${it.workspacePath}/$name",
                )
            }
        } else {
            openWorkspaceFile(file)
        }
    }

    fun openWorkspaceFile(file: DocumentFile) {
        if (file.length() > 1_000_000) {
            _state.update { it.copy(error = "El archivo supera 1 MB y no se cargará completo para proteger memoria.") }
            return
        }
        val content = try {
            getApplication<Application>().contentResolver.openInputStream(file.uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()
        } catch (error: Exception) {
            _state.update { it.copy(error = "No se pudo leer el archivo: ${error.message}") }
            return
        }
        _state.update {
            it.copy(
                editingFileName = file.name,
                editingFileUri = file.uri.toString(),
                editingFileContent = content,
                error = null,
            )
        }
    }

    fun updateWorkspaceFileContent(content: String) {
        _state.update { it.copy(editingFileContent = content) }
    }

    fun saveWorkspaceFile(onComplete: (String) -> Unit) {
        val uri = _state.value.editingFileUri?.let(Uri::parse) ?: return
        val file = DocumentFile.fromSingleUri(getApplication<Application>(), uri) ?: return
        val content = _state.value.editingFileContent
        try {
            getApplication<Application>().contentResolver.openOutputStream(file.uri, "wt")?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("El proveedor de archivos no permitió escritura.")
            onComplete("Archivo guardado.")
        } catch (error: Exception) {
            onComplete("No se pudo guardar: ${error.message}")
        }
    }

    fun closeWorkspaceFile() {
        _state.update {
            it.copy(editingFileName = null, editingFileUri = null, editingFileContent = "")
        }
    }

    fun goToWorkspaceRoot() {
        val rootUri = _state.value.workspaceUri ?: return
        val root = DocumentFile.fromTreeUri(getApplication<Application>(), Uri.parse(rootUri))
        workspaceDirectory = root
        val entries = root?.let { loadWorkspaceEntries(it.uri, it) }.orEmpty()
        _state.update { it.copy(workspaceEntries = entries, workspacePath = "") }
    }

    fun deleteWorkspaceEntry(entry: WorkspaceEntry, onComplete: (String) -> Unit) {
        val file = DocumentFile.fromSingleUri(getApplication<Application>(), Uri.parse(entry.uri))
        if (file == null || !file.delete()) {
            onComplete("No se pudo eliminar el archivo.")
            return
        }
        val parent = workspaceDirectory
        val entries = parent?.let { loadWorkspaceEntries(it.uri, it) }.orEmpty()
        _state.update { it.copy(workspaceEntries = entries) }
        onComplete("Archivo eliminado.")
    }

    private fun loadWorkspaceEntries(rootUri: Uri, document: DocumentFile?): List<WorkspaceEntry> {
        if (rootUri == Uri.EMPTY) return emptyList()
        val directory = document ?: DocumentFile.fromTreeUri(getApplication<Application>(), rootUri)
        return directory?.listFiles()
            ?.sortedWith(compareBy<DocumentFile> { !it.isDirectory }.thenBy { it.name.orEmpty().lowercase() })
            ?.map { file ->
                WorkspaceEntry(
                    name = file.name ?: "(sin nombre)",
                    uri = file.uri.toString(),
                    directory = file.isDirectory,
                )
            }.orEmpty()
    }

    fun send(text: String): Boolean {
        val prompt = text.trim()
        if (prompt.isEmpty() || _state.value.generating) return false
        if (!_state.value.configured) {
            _state.update { it.copy(error = "Configura un proveedor antes de enviar mensajes.") }
            return false
        }
        val apiKey = try {
            keyStore.read().orEmpty()
        } catch (error: IllegalStateException) {
            _state.update { it.copy(error = error.message ?: "No se pudo leer la credencial.") }
            return false
        }
        val userMessage = ChatMessage(id = nextMessageId++, role = "user", content = prompt)
        val assistantMessage = ChatMessage(id = nextMessageId++, role = "assistant")
        val attachmentText = _state.value.attachments.joinToString("\n\n") { attachment ->
            "Archivo adjunto: ${attachment.name}\nContenido:\n${attachment.content}"
        }
        val promptWithAttachments = if (attachmentText.isBlank()) prompt else "$prompt\n\n$attachmentText"
        val displayMessages = (_state.value.messages + userMessage)
            .filter { it.role == "user" || it.content.isNotBlank() }
        val requestMessages = (_state.value.messages + userMessage.copy(content = promptWithAttachments))
            .filter { it.role == "user" || it.content.isNotBlank() }
        _state.update {
            it.copy(
                messages = displayMessages + assistantMessage,
                attachments = emptyList(),
                generating = true,
                error = null,
                notice = null,
            )
        }

        activeRequest = viewModelScope.launch {
            try {
                provider.stream(
                    config = _state.value.config,
                    apiKey = apiKey,
                    turns = requestMessages.map { ChatTurn(it.role, it.content) },
                )
                    .collect { chunk ->
                        _state.update { state ->
                            state.copy(
                                messages = state.messages.map { message ->
                                    if (message.id != assistantMessage.id) message
                                    else when (chunk) {
                                        is StreamChunk.Text -> message.copy(content = message.content + chunk.value)
                                        is StreamChunk.Reasoning -> message.copy(reasoning = message.reasoning + chunk.value)
                                        StreamChunk.Heartbeat -> message
                                    }
                                },
                            )
                        }
                    }
            } catch (error: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(notice = "Generación cancelada; el texto recibido se conservó.") }
                throw error
            } catch (error: Exception) {
                _state.update {
                    it.copy(error = error.message ?: "No se pudo completar la solicitud.")
                }
            } finally {
                _state.update { it.copy(generating = false) }
                activeRequest = null
                saveDraftedConversation()
            }
        }
        return true
    }

    fun stopGeneration() {
        activeRequest?.cancel()
    }

    fun testConnection(config: ProviderConfig, apiKey: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val effectiveKey = apiKey.trim().ifEmpty { keyStore.read().orEmpty() }
                val received = StringBuilder()
                provider.stream(config, effectiveKey, listOf(ChatTurn("user", "Responde únicamente: OK.")))
                    .collect { chunk ->
                        if (chunk is StreamChunk.Text) received.append(chunk.value)
                    }
                onResult(if (received.isNotEmpty()) "Conexión correcta." else "El endpoint respondió, pero no devolvió texto.")
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                onResult(error.message ?: "No se pudo conectar con el proveedor.")
            }
        }
    }

    private fun saveDraftedConversation() {
        val messages = _state.value.messages
        if (messages.isEmpty()) return
        val title = messages.firstOrNull { it.role == "user" }
            ?.content
            ?.lineSequence()
            ?.firstOrNull()
            ?.trim()
            ?.take(54)
            ?.ifBlank { "Nueva conversación" }
            ?: "Nueva conversación"
        val existing = loadConversations()
        val id = "conversation-${System.currentTimeMillis()}"
        val updated = listOf(ConversationSummary(id = id, title = title, messages = messages)) +
            existing.filterNot { it.title == title }.take(49)
        conversationStore.edit().putString(KEY_CONVERSATIONS, encodeConversations(updated)).apply()
        _state.update { it.copy(conversations = updated) }
    }

    private fun loadConversations(): List<ConversationSummary> {
        val raw = conversationStore.getString(KEY_CONVERSATIONS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val conversation = array.optJSONObject(index) ?: continue
                    val messages = JSONArray(conversation.optString("messages", "[]"))
                    val decodedMessages = buildList {
                        for (messageIndex in 0 until messages.length()) {
                            val message = messages.optJSONObject(messageIndex) ?: continue
                            add(
                                ChatMessage(
                                    id = message.optLong("id"),
                                    role = message.optString("role"),
                                    content = message.optString("content"),
                                    reasoning = message.optString("reasoning"),
                                ),
                            )
                        }
                    }
                    add(
                        ConversationSummary(
                            id = conversation.optString("id"),
                            title = conversation.optString("title"),
                            messages = decodedMessages,
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeConversations(conversations: List<ConversationSummary>): String {
        val array = JSONArray()
        conversations.forEach { conversation ->
            val messages = JSONArray()
            conversation.messages.forEach { message ->
                messages.put(
                    JSONObject()
                        .put("id", message.id)
                        .put("role", message.role)
                        .put("content", message.content)
                        .put("reasoning", message.reasoning),
                )
            }
            array.put(
                JSONObject()
                    .put("id", conversation.id)
                    .put("title", conversation.title)
                    .put("messages", messages),
            )
        }
        return array.toString()
    }

    private companion object {
        const val KEY_CONVERSATIONS = "conversations"
    }
}
