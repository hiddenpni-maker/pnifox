package ir.pnifox.feature.settings

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.pnifox.core.ui.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
)

@Composable
fun PerAppProxyDialog(
    enabled: Boolean,
    whitelistMode: Boolean,
    selectedPackages: Set<String>,
    onDismiss: () -> Unit,
    onSave: (enabled: Boolean, whitelistMode: Boolean, packages: Set<String>) -> Unit,
) {
    val context = LocalContext.current
    var isEnabled by remember(enabled) { mutableStateOf(enabled) }
    var isWhitelist by remember(whitelistMode) { mutableStateOf(whitelistMode) }
    var selected by remember(selectedPackages) { mutableStateOf(selectedPackages) }
    var searchQuery by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var allApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }

    LaunchedEffect(Unit) {
        allApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val selfPkg = context.packageName
            runCatching {
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .filter { it.packageName != selfPkg }
                    .map { info ->
                        val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                            (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                        val name = runCatching { pm.getApplicationLabel(info).toString() }
                            .getOrDefault(info.packageName)
                        InstalledAppItem(
                            packageName = info.packageName,
                            label = name,
                            isSystem = isSys,
                        )
                    }
                    .sortedBy { it.label.lowercase() }
            }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
        }
        loading = false
    }

    val filteredApps = remember(allApps, searchQuery, showSystemApps, selected) {
        val q = searchQuery.trim().lowercase()
        allApps
            .filter { app ->
                (showSystemApps || !app.isSystem || app.packageName in selected) &&
                    (q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q))
            }
            .sortedWith(
                compareByDescending<InstalledAppItem> { it.packageName in selected }
                    .thenBy { it.label.lowercase() },
            )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Apps, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = tr("Per-App Proxy", "پروکسی جداگانه برنامه‌ها"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // 3-Way Mode Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = !isEnabled,
                        onClick = { isEnabled = false },
                        label = { Text(tr("Off (All)", "خاموش"), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                    )
                    FilterChip(
                        selected = isEnabled && isWhitelist,
                        onClick = {
                            isEnabled = true
                            isWhitelist = true
                        },
                        label = { Text(tr("Allow Only", "فقط مجازها"), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                    )
                    FilterChip(
                        selected = isEnabled && !isWhitelist,
                        onClick = {
                            isEnabled = true
                            isWhitelist = false
                        },
                        label = { Text(tr("Bypass", "مستثنی"), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        !isEnabled -> tr(
                            "All installed apps route through VPN normally.",
                            "همه برنامه‌های گوشی به‌صورت عادی از VPN رد می‌شوند.",
                        )
                        isWhitelist -> tr(
                            "Allowed mode: ONLY checked apps use VPN; all other apps connect directly.",
                            "حالت مجاز: فقط برنامه‌های تیک‌خورده از VPN رد می‌شوند و بقیه مستقیم وصل می‌شوند.",
                        )
                        else -> tr(
                            "Bypass mode: checked apps connect DIRECTLY (no VPN); all other apps use VPN.",
                            "حالت غیرمجاز (مستثنی): برنامه‌های تیک‌خورده مستقیم و بدون VPN وصل می‌شوند (مناسب بانک‌ها و اپ‌های ایرانی).",
                        )
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Public Wi-Fi Captive Portal login services are bypassed automatically.",
                        "سرویس‌های ورود وای‌فای عمومی (Captive Portal) به‌صورت خودکار بایپس می‌شوند.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )

                if (isEnabled) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(tr("Search app name or package...", "جستجوی نام برنامه یا پکیج..."), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp))
                                }
                            }
                        } else null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Switch(
                                checked = showSystemApps,
                                onCheckedChange = { showSystemApps = it },
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tr("System apps", "برنامه‌های سیستمی"),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (selected.isNotEmpty()) {
                            TextButton(onClick = { selected = emptySet() }) {
                                Text(
                                    text = tr("Clear (${selected.size})", "پاک کردن (${selected.size})"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    if (loading) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                val isChecked = app.packageName in selected
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isChecked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    border = if (isChecked) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selected = if (isChecked) selected - app.packageName else selected + app.packageName
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                selected = if (checked) selected + app.packageName else selected - app.packageName
                                            },
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = app.label,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (app.isSystem) {
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                                    ) {
                                                        Text(
                                                            text = tr("SYS", "سیستمی"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = app.packageName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(isEnabled, isWhitelist, selected)
                    onDismiss()
                },
            ) {
                Text(tr("Save & Apply", "ذخیره"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel", "لغو"))
            }
        },
    )
}
