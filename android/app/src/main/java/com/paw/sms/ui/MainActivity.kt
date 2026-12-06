package com.paw.sms.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paw.sms.domain.model.Campaign
import com.paw.sms.domain.model.CampaignStatus
import com.paw.sms.domain.model.Recipient
import com.paw.sms.domain.model.Template
import com.paw.sms.domain.util.MessagePersonalizer
import com.paw.sms.domain.util.SmsSegmentCalculator
import com.paw.sms.ui.theme.PawTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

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
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var activeContactGroup by remember { mutableStateOf("Default") }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
                                if (num.isNotBlank()) {
                                    viewModel.addRecipient(name, num, listOf(activeContactGroup.ifBlank { "Default" }))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val requestAllPermissions: () -> Unit = {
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

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    if (uiState.showOnboarding) {
        OnboardingScreen(
            isArabic = isArabic,
            onToggleLanguage = onToggleLanguage,
            onFinish = {
                viewModel.completeOnboarding()
                requestAllPermissions()
            }
        )
        return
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
                    groups = groups,
                    templates = templates,
                    onImportBundle = { bundlePicker.launch(arrayOf("application/json", "*/*")) },
                    onCreateQuick = { name, msg, target, batch, delay ->
                        viewModel.createQuickCampaign(name, msg, target, batch, delay)
                    },
                    onSaveTemplate = { name, body -> viewModel.saveTemplate(name, body) },
                    onConfirm = { viewModel.confirmAndStartCampaign(it) },
                    onPause = { viewModel.pauseCampaign(it) },
                    onResume = { viewModel.resumeCampaign(it) },
                    onCancel = { viewModel.cancelCampaign(it) },
                    onRetry = { viewModel.retryFailed(it) },
                    onLoadCampaignRecipients = { id -> viewModel.getCampaignRecipients(id) },
                    onShareCsvReport = { campaign ->
                        scope.launch {
                            val csv = viewModel.buildCampaignCsvReport(campaign.id)
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_SUBJECT, "PAW Report: ${campaign.name}")
                                putExtra(Intent.EXTRA_TEXT, csv)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Export Report"))
                        }
                    }
                )
                1 -> RecipientsTab(
                    isArabic = isArabic,
                    recipients = recipients,
                    groups = groups,
                    activeGroup = activeContactGroup,
                    onActiveGroupChange = { activeContactGroup = it },
                    onAdd = { n, p, gList, custom -> viewModel.addRecipient(n, p, gList, custom) },
                    onUpdate = { id, n, gList, custom -> viewModel.updateRecipient(id, n, gList, custom) },
                    onDelete = { viewModel.deleteRecipient(it) },
                    onCreateGroup = { viewModel.createGroup(it) },
                    onDeleteGroup = { viewModel.deleteGroup(it) },
                    onAssignToGroup = { ids, grp, add -> viewModel.assignRecipientsToGroup(ids, grp, add) },
                    onPickContact = { contactPicker.launch(null) },
                    onImportFile = { csvPicker.launch(arrayOf("text/*", "text/csv", "*/*")) }
                )
                2 -> BridgeTab(
                    isArabic = isArabic,
                    uiState = uiState,
                    onStart = { viewModel.startBridge() },
                    onStop = { viewModel.stopBridge() },
                    onGeneratePin = { viewModel.generatePin() },
                    onRevoke = { viewModel.revokePairing() },
                    onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
                3 -> SettingsTab(
                    isArabic = isArabic,
                    uiState = uiState,
                    darkTheme = darkTheme,
                    onToggleTheme = onToggleTheme,
                    onSelectSim = { viewModel.selectSim(it) },
                    onToggleConfirm = { viewModel.setRequireConfirmation(it) },
                    onReplayOnboarding = { viewModel.replayOnboarding() },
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
    groups: List<String>,
    templates: List<Template>,
    onImportBundle: () -> Unit,
    onCreateQuick: (String, String, List<Recipient>, Int, Long) -> Unit,
    onSaveTemplate: (String, String) -> Unit,
    onConfirm: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onLoadCampaignRecipients: suspend (String) -> List<Recipient>,
    onShareCsvReport: (Campaign) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var confirmTarget by remember { mutableStateOf<Campaign?>(null) }
    var detailTarget by remember { mutableStateOf<Campaign?>(null) }
    var detailRecipients by remember { mutableStateOf<List<Recipient>>(emptyList()) }

    LaunchedEffect(detailTarget) {
        val c = detailTarget
        detailRecipients = if (c != null) onLoadCampaignRecipients(c.id) else emptyList()
    }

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
            if (isArabic) "لا توجد حملات بعد. أنشئ حملة لمجموعة أو من لوحة الويب."
            else "No campaigns yet. Create a group campaign or send from the web dashboard.",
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
                            Text(c.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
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
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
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
                            OutlinedButton(onClick = { detailTarget = c }) {
                                Text(if (isArabic) "التفاصيل" else "Details")
                            }
                            IconButton(onClick = { onShareCsvReport(c) }) {
                                Icon(Icons.Default.Share, contentDescription = "Share CSV")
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
        var delaySec by remember { mutableStateOf("2") }
        val groupOptions = remember(groups) { listOf("ALL") + groups }
        var selectedGroup by remember { mutableStateOf("ALL") }

        val targetRecipients = remember(recipients, selectedGroup) {
            if (selectedGroup == "ALL") recipients
            else recipients.filter { selectedGroup in it.effectiveGroups() }
        }
        val customKeys = remember(targetRecipients) {
            targetRecipients.flatMap { it.customFields.keys }.distinct().take(8)
        }
        val sample = targetRecipients.firstOrNull()
        val preview = remember(body, sample) {
            if (sample == null || body.isBlank()) ""
            else MessagePersonalizer.personalize(body, sample.name, sample.normalizedPhone, sample.customFields)
        }
        val segInfo = remember(preview, body) {
            SmsSegmentCalculator.analyze(preview.ifEmpty { body })
        }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(if (isArabic) "إنشاء حملة لمجموعة" else "Create Group Campaign") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        if (isArabic) "المجموعة المستهدفة (${targetRecipients.size}):"
                        else "Target Group (${targetRecipients.size}):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        groupOptions.forEach { g ->
                            val count = if (g == "ALL") recipients.size
                            else recipients.count { g in it.effectiveGroups() }
                            val label = if (g == "ALL") (if (isArabic) "الكل ($count)" else "All ($count)") else "$g ($count)"
                            FilterChip(
                                selected = selectedGroup == g,
                                onClick = { selectedGroup = g },
                                label = { Text(label) }
                            )
                        }
                    }

                    if (templates.isNotEmpty()) {
                        Text(if (isArabic) "القوالب المحفوظة:" else "Templates:", style = MaterialTheme.typography.labelSmall)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            templates.forEach { tpl ->
                                SuggestionChip(
                                    onClick = { body = tpl.body; if (name.isBlank()) name = tpl.name },
                                    label = { Text(tpl.name) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (isArabic) "اسم الحملة (للحفظ فقط - لا يُرسل)" else "Campaign Title (internal only)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(if (isArabic) "إدراج متغير:" else "Insert variable:", style = MaterialTheme.typography.labelSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("name", "phone").plus(customKeys).forEach { key ->
                            SuggestionChip(
                                onClick = { body = "$body{$key}" },
                                label = { Text("{$key}") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text(if (isArabic) "نص رسالة SMS (الذي سيصل للمستلم)" else "SMS Message Body (sent to recipient)") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        if (isArabic)
                            "${segInfo.encoding.name} • ${segInfo.characterCount} حرف • ${segInfo.segmentCount} جزء SMS"
                        else
                            "${segInfo.encoding.name} • ${segInfo.characterCount} chars • ${segInfo.segmentCount} SMS part(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (preview.isNotBlank()) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Text(
                                "${if (isArabic) "معاينة:" else "Preview:"}\n$preview",
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = delaySec,
                            onValueChange = { delaySec = it.filter { ch -> ch.isDigit() } },
                            label = { Text(if (isArabic) "التأخير (ثانية)" else "Delay (sec)") },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                if (body.isNotBlank()) {
                                    onSaveTemplate(name.ifBlank { "قالب ${templates.size + 1}" }, body)
                                }
                            }
                        ) {
                            Text(if (isArabic) "حفظ كقالب" else "Save Template")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = body.isNotBlank() && targetRecipients.isNotEmpty(),
                    onClick = {
                        val delayMs = (delaySec.toLongOrNull() ?: 2L).coerceIn(1L, 60L) * 1000L
                        onCreateQuick(name, body, targetRecipients, 10, delayMs)
                        showCreateDialog = false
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

    detailTarget?.let { camp ->
        AlertDialog(
            onDismissRequest = { detailTarget = null },
            title = { Text(camp.name) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(detailRecipients, key = { it.id }) { r ->
                        Column {
                            Text(
                                "${r.name.ifBlank { r.normalizedPhone }} — ${r.status.name}",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "${r.normalizedPhone} (${r.partsSent}/${r.partCount} sent, ${r.partsDelivered}/${r.partCount} delivered)",
                                style = MaterialTheme.typography.labelSmall
                            )
                            r.errorMessage?.let {
                                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onShareCsvReport(camp) }) {
                    Text(if (isArabic) "تصدير CSV" else "Export CSV")
                }
            },
            dismissButton = {
                TextButton(onClick = { detailTarget = null }) {
                    Text(if (isArabic) "إغلاق" else "Close")
                }
            }
        )
    }
}

@Composable
private fun RecipientsTab(
    isArabic: Boolean,
    recipients: List<Recipient>,
    groups: List<String>,
    activeGroup: String,
    onActiveGroupChange: (String) -> Unit,
    onAdd: (String, String, List<String>, Map<String, String>) -> Unit,
    onUpdate: (String, String, List<String>, Map<String, String>) -> Unit,
    onDelete: (String) -> Unit,
    onCreateGroup: (String) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onAssignToGroup: (Set<String>, String, Boolean) -> Unit,
    onPickContact: () -> Unit,
    onImportFile: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterGroup by remember { mutableStateOf("ALL") }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingRecipient by remember { mutableStateOf<Recipient?>(null) }
    var showGroupsDialog by remember { mutableStateOf(false) }
    var showBulkAssignDialog by remember { mutableStateOf(false) }

    val filteredRecipients = remember(recipients, filterGroup, searchQuery) {
        val q = searchQuery.trim().lowercase()
        recipients.filter { r ->
            val groupOk = filterGroup == "ALL" || filterGroup in r.effectiveGroups()
            val queryOk = q.isEmpty() ||
                r.name.lowercase().contains(q) ||
                r.normalizedPhone.lowercase().contains(q) ||
                r.rawPhone.lowercase().contains(q)
            groupOk && queryOk
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { editingRecipient = null; showAddEditDialog = true },
                modifier = Modifier.weight(1f)
            ) { Text(if (isArabic) "+ إضافة مستلم" else "+ Add Recipient") }
            OutlinedButton(onClick = { showGroupsDialog = true }) {
                Icon(Icons.Default.GroupAdd, contentDescription = null)
                Spacer(Modifier.padding(horizontal = 2.dp))
                Text(if (isArabic) "المجموعات" else "Groups")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPickContact, modifier = Modifier.weight(1f)) {
                Text(if (isArabic) "جهات الاتصال ($activeGroup)" else "Contacts ($activeGroup)")
            }
            OutlinedButton(onClick = onImportFile, modifier = Modifier.weight(1f)) {
                Text(if (isArabic) "استيراد CSV / TXT" else "Import CSV / TXT")
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text(if (isArabic) "بحث بالاسم أو الرقم..." else "Search by name or phone...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = filterGroup == "ALL",
                onClick = { filterGroup = "ALL" },
                label = { Text(if (isArabic) "الكل (${recipients.size})" else "All (${recipients.size})") }
            )
            groups.forEach { g ->
                val count = recipients.count { g in it.effectiveGroups() }
                FilterChip(
                    selected = filterGroup == g,
                    onClick = { filterGroup = g; onActiveGroupChange(g) },
                    label = { Text("$g ($count)") }
                )
            }
        }

        if (selectedIds.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isArabic) "محدد: ${selectedIds.size}" else "Selected: ${selectedIds.size}",
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showBulkAssignDialog = true }) {
                            Text(if (isArabic) "تعيين لمجموعة" else "Assign Group")
                        }
                        TextButton(onClick = { selectedIds = emptySet() }) {
                            Text(if (isArabic) "إلغاء" else "Clear")
                        }
                    }
                }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filteredRecipients, key = { it.id }) { r ->
                val isSelected = r.id in selectedIds
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { checked ->
                                selectedIds = if (checked) selectedIds + r.id else selectedIds - r.id
                            }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(r.name.ifBlank { r.normalizedPhone }, fontWeight = FontWeight.Medium)
                            Text(r.normalizedPhone.ifBlank { r.rawPhone }, style = MaterialTheme.typography.bodySmall)
                            Text(
                                r.effectiveGroups().joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (r.customFields.isNotEmpty()) {
                                Text(
                                    r.customFields.entries.joinToString(" | ") { "${it.key}: ${it.value}" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!r.isValid) {
                                Text(r.validationWarning ?: "Invalid", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        IconButton(onClick = { editingRecipient = r; showAddEditDialog = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit")
                        }
                        IconButton(onClick = { onDelete(r.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }
        }
    }

    if (showAddEditDialog) {
        val editing = editingRecipient
        var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
        var phone by remember(editing) { mutableStateOf(editing?.rawPhone.orEmpty()) }
        var selectedGroups by remember(editing) {
            mutableStateOf(
                editing?.effectiveGroups()?.toSet() ?: setOf(activeGroup.ifBlank { "Default" })
            )
        }
        var newGroupInput by remember { mutableStateOf("") }
        var customKey by remember { mutableStateOf("") }
        var customVal by remember { mutableStateOf("") }
        var customMap by remember(editing) { mutableStateOf(editing?.customFields ?: emptyMap()) }

        AlertDialog(
            onDismissRequest = { showAddEditDialog = false },
            title = {
                Text(
                    if (editing == null) (if (isArabic) "إضافة مستلم" else "Add Recipient")
                    else (if (isArabic) "تعديل المستلم" else "Edit Recipient")
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (isArabic) "الاسم" else "Name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (editing == null) {
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text(if (isArabic) "رقم الهاتف" else "Phone Number") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        if (isArabic) "المجموعات (يمكن اختيار أكثر من مجموعة):"
                        else "Groups (multi-select):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    groups.forEach { g ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = g in selectedGroups,
                                onCheckedChange = { checked ->
                                    selectedGroups = if (checked) selectedGroups + g else selectedGroups - g
                                }
                            )
                            Text(g)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newGroupInput,
                            onValueChange = { newGroupInput = it },
                            label = { Text(if (isArabic) "مجموعة جديدة" else "New group") },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            val clean = newGroupInput.trim()
                            if (clean.isNotEmpty()) {
                                onCreateGroup(clean)
                                selectedGroups = selectedGroups + clean
                                newGroupInput = ""
                            }
                        }) { Text("+") }
                    }

                    Text(
                        if (isArabic) "حقول مخصصة (مثل: المبلغ = 75):"
                        else "Custom fields (e.g. amount = 75):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    customMap.forEach { (k, v) ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("{$k} = $v", style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { customMap = customMap - k }) {
                                Text(if (isArabic) "حذف" else "Remove")
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = customKey,
                            onValueChange = { customKey = it },
                            label = { Text(if (isArabic) "الحقل" else "Key") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customVal,
                            onValueChange = { customVal = it },
                            label = { Text(if (isArabic) "القيمة" else "Value") },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            if (customKey.isNotBlank()) {
                                customMap = customMap + (customKey.trim() to customVal.trim())
                                customKey = ""
                                customVal = ""
                            }
                        }) { Text("+") }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val finalGroups = selectedGroups.toList().ifEmpty { listOf("Default") }
                    if (editing == null) {
                        if (phone.isNotBlank()) {
                            onAdd(name, phone, finalGroups, customMap)
                            showAddEditDialog = false
                        }
                    } else {
                        onUpdate(editing.id, name, finalGroups, customMap)
                        showAddEditDialog = false
                    }
                }) { Text(if (isArabic) "حفظ" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddEditDialog = false }) {
                    Text(if (isArabic) "إلغاء" else "Cancel")
                }
            }
        )
    }

    if (showGroupsDialog) {
        var newGrp by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGroupsDialog = false },
            title = { Text(if (isArabic) "إدارة المجموعات" else "Manage Groups") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newGrp,
                            onValueChange = { newGrp = it },
                            label = { Text(if (isArabic) "اسم المجموعة الجديدة" else "New group name") },
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            if (newGrp.isNotBlank()) {
                                onCreateGroup(newGrp.trim())
                                newGrp = ""
                            }
                        }) { Text(if (isArabic) "إنشاء" else "Create") }
                    }
                    groups.forEach { g ->
                        val count = recipients.count { g in it.effectiveGroups() }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("$g ($count)")
                            if (g != "Default") {
                                IconButton(onClick = { onDeleteGroup(g) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete group")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGroupsDialog = false }) {
                    Text(if (isArabic) "إغلاق" else "Close")
                }
            }
        )
    }

    if (showBulkAssignDialog) {
        var targetGroup by remember { mutableStateOf(groups.firstOrNull() ?: "Default") }
        AlertDialog(
            onDismissRequest = { showBulkAssignDialog = false },
            title = { Text(if (isArabic) "تعيين ${selectedIds.size} مستلم إلى مجموعة" else "Assign ${selectedIds.size} to Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    groups.forEach { g ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = targetGroup == g,
                                onClick = { targetGroup = g },
                                label = { Text(g) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        onAssignToGroup(selectedIds, targetGroup, false)
                        selectedIds = emptySet()
                        showBulkAssignDialog = false
                    }) { Text(if (isArabic) "إزالة من المجموعة" else "Remove") }
                    Button(onClick = {
                        onAssignToGroup(selectedIds, targetGroup, true)
                        selectedIds = emptySet()
                        showBulkAssignDialog = false
                    }) { Text(if (isArabic) "إضافة للمجموعة" else "Add to Group") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkAssignDialog = false }) {
                    Text(if (isArabic) "إلغاء" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun BridgeTab(
    isArabic: Boolean,
    uiState: BridgeUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onGeneratePin: () -> Unit,
    onRevoke: () -> Unit,
    onNotify: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (isArabic) "حالة الجسر المحلي" else "Local Bridge Status",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (uiState.isRunning) {
                    SelectionContainer {
                        Text(
                            if (isArabic) "نشط على: ${uiState.bridgeUrl}" else "Running at: ${uiState.bridgeUrl}",
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(uiState.bridgeUrl))
                            onNotify(if (isArabic) "تم نسخ الرابط" else "URL copied")
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(Modifier.padding(horizontal = 3.dp))
                            Text(if (isArabic) "نسخ الرابط" else "Copy URL")
                        }
                        OutlinedButton(onClick = {
                            runCatching { uriHandler.openUri(uiState.bridgeUrl) }
                        }) {
                            Text(if (isArabic) "فتح في المتصفح" else "Open")
                        }
                    }
                } else {
                    Text(if (isArabic) "متوقف" else "Stopped")
                }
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
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SelectionContainer {
                            Text(
                                if (isArabic) "رمز الاقتران: $pin" else "Pairing PIN: $pin",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(pin))
                            onNotify(if (isArabic) "تم نسخ رمز PIN" else "PIN copied")
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(Modifier.padding(horizontal = 2.dp))
                            Text(if (isArabic) "نسخ PIN" else "Copy")
                        }
                    }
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
    onReplayOnboarding: () -> Unit,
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
                    OutlinedButton(onClick = onReplayOnboarding, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isArabic) "عرض شاشات التعريف بالتطبيق" else "Show App Intro Tour")
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingScreen(
    isArabic: Boolean,
    onToggleLanguage: () -> Unit,
    onFinish: () -> Unit
) {
    val pages = remember(isArabic) {
        if (isArabic) {
            listOf(
                Triple(
                    Icons.Default.Campaign,
                    "مرحباً بك في PAW",
                    "منصتك الشخصية لإدارة وإرسال حملات SMS الحقيقية مباشرة من شريحة هاتفك، بخصوصية كاملة ودون أي اشتراكات أو خوادم خارجية."
                ),
                Triple(
                    Icons.Default.GroupAdd,
                    "مجموعات متعددة وتخصيص احترافي",
                    "أضف كل رقم إلى أكثر من مجموعة دون تكرار، استورد ملفات CSV وTXT، وأرسل رسائل مخصصة بالاسم والحقول الإضافية مثل الفواتير."
                ),
                Triple(
                    Icons.Default.Wifi,
                    "لوحة تحكم ويب متصلة محلياً",
                    "تحكم بحملاتك من الكمبيوتر أو الجوال عبر شبكة Wi-Fi أو USB مع حماية برمز PIN، ونسخ سريع للرابط والرمز بضغطة واحدة."
                ),
                Triple(
                    Icons.Default.VerifiedUser,
                    "أمان وتأكيد قبل كل إرسال",
                    "لا تُرسل أي حملة دون موافقتك، مع دعم الشريحتين (Dual SIM) وتقارير التسليم الفورية. ابدأ الآن بتفعيل الأذونات المطلوبة."
                )
            )
        } else {
            listOf(
                Triple(
                    Icons.Default.Campaign,
                    "Welcome to PAW",
                    "Your personal SMS campaign system sending real messages through your device SIM with complete local privacy and zero subscriptions."
                ),
                Triple(
                    Icons.Default.GroupAdd,
                    "Multi-Groups & Personalization",
                    "Assign any number to multiple groups without duplication, import CSV/TXT files, and personalize messages with {name} and custom fields."
                ),
                Triple(
                    Icons.Default.Wifi,
                    "Connected Local Web Dashboard",
                    "Manage campaigns from desktop or mobile over trusted Wi-Fi or USB with PIN pairing and instant one-tap copy controls."
                ),
                Triple(
                    Icons.Default.VerifiedUser,
                    "Safe & Transparent Delivery",
                    "Every campaign requires explicit confirmation before sending, with Dual-SIM support and live delivery tracking. Tap Start Now to grant permissions."
                )
            )
        }
    }

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onFinish) {
                    Text(
                        if (isArabic) "تخطي" else "Skip",
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(onClick = onToggleLanguage) {
                    Text(if (isArabic) "EN" else "AR")
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { pageIndex ->
                val (icon, title, desc) = pages[pageIndex]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(pages.size) { idx ->
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (active) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                        )
                    }
                }

                val isLast = pagerState.currentPage == pages.lastIndex
                Button(
                    onClick = {
                        if (isLast) {
                            onFinish()
                        } else {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Text(
                        text = if (isLast) (if (isArabic) "ابدأ الآن" else "Start Now")
                        else (if (isArabic) "التالي" else "Next"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
