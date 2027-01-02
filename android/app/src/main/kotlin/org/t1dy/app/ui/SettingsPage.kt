package org.t1dy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.t1dy.app.R
import org.t1dy.core.GlucoseUnit

@Composable
fun SettingsPage(
    username: String,
    unit: GlucoseUnit,
    version: String,
    onUnit: (GlucoseUnit) -> Unit,
    onLogOut: () -> Unit,
    onBack: () -> Unit,
) {
    var asksToLogOut by rememberSaveable { mutableStateOf(false) }
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState()),
    ) {
        PageIcon(Icons.back, stringResource(R.string.back), onBack, Modifier.padding(start = 12.dp))
        Column(Modifier.padding(EDGE, 4.dp, EDGE, 36.dp)) {
            Title(stringResource(R.string.settings))
            FieldLabel(stringResource(R.string.units))
            Segments(
                listOf(
                    GlucoseUnit.MMOL_PER_LITER to stringResource(R.string.mmol_per_liter),
                    GlucoseUnit.MG_PER_DECILITER to stringResource(R.string.mg_per_deciliter),
                ),
                unit,
                onUnit,
            )
            FieldLabel(stringResource(R.string.dexcom_share))
            Line(username)
            Line(stringResource(R.string.log_out), Modifier.button { asksToLogOut = true }, strong = true)
            Text(
                stringResource(R.string.version, version),
                Modifier.padding(top = 32.dp),
                style = Type.label,
                color = palette.muted,
            )
        }
    }
    if (asksToLogOut) LogOutDialog(onCancel = { asksToLogOut = false }, onLogOut = onLogOut)
}

@Composable
private fun Line(
    text: String,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
) {
    val palette = LocalPalette.current
    Box(modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, style = if (strong) Type.strongBody else Type.body, color = palette.foreground)
    }
    HorizontalDivider(thickness = 1.5.dp, color = palette.line)
}

@Composable
private fun LogOutDialog(
    onCancel: () -> Unit,
    onLogOut: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    Dialog(onCancel, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = EDGE)
                .widthIn(max = 480.dp)
                .clip(shape)
                .background(palette.background)
                .border(1.dp, palette.line, shape)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        ) {
            Text(stringResource(R.string.log_out_title), style = Type.dialogTitle, color = palette.foreground)
            Text(
                stringResource(R.string.log_out_text),
                Modifier.padding(top = 12.dp, bottom = 24.dp),
                style = Type.body,
                color = palette.muted,
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                Choice(stringResource(R.string.cancel), palette.background, palette.foreground, onCancel)
                Choice(stringResource(R.string.log_out), palette.foreground, palette.background, onLogOut)
            }
        }
    }
}

@Composable
private fun Choice(
    text: String,
    background: Color,
    color: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .button(onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.strongBody, color = color)
    }
}
