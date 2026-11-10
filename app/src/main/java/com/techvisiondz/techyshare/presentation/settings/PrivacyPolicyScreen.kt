package com.techvisiondz.techyshare.presentation.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techvisiondz.techyshare.R

/**
 * Localized privacy policy, accurately reflecting the app architecture:
 * no accounts, no backend, no cloud services, no analytics; direct
 * device-to-device transfers over local Wi-Fi Direct/Bluetooth; local-only
 * storage; SHA-256 integrity verification for transferred files.
 */
@Composable
fun PrivacyPolicyScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Section(title = stringResource(R.string.privacy_overview_title)) {
            Paragraph(stringResource(R.string.privacy_overview_body))
        }

        Section(title = stringResource(R.string.privacy_data_handled_title)) {
            Bullet(stringResource(R.string.privacy_data_handled_files))
            Bullet(stringResource(R.string.privacy_data_handled_device_name))
            Bullet(stringResource(R.string.privacy_data_handled_connection_data))
            Bullet(stringResource(R.string.privacy_data_handled_history))
            Bullet(stringResource(R.string.privacy_data_handled_settings))
        }

        Section(title = stringResource(R.string.privacy_storage_title)) {
            Paragraph(stringResource(R.string.privacy_storage_body))
        }

        Section(title = stringResource(R.string.privacy_connectivity_title)) {
            Paragraph(stringResource(R.string.privacy_connectivity_body))
        }

        Section(title = stringResource(R.string.privacy_security_title)) {
            Paragraph(stringResource(R.string.privacy_security_body))
        }

        Section(title = stringResource(R.string.privacy_permissions_title)) {
            Paragraph(stringResource(R.string.privacy_permissions_body))
        }

        Section(title = stringResource(R.string.privacy_sharing_title)) {
            Paragraph(stringResource(R.string.privacy_sharing_body))
        }

        Section(title = stringResource(R.string.privacy_retention_title)) {
            Paragraph(stringResource(R.string.privacy_retention_body))
        }

        Section(title = stringResource(R.string.privacy_rights_title)) {
            Paragraph(stringResource(R.string.privacy_rights_body))
        }

        Section(title = stringResource(R.string.privacy_contact_title)) {
            Paragraph(stringResource(R.string.privacy_contact_body))
            val context = LocalContext.current
            val contactEmail = stringResource(R.string.privacy_contact_email_value)
            Button(
                onClick = {
                    val intent = Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("mailto:$contactEmail")
                    }
                    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.privacy_contact_email_value))
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PrivacyTip,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.privacy_footer_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp, start = 4.dp)
    )
    content()
}

@Composable
private fun Paragraph(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun Bullet(text: String) {
    Row(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(
            text = "•  ",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
        )
    }
}
