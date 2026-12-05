package com.paw.sms.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paw.sms.domain.model.Campaign
import com.paw.sms.domain.model.CampaignStatus
import com.paw.sms.domain.model.Recipient
import com.paw.sms.ui.theme.PawTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var isArabic by remember { mutableStateOf(true) }
            var darkTheme by remember { mutableStateOf(false) }

            val layoutDir = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                PawTheme(darkTheme = darkTheme) {
                    PawMainScreen(
                        isArabic = isArabic,
                        onToggleLanguage = { isArabic = !isArabic },
                        darkTheme = darkTheme,
                        onToggleTheme = { darkTheme = !darkTheme }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PawMainScreen(
    isArabic: Boolean,
    onToggleLanguage: () -> Unit,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    viewModel: MainViewModel = hiltViewModel()
) {
    val campaigns by viewModel.campaigns.collectAsStateWithLifecycle()
    val recipients by viewModel.addressBook.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var currentGroupInput by remember { mutableStateOf("Default") }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshStatus()
    }

    val bundlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (content != null) viewModel.importTransferBundle(content)
        }
    }

    val csvPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (content != null) {
                val isCsv = uri.toString().lowercase().endsWith(".csv")
                viewModel.importCsvOrTxt(content, isCsv)
            }
        }
    }

    val contactPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null) {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use { c ->
                if (c.moveToFirst()) {
                    val idIdx = c.getColumnIndex(ContactsContract.Contacts._ID)
                    val nameIdx = c.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                    val hasPhoneIdx = c.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER)
                    val contactId = if (idIdx >= 0) c.getString(idIdx) else return@use
                    val name = if (nameIdx >= 0) c.getString(nameIdx).orEmpty() else ""
                    val hasPhone = if (hasPhoneIdx >= 0) c.getInt(hasPhoneIdx) > 0 else false
                    if (hasPhone) {
                        val phoneCursor = context.contentResolver.query(
                            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            null,
                            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                            arrayOf(contactId),
                            null
                        )
                        phoneCursor?.use { pc ->
                            if (pc.moveToFirst()) {
                                val numIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                                val num = if (numIdx >= 0) pc.getString(numIdx).orEmpty() else ""
                                if (num.isNotBlank()) viewModel.addRecipient(name, num, currentGroupInput.ifBlank { "Default" })
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isArabic) "PAW — نظام حملات الرسائل" else "PAW — SMS Campaign System",
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    TextButton(onClick = onToggleLanguage) {
                        Text(if (isArabic) "EN" else "AR")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Campaign, contentDescription = null) },
                    label = { Text(if (isArabic) "الحملات" else "Campaigns") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Contacts, contentDescription = null) },
                    label = { Text(if (isArabic) "المستلمون" else "Recipients") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Wifi, contentDescription = null) },
                    label = { Text(if (isArabic) "الجسر" else "Bridge") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text(if (isArabic) "الإعدادات" else "Settings") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            when (selectedTab) {
                0 -> CampaignsTab(
                    isArabic = isArabic,
                    campaigns = campaigns,
                    recipients = recipients,
                    onImportBundle = { bundlePicker.launch(arrayOf("application/json", "*/*")) },
                    onCreateQuick = { name, msg, target -> viewModel.createQuickCampaign(name, msg, target) },
                    onConfirm = { viewModel.confirmAndStartCampaign(it) },
                    onPause = { viewModel.pauseCampaign(it) },
                    onResume = { viewModel.resumeCampaign(it) },
                    onCancel = { viewModel.cancelCampaign(it) },
                    onRetry = { viewModel.retryFailed(it) }
                )
                1 -> RecipientsTab(
                    isArabic = isArabic,
                    recipients = recipients,
                    group = currentGroupInput,
                    onGroupChange = { currentGroupInput = it },
                    onAdd = { n, p, g -> viewModel.addRecipient(n, p, g) },
                    onDelete = { viewModel.deleteRecipient(it) },
                    onPickContact = { contactPicker.launch(null) },
                    onImportFile = { csvPicker.launch(arrayOf("text/*", "text/csv", "*/*")) }
                )
                2 -> BridgeTab(
                    isArabic = isArabic,
                    uiState = uiState,
                    onStart = { viewModel.startBridge() },
                    onStop = { viewModel.stopBridge() },
                    onGeneratePin = { viewModel.generatePin() },
                    onRevoke = { viewModel.revokePairing() }
                )
                3 -> SettingsTab(
                    isArabic = isArabic,
                    uiState = uiState,
                    darkTheme = darkTheme,
                    onToggleTheme = onToggleTheme,
                    onSelectSim = { viewModel.selectSim(it) },
                    onToggleConfirm = { viewModel.setRequireConfirmation(it) },
                    onRequestPermissions = {
                        val perms = mutableListOf(
                            Manifest.permission.SEND_SMS,
                            Manifest.permission.READ_PHONE_STATE,
                            Manifest.permission.READ_CONTACTS
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        permissionLauncher.launch(perms.toTypedArray())
                    }
                )
            }
        }
    }
}

@Composable
private fun CampaignsTab(
    isArabic: Boolean,
    campaigns: List<Campaign>,
    recipients: List<Recipient>,
    onImportBundle: () -> Unit,
    onCreateQuick: (String, String, List<Recipient>) -> Unit,
    onConfirm: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var confirmTarget by remember { mutableStateOf<Campaign?>(null) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = { showCreateDialog = true },
            enabled = recipients.isNotEmpty(),
            modifier = Modifier.weight(1f)
        ) {
            Text(if (isArabic) "حملة جديدة (${recipients.size})" else "New Campaign (${recipients.size})")
        }
        OutlinedButton(onClick = onImportBundle, modifier = Modifier.weight(1f)) {
            Text(if (isArabic) "استيراد .paw.json" else "Import .paw.json")
        }
    }
    Spacer(Modifier.height(12.dp))

    if (campaigns.isEmpty()) {
        Text(
            if (isArabic) "لا توجد حملات بعد. أنشئ حملة من لوحة الويب أو من هنا."
            else "No campaigns yet. Create one from the web dashboard or here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(campaigns, key = { it.id }) { c ->
                val processed = (c.totalRecipients - c.pendingCount).coerceAtLeast(0)
                val progress = if (c.totalRecipients > 0) processed.toFloat() / c.totalRecipients else 0f
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(c.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(c.status.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (isArabic)
                                "الإجمالي: ${c.totalRecipients} | مُرسل: ${c.sentCount} | مُسلّم: ${c.deliveredCount} | فشل: ${c.failedCount} | غير مؤكد: ${c.unknownCount}"
                            else
                                "Total: ${c.totalRecipients} | Sent: ${c.sentCount} | Delivered: ${c.deliveredCount} | Failed: ${c.failedCount} | Unknown: ${c.unknownCount}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        c.lastError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (c.status == CampaignStatus.READY || c.status == CampaignStatus.DRAFT) {
                                Button(onClick = { confirmTarget = c }) {
                                    Text(if (isArabic) "تأكيد وإرسال" else "Confirm & Send")
                                }
                            }
                            if (c.status == CampaignStatus.RUNNING || c.status == CampaignStatus.QUEUED) {
                                OutlinedButton(onClick = { onPause(c.id) }) {
                                    Text(if (isArabic) "إيقاف مؤقت" else "Pause")
                                }
                            }
                            if (c.status == CampaignStatus.PAUSED) {
                                Button(onClick = { onResume(c.id) }) {
                                    Text(if (isArabic) "استئناف" else "Resume")
                                }
                            }
                            if (c.status.isActive || c.status == CampaignStatus.READY) {
                                TextButton(onClick = { onCancel(c.id) }) {
                                    Text(if (isArabic) "إلغاء" else "Cancel", color = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (c.failedCount > 0 && c.status.isTerminal) {
                                OutlinedButton(onClick = { onRetry(c.id) }) {
                                    Text(if (isArabic) "إعادة الفاشل" else "Retry Failed")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        val groups = remember(recipients) {
            listOf("ALL") + recipients.map { it.groupName.ifBlank { "Default" } }.distinct()
        }
        var selectedGroup by remember { mutableStateOf("ALL") }
        val targetRecipients = remember(recipients, selectedGroup) {
            if (selectedGroup == "ALL") recipients
            else recipients.filter { it.groupName.ifBlank { "Default" } == selectedGroup }
        }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(if (isArabic) "إنشاء حملة لمجموعة" else "Create Group Campaign") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isArabic) "اختر المجموعة المستهدفة (${targetRecipients.size}):"
                        else "Target Group (${targetRecipients.size}):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        groups.forEach { g ->
                            val count = if (g == "ALL") recipients.size
                            else recipients.count { it.groupName.ifBlank { "Default" } == g }
                            val label = if (g == "ALL") (if (isArabic) "الكل ($count)" else "All ($count)") else "$g ($count)"
                            FilterChip(
                                selected = selectedGroup == g,
                                onClick = { selectedGroup = g },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (isArabic) "اسم الحملة (للحفظ فقط - لا يُرسل)" else "Campaign Title (internal only)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text(if (isArabic) "نص رسالة SMS (الذي سيصل للمستلم)" else "SMS Message Body (sent to recipient)") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = body.isNotBlank() && targetRecipients.isNotEmpty(),
                    onClick = {
                        if (body.isNotBlank() && targetRecipients.isNotEmpty()) {
                            onCreateQuick(name, body, targetRecipients)
                            showCreateDialog = false
                        }
                    }
                ) { Text(if (isArabic) "إنشاء (${targetRecipients.size})" else "Create (${targetRecipients.size})") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(if (isArabic) "إلغاء" else "Cancel")
                }
            }
        )
    }

    confirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmTarget = null },
            title = { Text(if (isArabic) "تأكيد إرسال SMS" else "Confirm SMS Sending") },
            text = {
                Text(
                    if (isArabic)
                        "سيتم إرسال رسائل SMS حقيقية إلى ${target.totalRecipients} مستلم عبر شريحة SIM (${target.simDisplayName}). قد يطبق مزود الخدمة رسوم الرسائل."
                    else
                        "Real SMS messages will be sent to ${target.totalRecipients} recipients via SIM (${target.simDisplayName}). Carrier SMS charges may apply."
                )
            },
            confirmButton = {
                Button(onClick = {
                    onConfirm(target.id)
                    confirmTarget = null
                }) { Text(if (isArabic) "ابدأ الإرسال" else "Start Sending") }
            },
            dismissButton = {
                TextButton(onClick = { confirmTarget = null }) {
                    Text(if (isArabic) "تراجع" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun RecipientsTab(
    isArabic: Boolean,
    recipients: List<Recipient>,
    group: String,
    onGroupChange: (String) -> Unit,
    onAdd: (String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onPickContact: () -> Unit,
    onImportFile: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var filterGroup by remember { mutableStateOf("ALL") }

    val existingGroups = remember(recipients) {
        recipients.map { it.groupName.ifBlank { "Default" } }.distinct()
    }
    val filteredRecipients = remember(recipients, filterGroup) {
        if (filterGroup == "ALL") recipients
        else recipients.filter { it.groupName.ifBlank { "Default" } == filterGroup }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(if (isArabic) "الاسم" else "Name") },
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text(if (isArabic) "الهاتف" else "Phone") },
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = group,
            onValueChange = onGroupChange,
            label = { Text(if (isArabic) "المجموعة (اكتب اسماً جديداً أو اختر)" else "Group (type new or pick)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (existingGroups.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                existingGroups.forEach { g ->
                    SuggestionChip(
                        onClick = { onGroupChange(g) },
                        label = { Text(g) }
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (phone.isNotBlank()) {
                    onAdd(name, phone, group.ifBlank { "Default" })
                    name = ""
                    phone = ""
                }
            }) { Text(if (isArabic) "إضافة" else "Add") }
            OutlinedButton(onClick = onPickContact) {
                Text(if (isArabic) "جهات الاتصال" else "Contacts")
            }
            OutlinedButton(onClick = onImportFile) {
                Text(if (isArabic) "CSV / TXT" else "CSV / TXT")
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = filterGroup == "ALL",
                onClick = { filterGroup = "ALL" },
                label = { Text(if (isArabic) "الكل (${recipients.size})" else "All (${recipients.size})") }
            )
            existingGroups.forEach { g ->
                val count = recipients.count { it.groupName.ifBlank { "Default" } == g }
                FilterChip(
                    selected = filterGroup == g,
                    onClick = { filterGroup = g },
                    label = { Text("$g ($count)") }
                )
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filteredRecipients, key = { it.id }) { r ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name.ifBlank { r.normalizedPhone }, fontWeight = FontWeight.Medium)
                            Text(
                                "${r.normalizedPhone.ifBlank { r.rawPhone }} • ${r.groupName}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (!r.isValid) {
                                Text(r.validationWarning ?: "Invalid", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        IconButton(onClick = { onDelete(r.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BridgeTab(
    isArabic: Boolean,
    uiState: BridgeUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onGeneratePin: () -> Unit,
    onRevoke: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (isArabic) "حالة الجسر المحلي" else "Local Bridge Status",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (uiState.isRunning)
                        (if (isArabic) "نشط على: ${uiState.bridgeUrl}" else "Running at: ${uiState.bridgeUrl}")
                    else
                        (if (isArabic) "متوقف" else "Stopped")
                )
                Text(
                    if (uiState.isWifiConnected)
                        (if (isArabic) "شبكة Wi-Fi متصلة" else "Wi-Fi Connected")
                    else
                        (if (isArabic) "غير متصل بـ Wi-Fi (متاح عبر USB ADB 127.0.0.1)" else "No Wi-Fi (USB ADB 127.0.0.1 mode)")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!uiState.isRunning) {
                        Button(onClick = onStart) { Text(if (isArabic) "تشغيل الجسر" else "Start Bridge") }
                    } else {
                        OutlinedButton(onClick = onStop) { Text(if (isArabic) "إيقاف الجسر" else "Stop Bridge") }
                    }
                    Button(onClick = onGeneratePin, enabled = uiState.isRunning) {
                        Text(if (isArabic) "توليد رمز PIN" else "Generate PIN")
                    }
                }
                uiState.pairingPin?.let { pin ->
                    Text(
                        if (isArabic) "رمز الاقتران (صالح لـ 5 دقائق): $pin" else "Pairing PIN (valid 5 min): $pin",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (uiState.isPaired) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isArabic) "مقترن مع: ${uiState.pairedClientName}" else "Paired: ${uiState.pairedClientName}",
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = onRevoke) {
                            Text(if (isArabic) "إلغاء الاقتران" else "Revoke", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (isArabic) "تعليمات الاتصال الآمن" else "Secure Connection Guide",
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (isArabic)
                        "1. على نفس شبكة Wi-Fi، افتح الرابط ${uiState.bridgeUrl} في متصفح الكمبيوتر لتشغيل لوحة التحكم مباشرة دون قيود Mixed Content.\n" +
                            "2. أو عبر كابل USB مع GitHub Pages: نفّذ adb forward tcp:8765 tcp:8765 واتصل بـ http://127.0.0.1:8765.\n" +
                            "3. أو صدّر ملف .paw.json من الويب واستورده هنا."
                    else
                        "1. On the same Wi-Fi, open ${uiState.bridgeUrl} in your browser for direct same-origin dashboard access.\n" +
                            "2. Or via USB with GitHub Pages: run 'adb forward tcp:8765 tcp:8765' and connect to http://127.0.0.1:8765.\n" +
                            "3. Or export a .paw.json bundle from the web dashboard and import it here.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun SettingsTab(
    isArabic: Boolean,
    uiState: BridgeUiState,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onSelectSim: (Int) -> Unit,
    onToggleConfirm: (Boolean) -> Unit,
    onRequestPermissions: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                Text(if (isArabic) "طلب أذونات SMS و SIM وجهات الاتصال" else "Grant SMS, SIM & Contacts Permissions")
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (isArabic) "اختيار شريحة SIM" else "Select SIM Card", fontWeight = FontWeight.Bold)
                    if (uiState.sims.isEmpty()) {
                        Text(if (isArabic) "لم يتم العثور على شرائح نشطة أو الإذن مفقود" else "No active SIMs found or permission missing")
                    } else {
                        uiState.sims.forEach { sim ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${sim.displayName} (${sim.carrierName})")
                                OutlinedButton(onClick = { onSelectSim(sim.subscriptionId) }) {
                                    Text(
                                        if (uiState.selectedSimId == sim.subscriptionId)
                                            (if (isArabic) "محددة" else "Selected")
                                        else
                                            (if (isArabic) "اختيار" else "Select")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isArabic) "طلب تأكيد الجهاز قبل الإرسال" else "Require confirmation on device")
                        Switch(checked = uiState.requireConfirmation, onCheckedChange = onToggleConfirm)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isArabic) "الوضع الداكن" else "Dark Theme")
                        Switch(checked = darkTheme, onCheckedChange = { onToggleTheme() })
                    }
                }
            }
        }
    }
}
