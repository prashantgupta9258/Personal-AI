package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMono

@Composable
fun RenameConversationDialog(
  currentTitle: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var text by remember(currentTitle) { mutableStateOf(currentTitle) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rename conversation") },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        singleLine = true,
        label = { Text("Title") },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("rename_dialog_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(text.trim()) },
        enabled = text.isNotBlank(),
        modifier = Modifier.testTag("rename_dialog_confirm"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun ConfirmDeleteDialog(
  title: String,
  message: String,
  confirmLabel: String = "Delete",
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(message) },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.error,
          contentColor = MaterialTheme.colorScheme.onError,
        ),
        modifier = Modifier.testTag("confirm_delete_button"),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun EditMessageDialog(
  initialContent: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var text by remember(initialContent) { mutableStateOf(initialContent) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Edit message") },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        minLines = 3,
        maxLines = 8,
        label = { Text("Message") },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("edit_message_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(text.trim()) },
        enabled = text.isNotBlank(),
        modifier = Modifier.testTag("edit_message_confirm"),
      ) {
        Text("Save & resend")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun SingleChoiceDialog(
  title: String,
  options: List<String>,
  selectedOption: String,
  onDismiss: () -> Unit,
  onSelect: (String) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        options.forEach { option ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                onSelect(option)
                onDismiss()
              }
              .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(
              selected = option == selectedOption,
              onClick = {
                onSelect(option)
                onDismiss()
              },
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = option,
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Close")
      }
    },
  )
}

@Composable
fun ExportJsonDialog(
  title: String = "Local backup export",
  jsonPreview: String,
  copyLabel: String = "Copy",
  onShare: (() -> Unit)? = null,
  onCopy: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 320.dp)
          .verticalScroll(rememberScrollState()),
      ) {
        Text(
          text = jsonPreview,
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(onClick = onCopy) {
        Text(copyLabel)
      }
    },
    dismissButton = {
      Row {
        if (onShare != null) {
          TextButton(onClick = onShare) {
            Text("Share")
          }
        }
        TextButton(onClick = onDismiss) {
          Text("Close")
        }
      }
    },
  )
}

@Composable
fun MemoryEditorDialog(
  initialEntry: com.example.domain.model.MemoryEntry?,
  prefilledContent: String = "",
  sourceConversationId: String? = null,
  onDismiss: () -> Unit,
  onSave: (com.example.domain.model.MemoryEntry) -> Unit,
) {
  var title by remember(initialEntry) { mutableStateOf(initialEntry?.title.orEmpty()) }
  var content by remember(initialEntry, prefilledContent) {
    mutableStateOf(initialEntry?.content ?: prefilledContent)
  }
  var category by remember(initialEntry) {
    mutableStateOf(initialEntry?.category ?: com.example.domain.model.MemoryCategory.FACT)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (initialEntry == null) "Save to local memory" else "Edit memory entry") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          singleLine = true,
          label = { Text("Short title") },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("memory_dialog_title"),
        )
        OutlinedTextField(
          value = content,
          onValueChange = { content = it },
          minLines = 3,
          maxLines = 6,
          label = { Text("Fact, preference, or note") },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("memory_dialog_content"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        ) {
          com.example.domain.model.MemoryCategory.entries.forEach { cat ->
            androidx.compose.material3.FilterChip(
              selected = category == cat,
              onClick = { category = cat },
              label = { Text(cat.label.substringBefore(" ")) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val entry = (initialEntry ?: com.example.domain.model.MemoryEntry(
            title = title.trim(),
            content = content.trim(),
            category = category,
            sourceConversationId = sourceConversationId,
          )).copy(
            title = title.trim(),
            content = content.trim(),
            category = category,
            updatedAt = System.currentTimeMillis(),
          )
          onSave(entry)
        },
        enabled = title.isNotBlank() && content.isNotBlank(),
        modifier = Modifier.testTag("memory_dialog_save"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

