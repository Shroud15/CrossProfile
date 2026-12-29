package com.shroud.crossprofile.ui.screens

import com.shroud.crossprofile.ui.components.CrossProfileIcons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.ai.ModelCatalog
import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.model.ProviderTestResult
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.ui.components.StatusPill
import kotlinx.coroutines.launch

@Composable
fun ProvidersScreen(
    app: CrossProfileApp,
    prefs: UserPreferences,
    onBack: () -> Unit
) {
    val configured by app.credentialStore.configuredProviders.collectAsState()
    val testResults by app.providerManager.lastTestResults.collectAsState()
    val scope = rememberCoroutineScope()
    var credentialRevision by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(
                        text = "AI Providers",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Both AI calls in each run use your active provider.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Security info banner
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "API keys are encrypted with Android Keystore AES-256-GCM, excluded from backups, and never written to logs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Gemini card
        item {
            ProviderConfigCard(
                provider = AIProviderType.GEMINI,
                isActive = prefs.selectedProvider == AIProviderType.GEMINI,
                isConfigured = AIProviderType.GEMINI in configured,
                maskedKey = remember(configured, credentialRevision) { app.credentialStore.getMaskedKey(AIProviderType.GEMINI) },
                selectedModelId = prefs.geminiModelId,
                testResult = testResults[AIProviderType.GEMINI],
                onSelectActive = { scope.launch { app.preferences.setSelectedProvider(AIProviderType.GEMINI) } },
                onSaveKey = { key ->
                    app.credentialStore.saveApiKey(AIProviderType.GEMINI, key)
                    credentialRevision++
                },
                onDeleteKey = {
                    app.credentialStore.deleteApiKey(AIProviderType.GEMINI)
                    credentialRevision++
                },
                onSelectModel = { model -> scope.launch { app.preferences.setModelId(AIProviderType.GEMINI, model) } },
                onTest = { model -> app.providerManager.testProvider(AIProviderType.GEMINI, model) },
                onDiscoverModels = { app.providerManager.discoverGeminiModels() }
            )
        }

        // DeepSeek card
        item {
            ProviderConfigCard(
                provider = AIProviderType.DEEPSEEK,
                isActive = prefs.selectedProvider == AIProviderType.DEEPSEEK,
                isConfigured = AIProviderType.DEEPSEEK in configured,
                maskedKey = remember(configured, credentialRevision) { app.credentialStore.getMaskedKey(AIProviderType.DEEPSEEK) },
                selectedModelId = prefs.deepSeekModelId,
                testResult = testResults[AIProviderType.DEEPSEEK],
                onSelectActive = { scope.launch { app.preferences.setSelectedProvider(AIProviderType.DEEPSEEK) } },
                onSaveKey = { key ->
                    app.credentialStore.saveApiKey(AIProviderType.DEEPSEEK, key)
                    credentialRevision++
                },
                onDeleteKey = {
                    app.credentialStore.deleteApiKey(AIProviderType.DEEPSEEK)
                    credentialRevision++
                },
                onSelectModel = { model -> scope.launch { app.preferences.setModelId(AIProviderType.DEEPSEEK, model) } },
                onTest = { model -> app.providerManager.testProvider(AIProviderType.DEEPSEEK, model) }
            )
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProviderConfigCard(
    provider: AIProviderType,
    isActive: Boolean,
    isConfigured: Boolean,
    maskedKey: String?,
    selectedModelId: String,
    testResult: ProviderTestResult?,
    onSelectActive: () -> Unit,
    onSaveKey: (String) -> Unit,
    onDeleteKey: () -> Unit,
    onSelectModel: (String) -> Unit,
    onTest: suspend (String) -> ProviderTestResult,
    onDiscoverModels: (suspend () -> Result<List<String>>)? = null
) {
    val scope = rememberCoroutineScope()
    var keyDraft by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var customModelDraft by remember(selectedModelId) { mutableStateOf(selectedModelId) }
    var testing by remember { mutableStateOf(false) }
    var loadingModels by remember { mutableStateOf(false) }
    var liveModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var discoverError by remember { mutableStateOf<String?>(null) }

    val models = ModelCatalog.modelsFor(provider)
    val visionSupported = ModelCatalog.isVisionSupported(provider, selectedModelId)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + active selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = isActive, onClick = onSelectActive)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = provider.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isActive) "Active for Call 1 & Call 2" else "Tap to make active",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    text = if (isConfigured) "Configured" else "Not set",
                    containerColor = if (isConfigured) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    contentColor = if (isConfigured) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    }
                )
            }

            // Vision capability badge
            StatusPill(
                text = if (visionSupported) {
                    "Image input supported by $selectedModelId"
                } else {
                    "Text-only model — vision unavailable"
                },
                containerColor = if (visionSupported) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                contentColor = if (visionSupported) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
                icon = if (visionSupported) CrossProfileIcons.AutoAwesome else CrossProfileIcons.WarningAmber
            )

            // Model picker chips
            Text(
                text = "Model selection",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                models.forEach { option ->
                    val selected = selectedModelId.equals(option.id, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onSelectModel(option.id)
                            customModelDraft = option.id
                        },
                        label = {
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = option.displayName,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (option.badge.isNotBlank()) {
                                        Text(
                                            text = "• ${option.badge}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (option.visionSupported) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                    }
                                }
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Optional live model discovery (Gemini API GET /v1beta/models)
            if (onDiscoverModels != null && isConfigured) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (liveModels.isNotEmpty()) {
                            "Live models on your key (${liveModels.size}):"
                        } else {
                            "Verify exact models enabled on your API key"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                loadingModels = true
                                discoverError = null
                                val res = onDiscoverModels()
                                res.onSuccess { liveModels = it }
                                    .onFailure { discoverError = it.message ?: "Failed to load models." }
                                loadingModels = false
                            }
                        },
                        enabled = !loadingModels
                    ) {
                        if (loadingModels) {
                            CircularWavyProgressIndicator(modifier = Modifier.size(16.dp))
                        } else {
                            Text("Load live models")
                        }
                    }
                }
                discoverError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (liveModels.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        liveModels.take(12).forEach { id ->
                            FilterChip(
                                selected = selectedModelId.equals(id, ignoreCase = true),
                                onClick = {
                                    onSelectModel(id)
                                    customModelDraft = id
                                },
                                label = { Text(id, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Custom model override
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customModelDraft,
                    onValueChange = { customModelDraft = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = { onSelectModel(customModelDraft.trim()) },
                    enabled = customModelDraft.isNotBlank() && customModelDraft.trim() != selectedModelId
                ) {
                    Text("Apply")
                }
            }

            // API key management
            if (isConfigured && maskedKey != null) {
                Text(
                    text = "Saved key: $maskedKey",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                label = {
                    Text(if (isConfigured) "Replace ${provider.shortName} API key" else "Enter ${provider.shortName} API key")
                },
                leadingIcon = { Icon(CrossProfileIcons.Key, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            if (showKey) CrossProfileIcons.VisibilityOff else CrossProfileIcons.Visibility,
                            contentDescription = "Toggle key visibility"
                        )
                    }
                },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSaveKey(keyDraft)
                        keyDraft = ""
                    },
                    enabled = keyDraft.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save key")
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            testing = true
                            onTest(selectedModelId)
                            testing = false
                        }
                    },
                    enabled = isConfigured && !testing
                ) {
                    if (testing) {
                        CircularWavyProgressIndicator(modifier = Modifier.size(18.dp))
                    } else {
                        Text("Test vision")
                    }
                }
                if (isConfigured) {
                    IconButton(onClick = onDeleteKey) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete API key",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Live connection test result
            testResult?.let { result ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (result.success) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (result.success) Icons.Rounded.CheckCircle else CrossProfileIcons.WarningAmber,
                            contentDescription = null,
                            tint = if (result.success) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = result.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (result.success) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            }
                        )
                    }
                }
            }
        }
    }
}
