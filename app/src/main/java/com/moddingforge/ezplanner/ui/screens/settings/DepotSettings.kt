package com.moddingforge.ezplanner.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.rates.Eodhd
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.components.BetaBadge
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.screens.depot.Hint
import com.moddingforge.ezplanner.ui.screens.depot.priceErrorRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DepotSettings(enabled: Boolean, onOpenDepot: () -> Unit, message: (String) -> Unit) {
    val repo = LocalRepository.current
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val stored by repo.apiKeys.eodhd.collectAsStateWithLifecycle()
    var input by remember(stored) { mutableStateOf(stored) }
    var checking by remember { mutableStateOf(false) }

    SectionCard(title = stringResource(R.string.depot_title), trailing = { BetaBadge() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.depot_switch), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = { scope.launch { repo.setDepot(it) } })
        }
        Hint(stringResource(R.string.depot_switch_hint))
        Hint(stringResource(R.string.depot_beta_hint), Modifier.padding(top = 8.dp))
        if (enabled) TextButton(onClick = onOpenDepot) { Text(stringResource(R.string.depot_open)) }
    }
    if (!enabled) return
    SectionCard(title = stringResource(R.string.depot_prices)) {
        Hint(stringResource(R.string.depot_prices_hint))
        OutlinedTextField(
            value = input,
            onValueChange = { input = it.trim() },
            label = { Text(stringResource(R.string.depot_key)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Hint(stringResource(R.string.depot_key_storage), Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = input != stored && !checking,
                onClick = {
                    val key = input
                    if (key.isBlank()) {
                        repo.apiKeys.setEodhd("")
                        message(context.getString(R.string.depot_key_removed))
                        return@Button
                    }
                    checking = true
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { Eodhd.check(key) } }
                            .onSuccess {
                                repo.apiKeys.setEodhd(key)
                                message(context.getString(R.string.depot_key_saved))
                            }
                            .onFailure { message(context.getString(priceErrorRes(it))) }
                        checking = false
                    }
                },
            ) { Text(stringResource(R.string.common_save)) }
            TextButton(onClick = { uri.openUri("https://eodhd.com/register") }) { Text(stringResource(R.string.depot_key_get)) }
        }
    }
}
