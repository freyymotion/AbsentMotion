package app.absentmotion.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.assistant.AssistantActions
import app.absentmotion.assistant.AssistantError
import app.absentmotion.assistant.AssistantFailed
import app.absentmotion.assistant.AssistantField
import app.absentmotion.assistant.AssistantProposal
import app.absentmotion.assistant.AssistantRefusal
import app.absentmotion.assistant.AssistantRefused
import app.absentmotion.assistant.AssistantSettings
import app.absentmotion.assistant.AssistantStyle
import app.absentmotion.assistant.GeminiClient
import app.absentmotion.editor.EditorState
import app.absentmotion.library.AnimationPresetStore
import app.absentmotion.library.animationPresetScene
import app.absentmotion.model.Scene
import app.absentmotion.platform.Toast
import app.absentmotion.platform.LocalContext
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

@Composable
internal fun AssistantSheet(state: EditorState, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var proposal by remember { mutableStateOf<AssistantProposal?>(null) }
    var proposalRaw by remember { mutableStateOf<String?>(null) }
    var lastRequest by remember { mutableStateOf("") }
    var refineText by remember { mutableStateOf("") }
    var variantsMode by remember { mutableStateOf(false) }
    var variants by remember { mutableStateOf<List<Pair<String, AssistantProposal>>>(emptyList()) }
    var selectedVariant by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var namingPreset by remember { mutableStateOf(false) }
    var style by remember { mutableStateOf(AssistantStyle.fromId(AssistantSettings(context).styleId)) }
    var history by remember { mutableStateOf(AssistantSettings(context).history()) }
    val noKey = stringResource(R.string.assistant_error_no_key)
    val network = stringResource(R.string.assistant_error_network)
    val invalidKey = stringResource(R.string.assistant_error_invalid_key)
    val quota = stringResource(R.string.assistant_error_quota)
    val badResponse = stringResource(R.string.assistant_error_bad_response)
    val refusedAnswer = stringResource(R.string.assistant_error_refused)
    val modelUnavailable = stringResource(R.string.assistant_error_model_unavailable)
    val server = stringResource(R.string.assistant_error_server)
    val invalidRequest = stringResource(R.string.assistant_error_invalid_request)
    val refusedEmpty = stringResource(R.string.assistant_refused_empty)
    val refusedUnknown = stringResource(R.string.assistant_refused_unknown)
    val refusedDuplicate = stringResource(R.string.assistant_refused_duplicate)
    val refusedBadValue = stringResource(R.string.assistant_refused_bad_value)
    val refusedOutOfRange = stringResource(R.string.assistant_refused_out_of_range)
    val refusedUnknownMotion = stringResource(R.string.assistant_refused_unknown_motion)
    val refusedNotText = stringResource(R.string.assistant_refused_not_text)
    val refusedUnknownLayer = stringResource(R.string.assistant_refused_unknown_layer)
    val refusedWrongKind = stringResource(R.string.assistant_refused_wrong_kind)
    val refusedTooMany = stringResource(R.string.assistant_refused_too_many)
    val disabledNote = stringResource(R.string.assistant_disabled_note)
    val variantsPartial = stringResource(R.string.assistant_variants_partial)

    fun clearPreview() {
        state.previewChange = null
    }

    fun close() {
        clearPreview()
        onClose()
    }

    DisposableEffect(Unit) {
        onDispose { state.previewChange = null }
    }

    fun errorText(e: Exception): String = when (e) {
        is AssistantFailed -> when (e.error) {
            AssistantError.Network -> network
            AssistantError.InvalidKey -> invalidKey
            AssistantError.Quota -> quota
            AssistantError.BadResponse -> badResponse
            AssistantError.Refused -> refusedAnswer
            AssistantError.ModelUnavailable -> modelUnavailable.format(e.detail)
            AssistantError.Server -> server.format(e.detail)
            AssistantError.InvalidRequest -> invalidRequest.format(e.detail)
        }
        is AssistantRefused -> when (e.refusal) {
            AssistantRefusal.Empty -> refusedEmpty
            AssistantRefusal.UnknownAction -> refusedUnknown.format(e.detail)
            AssistantRefusal.Duplicate -> refusedDuplicate.format(e.detail)
            AssistantRefusal.BadValue -> refusedBadValue.format(e.detail)
            AssistantRefusal.OutOfRange -> refusedOutOfRange.format(e.detail)
            AssistantRefusal.UnknownMotion, AssistantRefusal.UnknownEffect -> refusedUnknownMotion.format(e.detail)
            AssistantRefusal.NotText -> refusedNotText
            AssistantRefusal.UnknownLayer -> refusedUnknownLayer.format(e.detail)
            AssistantRefusal.WrongKind -> refusedWrongKind.format(e.detail)
            AssistantRefusal.TooMany -> refusedTooMany
        }
        else -> badResponse
    }

    fun summary(scene: Scene, playheadMs: Int): JSONObject = AssistantActions.summary(
        state.project.totalTime,
        state.project.fps,
        state.groupNames.lastOrNull()?.takeIf { it.isNotBlank() },
        scene,
        state.selectedId,
        playheadMs,
    )

    fun runOne(
        apiKey: String, requestText: String, extra: String?, scene: Scene, playheadMs: Int,
    ): Pair<String, AssistantProposal> = GeminiClient.proposeValidated(
        apiKey, requestText, summary(scene, playheadMs), extra,
    ) { raw ->
        AssistantActions.propose(scene, playheadMs, AssistantActions.parse(raw, scene, state.project.totalTime, playheadMs))
    }

    fun show(pair: Pair<String, AssistantProposal>) {
        proposalRaw = pair.first
        proposal = pair.second
        state.previewChange = { pair.second.scene }
    }

    fun ask() {
        val settings = AssistantSettings(context)
        val apiKey = settings.apiKey()
        if (!settings.enabled || apiKey == null) {
            error = noKey
            return
        }
        val requestText = request.trim()
        history = settings.addHistory(requestText, style?.id)
        val styleExtra = style?.prompt
        val scene = state.scene
        val playheadMs = state.timeMs
        busy = true
        error = null
        proposal = null
        proposalRaw = null
        variants = emptyList()
        selectedVariant = 0
        clearPreview()
        scope.launch {
            try {
                if (variantsMode) {
                    val made = ArrayList<Pair<String, AssistantProposal>>()
                    var firstError: Exception? = null
                    val directions = listOf(
                        "Variante 1 de 3: a leitura mais limpa e segura do pedido, hierarquia clara e pouso legível.",
                        "Variante 2 de 3: outra composição de verdade, muda ritmo, posição e paleta em relação à variante 1.",
                        "Variante 3 de 3: a mais ousada, com efeito ou preset de impacto, sem perder a leitura.",
                    )
                    for (direction in directions) {
                        try {
                            made += withContext(Dispatchers.IO) { runOne(apiKey, requestText, listOfNotNull(styleExtra, direction).joinToString("\n"), scene, playheadMs) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (firstError == null) firstError = e
                        }
                    }
                    if (made.isEmpty()) throw firstError ?: AssistantFailed(AssistantError.BadResponse)
                    variants = made
                    lastRequest = requestText
                    show(made.first())
                    if (made.size < directions.size) error = variantsPartial.format(made.size, directions.size)
                } else {
                    val made = withContext(Dispatchers.IO) { runOne(apiKey, requestText, styleExtra, scene, playheadMs) }
                    lastRequest = requestText
                    show(made)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = errorText(e)
            } finally {
                busy = false
            }
        }
    }

    fun refine() {
        val settings = AssistantSettings(context)
        val apiKey = settings.apiKey()
        val currentRaw = proposalRaw
        if (!settings.enabled || apiKey == null) {
            error = noKey
            return
        }
        if (currentRaw == null || refineText.isBlank()) return
        val scene = state.scene
        val playheadMs = state.timeMs
        val extra = listOfNotNull(style?.prompt, """
            Refine a proposta atual em vez de começar do zero. Mantenha o que o ajuste não citar.
            Proposta atual: ${currentRaw.take(4000)}
            Ajuste pedido pelo usuário: ${refineText.trim()}
            Responda com a proposta completa já ajustada, no mesmo schema.
        """.trimIndent()).joinToString("\n")
        busy = true
        error = null
        scope.launch {
            try {
                val made = withContext(Dispatchers.IO) { runOne(apiKey, lastRequest, extra, scene, playheadMs) }
                variants = emptyList()
                selectedVariant = 0
                refineText = ""
                show(made)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = errorText(e)
            } finally {
                busy = false
            }
        }
    }

    MotionSheet(stringResource(R.string.assistant_title), ::close) {
        Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            val settings = remember(context) { AssistantSettings(context) }
            if (!settings.enabled || !settings.hasKey) {
                Text(disabledNote, color = Am.OnDark, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(12.dp))
                Action(stringResource(R.string.action_close), Modifier.fillMaxWidth()) { close() }
                return@Column
            }
            OutlinedTextField(
                request,
                { request = it.take(1000) },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.assistant_request_hint)) },
                minLines = 2,
                maxLines = 4,
                enabled = !busy,
            )
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.assistant_style), color = Am.OnDarkDim, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                for (option in AssistantStyle.entries) {
                    Action(
                        stringResource(when (option) {
                            AssistantStyle.Pop -> R.string.assistant_style_pop
                            AssistantStyle.Clean -> R.string.assistant_style_clean
                            AssistantStyle.Editorial -> R.string.assistant_style_editorial
                            AssistantStyle.Neon -> R.string.assistant_style_neon
                        }), Modifier.weight(1f),
                        primary = style == option, enabled = !busy,
                    ) {
                        style = if (style == option) null else option
                        AssistantSettings(context).styleId = style?.id
                    }
                }
            }
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.assistant_history), color = Am.OnDarkDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Action(stringResource(R.string.assistant_history_clear), Modifier, enabled = !busy) {
                        AssistantSettings(context).clearHistory()
                        history = emptyList()
                    }
                }
                Spacer(Modifier.height(6.dp))
                for (entry in history.take(6)) {
                    Action(entry.request.take(60), Modifier.fillMaxWidth(), enabled = !busy) {
                        request = entry.request
                        style = AssistantStyle.fromId(entry.styleId)
                        AssistantSettings(context).styleId = style?.id
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Action(
                    stringResource(R.string.assistant_variants), Modifier.weight(1f),
                    primary = variantsMode, enabled = !busy,
                ) { variantsMode = !variantsMode }
            }
            if (variantsMode) {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.assistant_variants_cost), color = Am.OnDarkDim, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(10.dp))
            if (busy) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.height(20.dp), color = Am.Accent, strokeWidth = 2.dp)
                    Text(stringResource(R.string.assistant_thinking), color = Am.OnDarkDim, fontSize = 14.sp)
                }
                Spacer(Modifier.height(10.dp))
            }
            error?.let {
                Text(it, color = Am.OnDark, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(10.dp))
            }
            if (variants.size > 1) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    variants.forEachIndexed { index, pair ->
                        Action(
                            stringResource(R.string.assistant_variant_n, index + 1), Modifier.weight(1f),
                            primary = index == selectedVariant, enabled = !busy,
                        ) {
                            selectedVariant = index
                            show(pair)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            proposal?.let { made ->
                val beforeIds = state.scene.layers.associateBy { it.id }
                val changedLayers = made.scene.layers.filter { layer ->
                    val old = beforeIds[layer.id]
                    old == null || old.node != layer.node
                }
                val previewStart = changedLayers.minOfOrNull { it.startTime } ?: 0
                val previewEnd = changedLayers.maxOfOrNull { it.endTime } ?: made.scene.totalTime
                AnimatedScenePreview(state, made.scene, previewStart, previewEnd)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.assistant_proposal), color = Am.OnDark, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                for (change in made.changes) {
                    val label = stringResource(when (change.field) {
                        AssistantField.Created -> R.string.assistant_field_created
                        AssistantField.Text -> R.string.assistant_field_text
                        AssistantField.Color -> R.string.assistant_field_color
                        AssistantField.TextSize -> R.string.assistant_field_text_size
                        AssistantField.Size -> R.string.assistant_field_size
                        AssistantField.Position -> R.string.assistant_field_position
                        AssistantField.Rotation -> R.string.assistant_field_rotation
                        AssistantField.Opacity -> R.string.assistant_field_opacity
                        AssistantField.Timing -> R.string.assistant_field_timing
                        AssistantField.MotionIn -> R.string.assistant_field_motion_in
                        AssistantField.MotionOut -> R.string.assistant_field_motion_out
                        AssistantField.MotionLoop -> R.string.assistant_field_motion_loop
                        AssistantField.Effect -> R.string.assistant_field_effect
                        AssistantField.Blend -> R.string.assistant_field_blend
                    })
                    val keyframe = change.keyframeMs?.let {
                        " (" + stringResource(R.string.assistant_keyframe_at, seconds(it)) + ")"
                    }.orEmpty()
                    val gradient = if (change.gradientToSolid) {
                        " (" + stringResource(R.string.assistant_gradient_to_solid) + ")"
                    } else {
                        ""
                    }
                    Text("${change.layerName} · $label: ${change.before} → ${change.after}$gradient$keyframe", color = Am.OnDarkDim, fontSize = 14.sp, lineHeight = 20.sp)
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    refineText,
                    { refineText = it.take(500) },
                    Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.assistant_refine_hint)) },
                    minLines = 1,
                    maxLines = 3,
                    enabled = !busy,
                )
                Spacer(Modifier.height(10.dp))
                Action(
                    stringResource(R.string.assistant_refine), Modifier.fillMaxWidth(),
                    enabled = !busy && refineText.isNotBlank(),
                ) { refine() }
                Spacer(Modifier.height(10.dp))
                Action(
                    stringResource(R.string.animation_preset_save_proposal), Modifier.fillMaxWidth(),
                    enabled = !busy,
                ) { namingPreset = true }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    Action(stringResource(R.string.cancel), Modifier.weight(1f), enabled = !busy) {
                        proposal = null
                        proposalRaw = null
                        variants = emptyList()
                        clearPreview()
                    }
                    Action(stringResource(R.string.apply), Modifier.weight(1f), primary = true, enabled = !busy) {
                        clearPreview()
                        state.edit { made.scene }
                        onClose()
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            if (namingPreset) {
                val made = proposal
                val fallback = lastRequest.take(40).ifBlank { stringResource(R.string.animation_preset_untitled) }
                val savedText = stringResource(R.string.animation_preset_saved)
                val failedText = stringResource(R.string.preset_save_failed)
                RenamePresetDialog(fallback, onDone = { title ->
                    namingPreset = false
                    if (made != null) {
                        val before = state.scene.layers.associateBy { it.id }
                        val changed = made.scene.layers.filter { layer ->
                            val old = before[layer.id]
                            old == null || old.node != layer.node
                        }
                        val presetScene = animationPresetScene(made.scene, changed, title.ifBlank { fallback })
                        scope.launch {
                            val ok = presetScene != null && withContext(Dispatchers.IO) {
                                runCatching { AnimationPresetStore(context).save(presetScene) }.isSuccess
                            }
                            Toast.makeText(context, if (ok) savedText else failedText, Toast.LENGTH_SHORT).show()
                        }
                    }
                }, onDismiss = { namingPreset = false })
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Action(stringResource(R.string.cancel), Modifier.weight(1f), onClick = ::close)
                Action(stringResource(R.string.assistant_send), Modifier.weight(1f), primary = true, enabled = !busy && request.isNotBlank()) { ask() }
            }
        }
    }
}

private fun seconds(ms: Int): String = String.format(Locale.US, "%.2f s", ms / 1000f)
