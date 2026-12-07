package com.paw.sms.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.os.Bundle
import java.net.URLEncoder
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SimCard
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
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var showMultiContactPicker by remember { mutableStateOf(false) }
    var deviceContacts by remember { mutableStateOf<List<DeviceContact>>(emptyList()) }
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Campaign,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                if (isArabic) "PAW SMS" else "PAW SMS",
                                fontWeight = FontWeight.ExtraBold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                if (isArabic) "نظام حملات الرسائل الشخصي" else "Personal SMS Campaign System",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            if (darkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Theme"
                        )
                    }
                    Surface(
                        onClick = onToggleLanguage,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            if (isArabic) "EN" else "AR",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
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
                .padding(horizontal = 16.dp, vertical = 12.dp)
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
                    onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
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
                    onPickContact = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                            PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            scope.launch {
                                deviceContacts = viewModel.loadDeviceContacts()
                                showMultiContactPicker = true
                            }
                        } else {
                            permissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                        }
                    },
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
                    onRequestPermissions = requestAllPermissions
                )
            }
        }
    }

    if (showMultiContactPicker) {
        MultiContactPickerDialog(
            isArabic = isArabic,
            contacts = deviceContacts,
            groups = groups,
            initialGroup = activeContactGroup,
            onDismiss = { showMultiContactPicker = false },
            onConfirm = { selected, targetGroups ->
                viewModel.addRecipientsBatch(selected, targetGroups)
                showMultiContactPicker = false
            }
        )
    }
}

@Composable
private fun MultiContactPickerDialog(
    isArabic: Boolean,
    contacts: List<DeviceContact>,
    groups: List<String>,
    initialGroup: String,
    onDismiss: () -> Unit,
    onConfirm: (List<DeviceContact>, List<String>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedPhones by remember { mutableStateOf(setOf<String>()) }
    var selectedGroup by remember { mutableStateOf(initialGroup.ifBlank { "Default" }) }

    val filtered = remember(contacts, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) contacts
        else contacts.filter {
            it.name.lowercase().contains(q) || it.phone.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isArabic) "اختيار جهات اتصال متعددة (${selectedPhones.size})"
                else "Select Multiple Contacts (${selectedPhones.size})",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(if (isArabic) "بحث بالاسم أو الرقم..." else "Search name or phone...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    if (isArabic) "إضافة إلى المجموعة:" else "Add to group:",
                    style = MaterialTheme.typography.labelSmall
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    groups.forEach { g ->
                        FilterChip(
                            selected = selectedGroup == g,
                            onClick = { selectedGroup = g },
                            label = { Text(g) }
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = {
                        selectedPhones = selectedPhones + filtered.map { it.phone }
                    }) {
                        Text(if (isArabic) "تحديد الكل (${filtered.size})" else "Select All (${filtered.size})")
                    }
                    TextButton(onClick = { selectedPhones = emptySet() }) {
                        Text(if (isArabic) "إلغاء التحديد" else "Clear")
                    }
                }
                if (filtered.isEmpty()) {
                    Text(
                        if (isArabic) "لا توجد جهات اتصال مطابقة" else "No matching contacts",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filtered, key = { it.phone }) { contact ->
                            val checked = contact.phone in selectedPhones
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedPhones = if (isChecked) selectedPhones + contact.phone
                                        else selectedPhones - contact.phone
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        contact.name.ifBlank { contact.phone },
                                        fontWeight = FontWeight.Medium,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        contact.phone,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedPhones.isNotEmpty(),
                onClick = {
                    val chosen = contacts.filter { it.phone in selectedPhones }
                    onConfirm(chosen, listOf(selectedGroup))
                }
            ) {
                Text(if (isArabic) "إضافة (${selectedPhones.size})" else "Add (${selectedPhones.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isArabic) "إلغاء" else "Cancel")
            }
        }
    )
}

@Composable
private fun StatMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    OutlinedCard(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusBadge(status: CampaignStatus) {
    val (bg, fg) = when (status) {
        CampaignStatus.COMPLETED -> Color(0xFFDCFCE7) to Color(0xFF15803D)
        CampaignStatus.RUNNING, CampaignStatus.QUEUED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        CampaignStatus.PAUSED, CampaignStatus.READY -> Color(0xFFFEF3C7) to Color(0xFFB45309)
        CampaignStatus.FAILED, CampaignStatus.CANCELLED, CampaignStatus.COMPLETED_WITH_ERRORS -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = CircleShape, color = bg) {
        Text(
            status.name,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg
        )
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
    onNotify: (String) -> Unit,
    onShareCsvReport: (Campaign) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var overrideRecipients by remember { mutableStateOf<List<Recipient>?>(null) }
    var overrideTitle by remember { mutableStateOf("") }
    var showWhatsAppDialog by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val campScope = rememberCoroutineScope()
    var confirmTarget by remember { mutableStateOf<Campaign?>(null) }
    var detailTarget by remember { mutableStateOf<Campaign?>(null) }
    var detailRecipients by remember { mutableStateOf<List<Recipient>>(emptyList()) }

    LaunchedEffect(detailTarget) {
        val c = detailTarget
        detailRecipients = if (c != null) onLoadCampaignRecipients(c.id) else emptyList()
    }

    val totalSent = remember(campaigns) { campaigns.sumOf { it.sentCount } }
    val totalDelivered = remember(campaigns) { campaigns.sumOf { it.deliveredCount } }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatMiniCard(if (isArabic) "الحملات" else "Campaigns", campaigns.size.toString(), Modifier.weight(1f))
        StatMiniCard(if (isArabic) "المُرسل" else "Sent", totalSent.toString(), Modifier.weight(1f))
        StatMiniCard(if (isArabic) "المُسلّم" else "Delivered", totalDelivered.toString(), Modifier.weight(1f))
    }
    Spacer(Modifier.height(12.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = { overrideRecipients = null; overrideTitle = ""; showCreateDialog = true },
            enabled = recipients.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(if (isArabic) "+ حملة SMS (${recipients.size})" else "+ SMS (${recipients.size})")
        }
        OutlinedButton(
            onClick = { showWhatsAppDialog = true },
            enabled = recipients.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(if (isArabic) "واتساب (${recipients.size})" else "WhatsApp (${recipients.size})")
        }
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = onImportBundle,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (isArabic) "استيراد ملف حملة (.paw.json)" else "Import Campaign Bundle (.paw.json)")
    }
    Spacer(Modifier.height(14.dp))

    if (campaigns.isEmpty()) {
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Campaign,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    if (isArabic) "لا توجد حملات بعد" else "No Campaigns Yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (isArabic) "أضف مستلمين من تبويب المستلمون ثم أنشئ حملتك الأولى، أو أرسل حملة من لوحة الويب."
                    else "Add recipients in the Recipients tab and create your first campaign, or submit one from the web dashboard.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(campaigns, key = { it.id }) { c ->
                val processed = (c.totalRecipients - c.pendingCount).coerceAtLeast(0)
                val progress = if (c.totalRecipients > 0) processed.toFloat() / c.totalRecipients else 0f
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                c.name,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            StatusBadge(c.status)
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(CircleShape)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (isArabic)
                                "الإجمالي: ${c.totalRecipients}  •  مُرسل: ${c.sentCount}  •  مُسلّم: ${c.deliveredCount}  •  فشل: ${c.failedCount}"
                            else
                                "Total: ${c.totalRecipients}  •  Sent: ${c.sentCount}  •  Delivered: ${c.deliveredCount}  •  Failed: ${c.failedCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SelectionContainer(Modifier.weight(1f)) {
                                    Text(
                                        c.messageTemplate,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 3
                                    )
                                }
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString(c.messageTemplate))
                                    onNotify(if (isArabic) "تم نسخ نص الرسالة" else "Message copied")
                                }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy message", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (c.unknownCount > 0) {
                            Text(
                                if (isArabic) "غير مؤكد: ${c.unknownCount}" else "Unknown: ${c.unknownCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        c.lastError?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (c.status == CampaignStatus.READY || c.status == CampaignStatus.DRAFT) {
                                Button(onClick = { confirmTarget = c }, shape = RoundedCornerShape(10.dp)) {
                                    Text(if (isArabic) "تأكيد وإرسال" else "Confirm & Send")
                                }
                            }
                            if (c.status == CampaignStatus.RUNNING || c.status == CampaignStatus.QUEUED) {
                                OutlinedButton(onClick = { onPause(c.id) }, shape = RoundedCornerShape(10.dp)) {
                                    Text(if (isArabic) "إيقاف مؤقت" else "Pause")
                                }
                            }
                            if (c.status == CampaignStatus.PAUSED) {
                                Button(onClick = { onResume(c.id) }, shape = RoundedCornerShape(10.dp)) {
                                    Text(if (isArabic) "استئناف" else "Resume")
                                }
                            }
                            if (c.status.isActive || c.status == CampaignStatus.READY) {
                                TextButton(onClick = { onCancel(c.id) }) {
                                    Text(if (isArabic) "إلغاء" else "Cancel", color = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (c.failedCount > 0 && c.status.isTerminal) {
                                OutlinedButton(onClick = { onRetry(c.id) }, shape = RoundedCornerShape(10.dp)) {
                                    Text(if (isArabic) "إعادة الفاشل" else "Retry Failed")
                                }
                            }
                            OutlinedButton(onClick = { detailTarget = c }, shape = RoundedCornerShape(10.dp)) {
                                Text(if (isArabic) "التفاصيل" else "Details")
                            }
                            OutlinedButton(
                                onClick = {
                                    campScope.launch {
                                        val recs = onLoadCampaignRecipients(c.id)
                                        overrideRecipients = recs
                                        overrideTitle = c.name
                                        showCreateDialog = true
                                    }
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(if (isArabic) "رسالة جديدة لنفس الحملة" else "New Msg")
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
        val baseRecipients = overrideRecipients ?: recipients
        var name by remember(overrideTitle) { mutableStateOf(overrideTitle) }
        var body by remember { mutableStateOf("") }
        var batchSizeText by remember { mutableStateOf("5") }
        var delayMsState by remember { mutableStateOf(500L) }
        val groupOptions = remember(groups, overrideRecipients) {
            if (overrideRecipients != null) listOf("ALL") else listOf("ALL") + groups
        }
        var selectedGroup by remember { mutableStateOf("ALL") }

        val targetRecipients = remember(baseRecipients, selectedGroup, overrideRecipients) {
            if (overrideRecipients != null || selectedGroup == "ALL") baseRecipients
            else baseRecipients.filter { selectedGroup in it.effectiveGroups() }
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
            title = { Text(if (isArabic) "إنشاء حملة لمجموعة" else "Create Group Campaign", fontWeight = FontWeight.Bold) },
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

                    Text(
                        if (isArabic) "سرعة الإرسال (يرسل الدفعة مباشرة ثم ينتظر):"
                        else "Send Speed (dispatches batch, then waits):",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val presets = listOf(
                            0L to (if (isArabic) "فوري (0ms)" else "Instant (0ms)"),
                            500L to (if (isArabic) "سريع (0.5ث)" else "Fast (0.5s)"),
                            1500L to (if (isArabic) "متوازن (1.5ث)" else "Balanced (1.5s)"),
                            3000L to (if (isArabic) "آمن (3ث)" else "Safe (3s)")
                        )
                        presets.forEach { (ms, label) ->
                            FilterChip(
                                selected = delayMsState == ms,
                                onClick = { delayMsState = ms },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = batchSizeText,
                            onValueChange = { batchSizeText = it.filter { ch -> ch.isDigit() } },
                            label = { Text(if (isArabic) "حجم الدفعة" else "Batch Size") },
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
                        val batch = (batchSizeText.toIntOrNull() ?: 5).coerceIn(1, 50)
                        onCreateQuick(name, body, targetRecipients, batch, delayMsState)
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
            title = { Text(if (isArabic) "تأكيد إرسال SMS" else "Confirm SMS Sending", fontWeight = FontWeight.Bold) },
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
            title = { Text(camp.name, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(detailRecipients, key = { it.id }) { r ->
                        OutlinedCard(shape = RoundedCornerShape(10.dp)) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Text(
                                    "${r.name.ifBlank { r.normalizedPhone }} — ${r.status.name}",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "${r.normalizedPhone} (${r.partsSent}/${r.partCount} sent, ${r.partsDelivered}/${r.partCount} delivered)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                r.errorMessage?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onShareCsvReport(camp) }) {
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

    if (showWhatsAppDialog) {
        WhatsAppGuidedDialog(
            isArabic = isArabic,
            recipients = recipients,
            groups = groups,
            templates = templates,
            onDismiss = { showWhatsAppDialog = false }
        )
    }
}

@Composable
private fun WhatsAppGuidedDialog(
    isArabic: Boolean,
    recipients: List<Recipient>,
    groups: List<String>,
    templates: List<Template>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val groupOptions = remember(groups) { listOf("ALL") + groups }
    var selectedGroup by remember { mutableStateOf("ALL") }
    var messageTemplate by remember { mutableStateOf("") }
    var inQueueMode by remember { mutableStateOf(false) }
    var currentIndex by remember { mutableIntStateOf(0) }

    val targetRecipients = remember(recipients, selectedGroup) {
        val list = if (selectedGroup == "ALL") recipients
        else recipients.filter { selectedGroup in it.effectiveGroups() }
        list.filter { (it.normalizedPhone.ifBlank { it.rawPhone }).isNotBlank() }
    }
    val customKeys = remember(targetRecipients) {
        targetRecipients.flatMap { it.customFields.keys }.distinct().take(8)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isArabic) "إرسال عبر واتساب للمجموعات" else "WhatsApp Group Sender",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (!inQueueMode) {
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
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            templates.forEach { tpl ->
                                SuggestionChip(
                                    onClick = { messageTemplate = tpl.body },
                                    label = { Text(tpl.name) }
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("name", "phone").plus(customKeys).forEach { key ->
                            SuggestionChip(
                                onClick = { messageTemplate = "$messageTemplate{$key}" },
                                label = { Text("{$key}") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = messageTemplate,
                        onValueChange = { messageTemplate = it },
                        label = { Text(if (isArabic) "رسالة واتساب المخصصة" else "WhatsApp Message") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        if (isArabic)
                            "سيفتح التطبيق محادثة كل شخص بالترتيب مع تجهيز رسالته المخصصة؛ اضغط إرسال في واتساب ثم انتقل للتالي."
                        else
                            "Opens each chat sequentially with the personalized message ready; tap Send in WhatsApp then Next.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val done = currentIndex >= targetRecipients.size
                if (done) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        Text(
                            if (isArabic) "تمت معالجة جميع الأرقام (${targetRecipients.size})!"
                            else "Finished all ${targetRecipients.size} contacts!",
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    val rec = targetRecipients[currentIndex]
                    val rendered = MessagePersonalizer.personalize(
                        messageTemplate,
                        rec.name,
                        rec.normalizedPhone.ifBlank { rec.rawPhone },
                        rec.customFields
                    )
                    val progress = (currentIndex + 1).toFloat() / targetRecipients.size.coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                        )
                        Text(
                            "${currentIndex + 1} / ${targetRecipients.size}  •  ${rec.name.ifBlank { rec.normalizedPhone }}",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            rec.normalizedPhone.ifBlank { rec.rawPhone },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                rendered,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Button(
                            onClick = {
                                val digits = (rec.normalizedPhone.ifBlank { rec.rawPhone }).filter { it.isDigit() }
                                val encoded = URLEncoder.encode(rendered, "UTF-8")
                                val uri = Uri.parse("https://wa.me/$digits?text=$encoded")
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isArabic) "فتح في واتساب لإرسال الرسالة" else "Open in WhatsApp")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!inQueueMode) {
                Button(
                    enabled = messageTemplate.isNotBlank() && targetRecipients.isNotEmpty(),
                    onClick = {
                        currentIndex = 0
                        inQueueMode = true
                    }
                ) {
                    Text(if (isArabic) "بدء (${targetRecipients.size})" else "Start (${targetRecipients.size})")
                }
            } else if (currentIndex < targetRecipients.size) {
                Button(onClick = { currentIndex++ }) {
                    Text(if (isArabic) "التالي" else "Next")
                }
            } else {
                Button(onClick = onDismiss) {
                    Text(if (isArabic) "إنهاء" else "Done")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isArabic) "إغلاق" else "Close")
            }
        }
    )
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

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { editingRecipient = null; showAddEditDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) { Text(if (isArabic) "+ إضافة مستلم" else "+ Add Recipient") }
            OutlinedButton(
                onClick = { showGroupsDialog = true },
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isArabic) "المجموعات" else "Groups")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPickContact, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                Text(if (isArabic) "جهات الاتصال ($activeGroup)" else "Contacts ($activeGroup)")
            }
            OutlinedButton(onClick = onImportFile, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                Text(if (isArabic) "استيراد CSV / TXT" else "Import CSV / TXT")
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(if (isArabic) "بحث بالاسم أو الرقم..." else "Search by name or phone...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear")
                    }
                }
            },
            shape = RoundedCornerShape(24.dp),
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
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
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
                        Button(onClick = { showBulkAssignDialog = true }, shape = RoundedCornerShape(10.dp)) {
                            Text(if (isArabic) "تعيين لمجموعة" else "Assign Group")
                        }
                        TextButton(onClick = { selectedIds = emptySet() }) {
                            Text(if (isArabic) "إلغاء" else "Clear")
                        }
                    }
                }
            }
        }

        if (filteredRecipients.isEmpty()) {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Contacts, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                    Text(
                        if (isArabic) "لا يوجد مستلمون مطابقون" else "No matching recipients",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filteredRecipients, key = { it.id }) { r ->
                    val isSelected = r.id in selectedIds
                    val initial = (r.name.trim().firstOrNull() ?: r.normalizedPhone.lastOrNull() ?: '#').uppercase()
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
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
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    initial,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.name.ifBlank { r.normalizedPhone }, fontWeight = FontWeight.SemiBold)
                                Text(
                                    r.normalizedPhone.ifBlank { r.rawPhone },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                    else (if (isArabic) "تعديل المستلم" else "Edit Recipient"),
                    fontWeight = FontWeight.Bold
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
            title = { Text(if (isArabic) "إدارة المجموعات" else "Manage Groups", fontWeight = FontWeight.Bold) },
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
                        FilterChip(
                            selected = targetGroup == g,
                            onClick = { targetGroup = g },
                            label = { Text(g) }
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        onAssignToGroup(selectedIds, targetGroup, false)
                        selectedIds = emptySet()
                        showBulkAssignDialog = false
                    }) { Text(if (isArabic) "إزالة" else "Remove") }
                    Button(onClick = {
                        onAssignToGroup(selectedIds, targetGroup, true)
                        selectedIds = emptySet()
                        showBulkAssignDialog = false
                    }) { Text(if (isArabic) "إضافة" else "Add") }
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
    val campScope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isArabic) "الجسر المحلي" else "Local Bridge",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (uiState.isRunning) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (uiState.isRunning) Color(0xFF16A34A) else Color(0xFF94A3B8))
                            )
                            Text(
                                if (uiState.isRunning) (if (isArabic) "نشط" else "Active")
                                else (if (isArabic) "متوقف" else "Stopped"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (uiState.isRunning) Color(0xFF15803D) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    if (uiState.isWifiConnected)
                        (if (isArabic) "شبكة Wi-Fi متصلة وجاهزة للربط المحلي" else "Wi-Fi connected and ready for local pairing")
                    else
                        (if (isArabic) "غير متصل بـ Wi-Fi (متاح عبر USB ADB 127.0.0.1)" else "No Wi-Fi (USB ADB 127.0.0.1 mode)"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (uiState.isRunning) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Text(
                                uiState.bridgeUrl,
                                modifier = Modifier.padding(12.dp),
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(uiState.bridgeUrl))
                                onNotify(if (isArabic) "تم نسخ الرابط" else "URL copied")
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isArabic) "نسخ الرابط" else "Copy URL")
                        }
                        OutlinedButton(
                            onClick = { runCatching { uriHandler.openUri(uiState.bridgeUrl) } },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isArabic) "فتح في المتصفح" else "Open Browser")
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!uiState.isRunning) {
                        Button(onClick = onStart, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                            Text(if (isArabic) "تشغيل الجسر" else "Start Bridge")
                        }
                    } else {
                        OutlinedButton(onClick = onStop, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                            Text(if (isArabic) "إيقاف الجسر" else "Stop Bridge")
                        }
                    }
                    Button(
                        onClick = onGeneratePin,
                        enabled = uiState.isRunning,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isArabic) "توليد رمز PIN" else "Generate PIN")
                    }
                }

                uiState.pairingPin?.let { pin ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    if (isArabic) "رمز الاقتران (5 دقائق)" else "Pairing PIN (5 min)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                SelectionContainer {
                                    Text(
                                        pin.toCharArray().joinToString(" "),
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    clipboard.setText(AnnotatedString(pin))
                                    onNotify(if (isArabic) "تم نسخ رمز PIN" else "PIN copied")
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isArabic) "نسخ" else "Copy")
                            }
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
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                        TextButton(onClick = onRevoke) {
                            Text(if (isArabic) "إلغاء الاقتران" else "Revoke", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (isArabic) "طرق الاتصال الآمنة" else "Secure Connection Options",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    if (isArabic)
                        "1. عبر Wi-Fi: افتح الرابط ${uiState.bridgeUrl} في متصفح الكمبيوتر أو الجوال.\n" +
                            "2. عبر كابل USB: نفّذ adb forward tcp:8765 tcp:8765 واتصل بـ http://127.0.0.1:8765.\n" +
                            "3. بدون شبكة: صدّر ملف .paw.json من الويب واستورده في تبويب الحملات."
                    else
                        "1. Wi-Fi: Open ${uiState.bridgeUrl} in your desktop or mobile browser.\n" +
                            "2. USB ADB: Run 'adb forward tcp:8765 tcp:8765' and connect to http://127.0.0.1:8765.\n" +
                            "3. Offline: Export .paw.json from web and import it in Campaigns.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
            val ctx = LocalContext.current
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRequestPermissions,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isArabic) "طلب أذونات SMS و SIM وجهات الاتصال" else "Grant SMS, SIM & Contacts Permissions")
                }
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (isArabic) "تفعيل الإرسال الكثيف دون إشعار متكرر"
                            else "Allow Bulk SMS Without Repeated Prompts",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            if (isArabic)
                                "إذا ظهر إشعار (Sending a large number of SMS)، افتح إعدادات التطبيق واختر: الأذونات / الوصول الخاص ← خدمات SMS المميزة ← السماح دائماً."
                            else
                                "If Android prompts about sending many SMS, open App Settings → Special access / Permissions → Premium SMS → Always allow.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                val opened = runCatching {
                                    ctx.startActivity(Intent("android.settings.PREMIUM_SMS_ACCESS"))
                                }.isSuccess
                                if (!opened) {
                                    runCatching {
                                        val appIntent = Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", ctx.packageName, null)
                                        )
                                        ctx.startActivity(appIntent)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isArabic) "فتح إعدادات صلاحيات SMS الآن" else "Open SMS App Settings Now")
                        }
                    }
                }
            }
        }
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.SimCard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(if (isArabic) "اختيار شريحة SIM" else "Select SIM Card", fontWeight = FontWeight.Bold)
                    }
                    if (uiState.sims.isEmpty()) {
                        Text(
                            if (isArabic) "لم يتم العثور على شرائح نشطة أو الإذن مفقود" else "No active SIMs found or permission missing",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.sims.forEach { sim ->
                            val selected = uiState.selectedSimId == sim.subscriptionId
                            Surface(
                                onClick = { onSelectSim(sim.subscriptionId) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(sim.displayName, fontWeight = FontWeight.SemiBold)
                                        Text(sim.carrierName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (selected) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    OutlinedButton(
                        onClick = onReplayOnboarding,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isArabic) "عرض شاشات التعريف بالتطبيق" else "Show App Intro Tour")
                    }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(
                    "PAW SMS v1.4.2 • Open Source & Local-First",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
        ) {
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
                    Surface(
                        onClick = onToggleLanguage,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            if (isArabic) "EN" else "AR",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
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
                                .size(120.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(58.dp)
                            )
                        }
                        Spacer(Modifier.height(30.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 24.sp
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
                                    .width(if (active) 28.dp else 8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                            )
                        }
                    }

                    val isLast = pagerState.currentPage == pages.lastIndex
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (pagerState.currentPage > 0) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                            ) {
                                Text(if (isArabic) "السابق" else "Back", fontWeight = FontWeight.Bold)
                            }
                        }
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
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(2f)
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
    }
}
