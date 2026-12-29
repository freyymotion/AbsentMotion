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
import app.absentmotion.assistant.GeminiClient
import app.absentmotion.editor.EditorState
import app.absentmotion.platform.LocalContext
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun AssistantSheet(state: EditorState, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var proposal by remember { mutableStateOf<AssistantProposal?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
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

    fun ask() {
        val settings = AssistantSettings(context)
        val apiKey = settings.apiKey()
        if (!settings.enabled || apiKey == null) {
            error = noKey
            return
        }
        busy = true
        error = null
        proposal = null
        clearPreview()
        val scene = state.scene
        val playheadMs = state.timeMs
        val summary = AssistantActions.summary(
            state.project.totalTime,
            state.project.fps,
            state.groupNames.lastOrNull()?.takeIf { it.isNotBlank() },
            scene,
            state.selectedId,
            playheadMs,
        )
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) { GeminiClient.propose(apiKey, request.trim(), summary) }
                val actions = AssistantActions.parse(raw, scene, state.project.totalTime, playheadMs)
                val made = AssistantActions.propose(scene, playheadMs, actions)
                proposal = made
                state.previewChange = { made.scene }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AssistantFailed) {
                error = when (e.error) {
                    AssistantError.Network -> network
                    AssistantError.InvalidKey -> invalidKey
                    AssistantError.Quota -> quota
                    AssistantError.BadResponse -> badResponse
                    AssistantError.Refused -> refusedAnswer
                    AssistantError.ModelUnavailable -> modelUnavailable.format(e.detail)
                    AssistantError.Server -> server.format(e.detail)
                    AssistantError.InvalidRequest -> invalidRequest.format(e.detail)
                }
            } catch (e: AssistantRefused) {
                error = when (e.refusal) {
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
            } catch (e: Exception) {
                error = badResponse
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
            proposal?.let { made ->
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
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    Action(stringResource(R.string.cancel), Modifier.weight(1f)) {
                        proposal = null
                        clearPreview()
                    }
                    Action(stringResource(R.string.apply), Modifier.weight(1f), primary = true) {
                        clearPreview()
                        state.edit { made.scene }
                        onClose()
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Action(stringResource(R.string.cancel), Modifier.weight(1f), onClick = ::close)
                Action(stringResource(R.string.assistant_send), Modifier.weight(1f), primary = true, enabled = !busy && request.isNotBlank()) { ask() }
            }
        }
    }
}

private fun seconds(ms: Int): String = String.format(Locale.US, "%.2f s", ms / 1000f)
