package ai.voxnexus.mt.demo.ui.screens

import ai.voxnexus.mt.demo.R
import ai.voxnexus.mt.demo.speech.SpeechLanguages
import ai.voxnexus.mt.demo.ui.Languages
import ai.voxnexus.mt.demo.ui.Links
import ai.voxnexus.mt.demo.ui.SpeechDialog
import ai.voxnexus.mt.demo.ui.components.VoxDialog
import ai.voxnexus.mt.demo.ui.theme.LocalVox
import ai.voxnexus.mt.demo.ui.theme.VoxType
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

private const val HUGGING_FACE = "Hugging Face"

/**
 * What a press on the speak button explains instead of listening: speech in [source] needs the VoxHub SDK, its
 * speech model is missing, or the microphone permission is off for good.
 */
@Composable
fun SpeechDialogs(
    dialog: SpeechDialog,
    source: String,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
    onImport: () -> Unit,
    onSettings: () -> Unit,
) {
    val c = LocalVox.current
    val name = Languages.localName(source)
    val close = stringResource(R.string.close)
    when (dialog) {
        SpeechDialog.UNSUPPORTED -> VoxDialog(
            stringResource(R.string.voxhub_title, name), "vnmt.voxhub",
            stringResource(R.string.voxhub_apply), onApply, close, onDismiss,
        ) {
            Text(stringResource(R.string.voxhub_body, name), style = VoxType.body, color = c.ink)
            Spacer(Modifier.height(8.dp))
            Text(Links.VOXHUB_EMAIL, Modifier.testTag("vnmt.voxhubEmail"), style = VoxType.caption, color = c.primaryText)
        }
        SpeechDialog.NO_MODEL -> {
            val language = SpeechLanguages.model(source) ?: SpeechLanguages.ZH
            VoxDialog(
                stringResource(R.string.no_asr_title), "vnmt.noSpeechModel",
                stringResource(R.string.import_speech_model), onImport, close, onDismiss,
            ) {
                Text(stringResource(R.string.no_asr_body, name, Links.asrZip(language), HUGGING_FACE), style = VoxType.body, color = c.ink)
                Spacer(Modifier.height(8.dp))
                // a plain clickable line: a text link (LinkAnnotation) inside a dialog window never settles its layout
                val uri = LocalUriHandler.current
                val link = Links.ASR_MODELS.getValue(language)
                Text(
                    link,
                    Modifier
                        .clickable(role = Role.Button) { uri.openUri("https://$link") }
                        .padding(vertical = 4.dp)
                        .testTag("vnmt.speechModelLink"),
                    style = VoxType.caption.copy(textDecoration = TextDecoration.Underline),
                    color = c.primaryText,
                )
            }
        }
        SpeechDialog.PERMISSION -> VoxDialog(
            stringResource(R.string.mic_title), "vnmt.micDialog",
            stringResource(R.string.open_settings), onSettings, close, onDismiss,
        ) {
            Text(stringResource(R.string.mic_body), style = VoxType.body, color = c.ink)
        }
    }
}
