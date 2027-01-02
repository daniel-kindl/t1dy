package org.t1dy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.t1dy.app.LoginError
import org.t1dy.app.R

@Composable
fun LoginPage(
    username: String,
    busy: Boolean,
    error: LoginError?,
    onLogIn: (String, String) -> Unit,
) {
    val name = rememberTextFieldState(username)
    // Not saveable: the system would write it to the saved state of the app.
    val password = remember { TextFieldState() }
    val submit = { if (name.text.isNotBlank() && password.text.isNotEmpty()) onLogIn("${name.text}", "${password.text}") }
    val wrong = stringResource(R.string.wrong_login).takeIf { error == LoginError.WRONG_LOGIN }
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(EDGE, 52.dp, EDGE, 36.dp),
    ) {
        Title(stringResource(R.string.log_in_to) + "\n" + stringResource(R.string.dexcom_share))
        Field(
            stringResource(R.string.username),
            name,
            wrong,
            ContentType.Username,
            KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        Field(
            stringResource(R.string.password),
            password,
            wrong,
            ContentType.Password,
            KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            onDone = submit,
        )
        if (error != null) {
            Text(
                stringResource(error.text()),
                Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Assertive },
                style = Type.strongBody,
                color = palette.low,
            )
        }
        Text(
            stringResource(R.string.keep_g7),
            Modifier.padding(top = 24.dp),
            style = Type.body,
            color = palette.muted,
        )
        Spacer(Modifier.height(24.dp).weight(1f))
        ActionButton(stringResource(if (busy) R.string.logging_in else R.string.log_in), submit, busy = busy)
    }
}

private fun LoginError.text() =
    when (this) {
        LoginError.WRONG_LOGIN -> R.string.wrong_login
        LoginError.LOCKED -> R.string.locked
        LoginError.OFFLINE -> R.string.offline
        LoginError.UNREACHABLE -> R.string.unreachable
        LoginError.BUSY -> R.string.busy
        LoginError.SHARE_PROBLEM -> R.string.share_problem
    }

@Composable
fun Title(text: String) {
    Text(
        text,
        Modifier.padding(bottom = 12.dp).semantics { heading() },
        style = Type.headline,
        color = LocalPalette.current.foreground,
    )
}

@Composable
fun FieldLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, modifier.padding(top = 16.dp, bottom = 8.dp), style = Type.label, color = LocalPalette.current.muted)
}

@Composable
private fun Field(
    label: String,
    state: TextFieldState,
    problem: String?,
    type: ContentType,
    keyboard: KeyboardOptions,
    onDone: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val modifier =
        Modifier.fillMaxWidth().semantics {
            contentDescription = label
            contentType = type
            if (problem != null) error(problem)
        }
    val style = Type.body.copy(color = palette.foreground)
    val cursor = SolidColor(palette.accent)
    val frame =
        TextFieldDecorator { text ->
            Box(
                Modifier
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(ControlShape)
                    .background(palette.band)
                    .border(1.5.dp, if (problem == null) palette.muted else palette.low, ControlShape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { text() }
        }
    // The field itself has the label for the screen reader.
    FieldLabel(label, Modifier.clearAndSetSemantics {})
    if (type == ContentType.Password) {
        BasicSecureTextField(
            state,
            modifier,
            textStyle = style,
            cursorBrush = cursor,
            keyboardOptions = keyboard,
            onKeyboardAction = { onDone?.invoke() },
            decorator = frame,
        )
    } else {
        BasicTextField(
            state,
            modifier,
            textStyle = style,
            cursorBrush = cursor,
            keyboardOptions = keyboard,
            lineLimits = TextFieldLineLimits.SingleLine,
            decorator = frame,
        )
    }
}
