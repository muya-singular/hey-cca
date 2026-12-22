package ke.co.converters.heycca.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import ke.co.converters.heycca.R
import ke.co.converters.heycca.data.history.HistoryEntry
import java.text.DateFormat
import java.util.Date

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, action: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(4.dp, 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), "Back") }
    Text(title, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleLarge)
    action()
}

@Composable
fun HistoryScreen(entries: List<HistoryEntry>, onClear: () -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    ScreenHeader("Command history", onBack) { if (entries.isNotEmpty()) TextButton(onClear) { Text("Clear") } }
    if (entries.isEmpty()) {
        Text("Commands you give P will show up here.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    LazyColumn {
        items(entries) { entry ->
            Column(Modifier.fillMaxWidth().padding(20.dp, 12.dp)) {
                Text(entry.command, style = MaterialTheme.typography.bodyLarge)
                Text(
                    entry.response, style = MaterialTheme.typography.bodyMedium,
                    color = if (entry.succeeded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
                Text(format.format(Date(entry.time)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
