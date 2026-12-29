package com.kaleel.earnitv2

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import java.time.LocalDate

/** Today's to-dos with checkboxes, on the lock screen and in the rule. */
@Composable
internal fun DailyTodosCard(
    list: DailyTodoList,
    accentColor: Color,
    onSetDone: (DailyTodo, Boolean) -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (DailyTodo) -> Unit,
    modifier: Modifier = Modifier
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    val submit = {
        if (draft.isNotBlank()) onAdd(draft)
        draft = ""
        adding = false
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.32f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(TodoRequirement.NAME, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    text = if (list.items.isEmpty()) "None yet" else "${list.doneCount} of ${list.items.size} done",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (list.items.isEmpty() && !list.finished) {
                Text(
                    text = "Add at least one for today, up to ${DailyTodos.MAX_PER_DAY}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            list.items.forEachIndexed { index, todo ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TodoRow(todo, onSetDone = { onSetDone(todo, it) }, onRemove = { onRemove(todo) })
            }
            if (adding && list.canAdd) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(DailyTodos.MAX_TEXT_LENGTH) },
                    label = { Text("To-do") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { draft = ""; adding = false }) { Text("Cancel") }
                    TextButton(onClick = submit, enabled = draft.isNotBlank()) { Text("Add", color = accentColor) }
                }
            } else if (list.canAdd) {
                TextButton(onClick = { adding = true }) { Text("+ Add a to-do", color = accentColor) }
            }
        }
    }
}

@Composable
private fun TodoRow(todo: DailyTodo, onSetDone: (Boolean) -> Unit, onRemove: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 52.dp)
                .toggleable(value = todo.done, role = Role.Checkbox, onValueChange = onSetDone)
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val shape = RoundedCornerShape(7.dp)
            val done = MaterialTheme.colorScheme.tertiary
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(if (todo.done) done else Color.Transparent, shape)
                    .border(2.dp, if (todo.done) done else muted, shape),
                contentAlignment = Alignment.Center
            ) {
                if (todo.done) {
                    Icon(
                        painter = painterResource(R.drawable.ic_earnit_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = todo.text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (todo.done) muted else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (todo.done) TextDecoration.LineThrough else null
            )
        }
        if (!todo.done) {
            TextButton(
                onClick = onRemove,
                modifier = Modifier.semantics { contentDescription = "Remove ${todo.text}" }
            ) { Text("Remove", style = MaterialTheme.typography.labelMedium, color = muted) }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DailyTodosCardPreview() {
    EarnitV2Theme {
        DailyTodosCard(
            list = DailyTodoList(
                LocalDate.now(),
                listOf(DailyTodo("1", "Send the client invoice", true), DailyTodo("2", "Book the dentist"))
            ),
            accentColor = MaterialTheme.colorScheme.primary,
            onSetDone = { _, _ -> },
            onAdd = {},
            onRemove = {}
        )
    }
}
