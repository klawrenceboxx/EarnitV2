package com.kaleel.earnitv2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import com.kaleel.earnitv2.ui.theme.InfoBlue
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sign in with an emailed code, see sync status, sync now, sign out. */
@Composable
internal fun CloudSyncScreen(
    onBack: () -> Unit,
    onRulesChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val store = remember { CloudSyncStore(context) }
    val backend = remember { CloudSync.backend() }
    val scope = rememberCoroutineScope()

    var signedInEmail by remember { mutableStateOf(store.signedInEmail()) }
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf(sessionExpiredMessage(store)) }
    var lastSyncAtMillis by remember { mutableStateOf(store.lastSyncAtMillis()) }

    fun runSync() {
        busy = true
        scope.launch {
            val report = withContext(Dispatchers.IO) { CloudSync.engine(context).sync() }
            busy = false
            lastSyncAtMillis = store.lastSyncAtMillis()
            signedInEmail = store.signedInEmail()
            message = cloudSyncReportMessage(report)
            if (report.pulled > 0) onRulesChanged()
        }
    }

    fun requestCode() {
        busy = true
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { backend.requestEmailCode(email) }
            busy = false
            when (result) {
                is CloudResult.Ok -> {
                    codeSent = true
                    code = ""
                    message = null
                }
                else -> message = cloudResultMessage(result)
            }
        }
    }

    fun verifyCode() {
        busy = true
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                backend.verifyEmailCode(email, code, System.currentTimeMillis())
            }
            when (result) {
                is CloudResult.Ok -> {
                    store.saveSession(result.value)
                    CloudSyncWorker.schedule(context)
                    signedInEmail = result.value.email
                    code = ""
                    codeSent = false
                    runSync()
                }
                else -> {
                    busy = false
                    message = cloudResultMessage(result)
                }
            }
        }
    }

    BackHandler(onBack = onBack)
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        FlowTopBar(
            leftLabel = if (codeSent && signedInEmail == null) "Back" else "Done",
            onLeft = { if (codeSent && signedInEmail == null) { codeSent = false; code = ""; message = null } else onBack() }
        )
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(InfoBlue.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text("\u2601", color = InfoBlue, style = MaterialTheme.typography.headlineMedium)
        }

        when {
            !backend.isConfigured -> {
                ScreenHeadline("Cloud Sync isn't available", "This build has no sync server configured.")
            }
            signedInEmail != null -> {
                ScreenHeadline(
                    "Cloud Sync is on",
                    "Signed in as ${signedInEmail.orEmpty()}. Your rules and today's earned time stay in step across your devices."
                )
                StatusPill(
                    text = if (lastSyncAtMillis > 0L) {
                        "Last synced " + DateFormat.getDateInstance(DateFormat.SHORT).format(Date(lastSyncAtMillis)) +
                            ", " + ClockTime.label(lastSyncAtMillis)
                    } else {
                        "Not synced yet"
                    },
                    color = InfoBlue
                )
                WhatSyncsCard()
                PrimaryPillButton(text = if (busy) "Syncing\u2026" else "Sync now", onClick = { runSync() }, enabled = !busy)
                SecondaryPillButton(
                    text = "Sign out",
                    onClick = {
                        val session = store.session()
                        store.clearSession()
                        RemoteLedgerStore.clear(context)
                        CloudSyncWorker.cancel(context)
                        signedInEmail = null
                        codeSent = false
                        code = ""
                        message = "Signed out. Your rules stay on this phone."
                        if (session != null) {
                            scope.launch { withContext(Dispatchers.IO) { backend.signOut(session) } }
                        }
                    },
                    enabled = !busy
                )
            }
            codeSent -> {
                ScreenHeadline("Check your email", "We sent a code to $email. Enter it below to sign in.")
                CodeBoxes(code = code, onCodeChange = { code = it.filter(Char::isDigit).take(8) }, enabled = !busy)
                Text(
                    text = "Send a new code",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (busy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !busy) { requestCode() }
                        .padding(vertical = 4.dp)
                )
                WhatSyncsCard()
                PrimaryPillButton(
                    text = if (busy) "Checking\u2026" else "Sign in",
                    onClick = { verifyCode() },
                    enabled = !busy && code.length >= 6
                )
            }
            else -> {
                ScreenHeadline(
                    "Sync your rules",
                    "Sign in with the same email here and in the EarnIt Chrome extension. Time earned on this phone can be spent in Chrome and the other way round."
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.trim() },
                    label = { Text("Email") },
                    singleLine = true,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
                WhatSyncsCard()
                PrimaryPillButton(
                    text = if (busy) "Sending\u2026" else "Email me a code",
                    onClick = { requestCode() },
                    enabled = !busy && isPlausibleEmail(email)
                )
            }
        }
        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WhatSyncsCard() {
    RedesignCard {
        SectionLabel("What syncs")
        SyncLine("\u2713", "Your rules, apps and websites", MaterialTheme.colorScheme.tertiary)
        SyncLine("\u2713", "Today's earned time and progress", MaterialTheme.colorScheme.tertiary)
        SyncLine("\u2713", "Your daily commitment and evening answer", MaterialTheme.colorScheme.tertiary)
        SyncLine("\u2713", "Whether Strict Mode is on", MaterialTheme.colorScheme.tertiary)
        SyncLine("\u2715", "App usage history stays on this phone", MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SyncLine(mark: String, text: String, color: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(mark, color = color, style = MaterialTheme.typography.titleSmall)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** One box per digit; a hidden text field takes the typing. */
@Composable
private fun CodeBoxes(code: String, onCodeChange: (String) -> Unit, enabled: Boolean) {
    val boxCount = maxOf(6, code.length)
    BasicTextField(
        value = code,
        onValueChange = onCodeChange,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        decorationBox = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(boxCount) { index ->
                    val digit = code.getOrNull(index)?.toString().orEmpty()
                    val active = index == code.length
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(
                                width = if (active) 2.dp else 1.dp,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(digit, style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
        }
    )
}

internal fun isPlausibleEmail(value: String): Boolean {
    val at = value.indexOf('@')
    return at > 0 && value.indexOf('.', at) > at + 1 && !value.endsWith(".") && value.none(Char::isWhitespace)
}

private fun sessionExpiredMessage(store: CloudSyncStore): String? =
    if (store.session() == null && store.lastOutcome() == CloudSyncOutcome.SessionExpired) {
        "Your sign-in expired. Sign in again to keep syncing."
    } else {
        null
    }

internal fun cloudSyncReportMessage(report: CloudSyncReport): String = when (report.outcome) {
    CloudSyncOutcome.Synced -> buildString {
        append(if (report.pulled == 0 && report.pushed == 0) "Everything is up to date." else "Synced. ${report.pushed} sent, ${report.pulled} received.")
        if (report.heldBackByStrictMode > 0) {
            append(" Strict Mode kept ${report.heldBackByStrictMode} Rule${if (report.heldBackByStrictMode == 1) "" else "s"} unchanged.")
        }
    }
    CloudSyncOutcome.Offline -> "Couldn't reach the server. Everything will sync when you're back online."
    CloudSyncOutcome.SessionExpired -> "Your sign-in expired. Sign in again to keep syncing."
    CloudSyncOutcome.SignedOut -> "Sign in to sync."
    CloudSyncOutcome.NotConfigured -> "Cloud Sync isn't available in this build."
    CloudSyncOutcome.Failed -> report.message ?: "Sync didn't finish. Try again."
}

private fun cloudResultMessage(result: CloudResult<*>): String = when (result) {
    is CloudResult.Rejected -> result.message
    is CloudResult.Retryable -> result.message
    CloudResult.Unauthorized -> "That didn't work. Request a new code and try again."
    is CloudResult.Ok -> ""
}
