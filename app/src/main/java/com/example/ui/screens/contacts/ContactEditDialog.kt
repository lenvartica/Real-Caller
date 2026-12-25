package com.example.ui.screens.contacts

import android.provider.ContactsContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.contacts.ContactDraft

@Composable
fun ContactEditDialog(
    initialDraft: ContactDraft,
    onSave: (ContactDraft) -> Unit,
    onDismiss: () -> Unit
) {
    var firstName by remember(initialDraft) { mutableStateOf(initialDraft.firstName) }
    var lastName by remember(initialDraft) { mutableStateOf(initialDraft.lastName) }
    var phone by remember(initialDraft) { mutableStateOf(initialDraft.phoneNumber) }
    var email by remember(initialDraft) { mutableStateOf(initialDraft.email) }
    var phoneType by remember(initialDraft) { mutableIntStateOf(initialDraft.phoneType) }
    var starred by remember(initialDraft) { mutableStateOf(initialDraft.starred) }

    val canSave = (firstName.isNotBlank() || lastName.isNotBlank()) && phone.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialDraft.contactId == null) "New contact" else "Edit contact")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = firstName,
                    onValueChange = { firstName = it },
                    label = { Text("First name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_first_name_input")
                )
                OutlinedTextField(
                    value = lastName,
                    onValueChange = { lastName = it },
                    label = { Text("Last name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_last_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_phone_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE to "Mobile",
                        ContactsContract.CommonDataKinds.Phone.TYPE_HOME to "Home",
                        ContactsContract.CommonDataKinds.Phone.TYPE_WORK to "Work"
                    ).forEach { (type, label) ->
                        FilterChip(
                            selected = phoneType == type,
                            onClick = { phoneType = type },
                            label = { Text(label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_email_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Add to Favorites",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = starred,
                        onCheckedChange = { starred = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initialDraft.copy(
                            firstName = firstName,
                            lastName = lastName,
                            phoneNumber = phone,
                            phoneType = phoneType,
                            email = email,
                            starred = starred
                        )
                    )
                },
                enabled = canSave,
                modifier = Modifier.testTag("contact_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
