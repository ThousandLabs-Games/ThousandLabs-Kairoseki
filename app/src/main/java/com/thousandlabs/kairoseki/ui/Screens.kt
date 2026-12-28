package com.thousandlabs.kairoseki.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.net.VpnService
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thousandlabs.kairoseki.BuildConfig
import com.thousandlabs.kairoseki.data.AppEntry
import com.thousandlabs.kairoseki.data.Backup
import com.thousandlabs.kairoseki.data.Apps
import com.thousandlabs.kairoseki.data.Blocklists
import com.thousandlabs.kairoseki.data.Filter
import com.thousandlabs.kairoseki.data.LogEntry
import com.thousandlabs.kairoseki.data.Prefs
import com.thousandlabs.kairoseki.data.QueryLog
import com.thousandlabs.kairoseki.data.Upstream
import com.thousandlabs.kairoseki.data.normalizeDoh
import com.thousandlabs.kairoseki.data.normalizeDomain
import com.thousandlabs.kairoseki.update.Updater
import com.thousandlabs.kairoseki.vpn.FilterVpnService
import com.thousandlabs.kairoseki.vpn.Resolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val REPO_URL = "https://github.com/ThousandLabs-Games/ThousandLabs-Kairoseki"
const val SITE_URL = "https://thousandlabs.github.io"

private enum class Tab(val label: String) { HOME("Accueil"), LOG("Journal"), FILTERS("Filtres"), SETTINGS("Réglages") }

@Composable
fun MainRoot(activity: ComponentActivity, resumeTick: Int) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var showApps by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }

    if (showApps) {
        BackHandler { showApps = false }
        ExcludedAppsScreen(activity) { showApps = false }
        return
    }
    if (showGuide) {
        BackHandler { showGuide = false }
        GuideScreen { showGuide = false }
        return
    }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Card) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.HOME -> Icons.Outlined.Shield
                                    Tab.LOG -> Icons.Outlined.History
                                    Tab.FILTERS -> Icons.Outlined.FilterAlt
                                    Tab.SETTINGS -> Icons.Outlined.Settings
                                },
                                contentDescription = null,
                            )
                        },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent,
                            selectedTextColor = Accent,
                            indicatorColor = Card2,
                            unselectedIconColor = TextDim,
                            unselectedTextColor = TextDim,
                        ),
                    )
                }
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when (tab) {
                Tab.HOME -> HomeScreen(activity, resumeTick, onGuide = { showGuide = true })
                Tab.LOG -> LogScreen(activity)
                Tab.FILTERS -> FiltersScreen(activity, onApps = { showApps = true })
                Tab.SETTINGS -> SettingsScreen(activity, onGuide = { showGuide = true })
            }
        }
    }
}

// ---------------------------------------------------------------- Accueil

@Composable
private fun HomeScreen(activity: ComponentActivity, resumeTick: Int, onGuide: () -> Unit) {
    val running by FilterVpnService.running.collectAsState()
    val stats by QueryLog.stats.collectAsState()
    val listState by Blocklists.update.collectAsState()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) FilterVpnService.start(activity)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun enable() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        val intent = VpnService.prepare(activity)
        if (intent != null) launcher.launch(intent) else FilterVpnService.start(activity)
    }

    // vérifications refaites à chaque retour dans l'appli
    val batteryOk = remember(resumeTick) {
        activity.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(activity.packageName) == true
    }
    val privateDns = remember(resumeTick, running) { strictPrivateDns(activity) }
    val hasLists = remember(resumeTick, listState) { Blocklists.hasAnyList(activity) }
    val domainCount = remember(resumeTick, listState, running) { Filter.domainCount }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Kairoseki", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextMain)

        // gros interrupteur
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val ring = if (running) Ok else TextDim
            Box(
                Modifier.size(150.dp).clip(CircleShape)
                    .background(if (running) Ok.copy(alpha = 0.12f) else Card2)
                    .border(3.dp, ring, CircleShape)
                    .clickable { if (running) FilterVpnService.stop(activity) else enable() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = ring, modifier = Modifier.size(64.dp))
            }
            Text(
                if (running) "Protection active" else "Protection désactivée",
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                color = if (running) Ok else TextMain,
            )
            Text(
                if (running) "Touchez le bouclier pour désactiver."
                else "Touchez le bouclier pour bloquer publicités, pistage et sites dangereux.",
                color = TextDim, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
        }

        if (running) PauseCard()

        SectionCard("Aujourd'hui", Icons.Outlined.Insights) {
            val pct = if (stats.total > 0) (stats.blocked * 100 / stats.total) else 0
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatBox("Requêtes", fmt(stats.total), TextMain, Modifier.weight(1f))
                StatBox("Bloquées", fmt(stats.blocked), Danger, Modifier.weight(1f))
                StatBox("Part bloquée", "$pct %", Accent, Modifier.weight(1f))
            }
            Text("Depuis l'installation : ${fmt(stats.allTimeBlocked)} requêtes bloquées.", color = TextDim, fontSize = 13.sp)
            Text("Domaines dans vos listes : ${fmt(domainCount.toLong())}.", color = TextDim, fontSize = 13.sp)
            val topDomains = remember(stats.blocked / 10) { QueryLog.topBlockedDomains(5) }
            val topApps = remember(stats.blocked / 10) { QueryLog.topBlockedApps(3) }
            if (topDomains.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Les plus bloqués", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                topDomains.forEach { (d, n) -> TopRow(d, n) }
            }
            if (topApps.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Applis qui en demandent le plus", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                topApps.forEach { (a, n) -> TopRow(a, n) }
            }
        }

        SectionCard("Vérifications", Icons.Outlined.CheckCircle) {
            if (hasLists) {
                StatusLine(true, "Listes de blocage installées.")
            } else {
                StatusLine(false, "Listes de blocage pas encore téléchargées.")
                UpdateListsButton(activity)
            }
            if (privateDns != null) {
                StatusLine(false, "Le DNS privé d'Android est réglé sur « $privateDns » : il passe avant Kairoseki.")
                Text("Mettez-le sur « Désactivé » ou « Automatique » (Paramètres › Connexions › DNS privé).", color = TextDim, fontSize = 13.sp)
                OutlinedButton(onClick = { openSettings(activity, Settings.ACTION_WIRELESS_SETTINGS) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Ouvrir les réglages réseau")
                }
            } else {
                StatusLine(true, "Aucun DNS privé ne contourne Kairoseki.")
            }
            if (batteryOk) {
                StatusLine(true, "Kairoseki peut rester actif en arrière-plan.")
            } else {
                StatusLine(false, "Android peut couper Kairoseki pour économiser la batterie.")
                OutlinedButton(onClick = { askBattery(activity) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.BatteryChargingFull, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Autoriser en arrière-plan")
                }
            }
            Text(
                "Pour que la protection se rallume toute seule, activez « VPN permanent » pour Kairoseki.",
                color = TextDim, fontSize = 13.sp,
            )
            OutlinedButton(onClick = { openSettings(activity, Settings.ACTION_VPN_SETTINGS) }, modifier = Modifier.fillMaxWidth()) {
                Text("Ouvrir les réglages VPN")
            }
            TextButton(onClick = onGuide) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Comment faire ?")
            }
        }
        UpdateBanner(activity)
    }
}

@Composable
private fun TopRow(label: String, count: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(fmt(count.toLong()), color = Danger, fontSize = 13.sp)
    }
}

/** Pause courte du filtrage, quand un site ou une appli bloque à cause de Kairoseki. */
@Composable
private fun PauseCard() {
    var until by remember { mutableStateOf(Prefs.pauseUntil) }
    val now by produceState(System.currentTimeMillis(), until) {
        while (true) { value = System.currentTimeMillis(); delay(10_000) }
    }
    fun set(ms: Long) {
        until = ms; Prefs.pauseUntil = ms
        Filter.reloadUserRules(); Resolver.clearCache()
    }
    val paused = until > now
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (paused) {
            val min = ((until - now) / 60_000 + 1)
            Text("Filtrage en pause encore $min min : les publicités passent.", color = Warn, fontSize = 14.sp)
            Button(onClick = { set(0L) }, modifier = Modifier.fillMaxWidth()) { Text("Reprendre le blocage") }
        } else {
            Text("Un site ne marche pas ? Mettez le filtrage en pause un instant.", color = TextDim, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { set(System.currentTimeMillis() + 5 * 60_000L) }, modifier = Modifier.weight(1f)) { Text("Pause 5 min") }
                OutlinedButton(onClick = { set(System.currentTimeMillis() + 60 * 60_000L) }, modifier = Modifier.weight(1f)) { Text("Pause 1 h") }
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        Text(label, fontSize = 12.sp, color = TextDim)
    }
}

/** Nom du DNS privé « strict » réglé dans Android, s'il y en a un. */
@SuppressLint("MissingPermission")
private fun strictPrivateDns(activity: Activity): String? = runCatching {
    val cm = activity.getSystemService(ConnectivityManager::class.java) ?: return null
    @Suppress("DEPRECATION")
    cm.allNetworks.firstNotNullOfOrNull { cm.getLinkProperties(it)?.privateDnsServerName }
}.getOrNull()

private fun askBattery(activity: Activity) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${activity.packageName}"))
    if (runCatching { activity.startActivity(direct) }.isFailure) {
        openSettings(activity, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }
}

private fun openSettings(activity: Activity, action: String) {
    if (runCatching { activity.startActivity(Intent(action)) }.isFailure) {
        runCatching { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
}

@Composable
private fun UpdateBanner(activity: ComponentActivity) {
    val update by Updater.state.collectAsState()
    val dismissed by Updater.bannerDismissed.collectAsState()
    val avail = update as? Updater.State.Available ?: return
    if (dismissed) return
    SectionCard("Mise à jour ${avail.versionName} disponible", Icons.Outlined.SystemUpdate) {
        if (avail.notes.isNotBlank()) Text(avail.notes, color = TextDim, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (!Updater.canInstall(activity)) {
                    runCatching { activity.startActivity(Updater.installPermissionIntent(activity)) }
                } else Updater.downloadAndInstall(activity)
            }) { Text("Installer") }
            TextButton(onClick = { Updater.dismissBanner() }) { Text("Plus tard") }
        }
    }
}

// ---------------------------------------------------------------- Journal

private enum class LogFilter(val label: String) { ALL("Tout"), BLOCKED("Bloqués"), ALLOWED("Autorisés") }

@Composable
private fun LogScreen(activity: ComponentActivity) {
    val version by QueryLog.version.collectAsState()
    var filter by rememberSaveable { mutableStateOf(LogFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<LogEntry?>(null) }
    var rulesTick by remember { mutableIntStateOf(0) }
    val entries = remember(version, filter, query) {
        QueryLog.entries().filter {
            (filter == LogFilter.ALL || (filter == LogFilter.BLOCKED) == it.blocked) &&
                (query.isBlank() || it.domain.contains(query.trim(), ignoreCase = true) ||
                    (it.app?.contains(query.trim(), ignoreCase = true) == true))
        }
    }
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.FRANCE) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Journal", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextMain, modifier = Modifier.weight(1f))
            IconButton(onClick = { QueryLog.clear() }) {
                Icon(Icons.Outlined.Delete, contentDescription = "Effacer le journal", tint = TextDim)
            }
        }
        if (!Prefs.logEnabled) {
            Text(
                "Le journal est désactivé dans les réglages. Les compteurs de l'accueil continuent de fonctionner.",
                color = TextDim, modifier = Modifier.padding(16.dp),
            )
            return@Column
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("Domaine ou appli") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LogFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Card2, selectedLabelColor = Accent),
                )
            }
        }
        if (entries.isEmpty()) {
            Text(
                if (FilterVpnService.running.value) "Aucune requête pour le moment. Ouvrez une appli ou un site, puis revenez."
                else "Activez la protection pour voir les requêtes en direct.",
                color = TextDim, modifier = Modifier.padding(16.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(entries) { e ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card)
                        .clickable { selected = e }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (e.blocked) Icons.Outlined.Block else Icons.Outlined.CheckCircle,
                        contentDescription = if (e.blocked) "Bloqué" else "Autorisé",
                        tint = if (e.blocked) Danger else Ok,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.domain, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(e.alias?.let { "alias de $it" }, e.app, e.type, time.format(Date(e.time))).joinToString("  ·  "),
                            color = TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    selected?.let { e ->
        val inAllow = remember(rulesTick, e) { e.domain in Prefs.userAllowed }
        val inBlock = remember(rulesTick, e) { e.domain in Prefs.userBlocked }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(e.domain, fontSize = 17.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (e.blocked) "Bloqué par Kairoseki." else "Autorisé.", color = if (e.blocked) Danger else Ok)
                    if (e.app != null) Text("Demandé par : ${e.app}", color = TextDim)
                    if (e.alias != null) Text("Traceur caché derrière cet alias : ${e.alias}", color = TextDim)
                    Text("Type : ${e.type}", color = TextDim)
                    if (e.blocked) Text("Si un site ou une appli ne fonctionne plus, autorisez ce domaine.", color = TextDim, fontSize = 13.sp)
                }
            },
            confirmButton = {
                if (e.blocked || inBlock) {
                    TextButton(onClick = {
                        setUserRule(e.domain, allow = true); rulesTick++; selected = null
                    }) { Text("Autoriser ce domaine") }
                } else if (!inAllow) {
                    TextButton(onClick = {
                        setUserRule(e.domain, allow = false); rulesTick++; selected = null
                    }) { Text("Bloquer ce domaine") }
                } else {
                    TextButton(onClick = { removeUserRule(e.domain); rulesTick++; selected = null }) { Text("Retirer de vos règles") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    val cb = activity.getSystemService(ClipboardManager::class.java)
                    cb?.setPrimaryClip(ClipData.newPlainText("domaine", e.domain))
                    selected = null
                }) { Text("Copier") }
            },
            containerColor = Card,
        )
    }
}

private fun setUserRule(domain: String, allow: Boolean) {
    if (allow) {
        Prefs.userBlocked = Prefs.userBlocked - domain
        Prefs.userAllowed = Prefs.userAllowed + domain
    } else {
        Prefs.userAllowed = Prefs.userAllowed - domain
        Prefs.userBlocked = Prefs.userBlocked + domain
    }
    Filter.reloadUserRules()
    Resolver.clearCache()
}

private fun removeUserRule(domain: String) {
    Prefs.userAllowed = Prefs.userAllowed - domain
    Prefs.userBlocked = Prefs.userBlocked - domain
    Filter.reloadUserRules()
    Resolver.clearCache()
}

// ---------------------------------------------------------------- Filtres

@Composable
private fun UpdateListsButton(activity: ComponentActivity) {
    val state by Blocklists.update.collectAsState()
    val s = state
    if (s is Blocklists.UpdateState.Running) {
        Text("Téléchargement : ${s.current} (${s.done + 1}/${s.total})…", color = TextDim, fontSize = 13.sp)
        LinearProgressIndicator(progress = { (s.done + 0.5f) / s.total }, modifier = Modifier.fillMaxWidth())
    } else {
        Button(onClick = {
            Thread { Blocklists.updateAll(activity.applicationContext) }.start()
        }, modifier = Modifier.fillMaxWidth()) { Text("Mettre à jour les listes maintenant") }
        if (s is Blocklists.UpdateState.Finished && s.failed.isNotEmpty()) {
            Text(
                "Échec pour : ${s.failed.joinToString()}. L'ancienne version reste utilisée. Vérifiez la connexion.",
                color = Warn, fontSize = 13.sp,
            )
        } else if (s is Blocklists.UpdateState.Finished) {
            StatusLine(true, "Listes à jour.")
        }
    }
}

@Composable
private fun FiltersScreen(activity: ComponentActivity, onApps: () -> Unit) {
    val listState by Blocklists.update.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var auto by remember { mutableStateOf(Prefs.autoUpdateLists) }
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val blocked = remember(tick) { Prefs.userBlocked.sorted() }
    val allowed = remember(tick) { Prefs.userAllowed.sorted() }
    val dateFmt = remember { SimpleDateFormat("d MMM yyyy", Locale.FRANCE) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Filtres", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextMain)

        SectionCard("Listes de blocage", Icons.Outlined.FilterAlt) {
            Blocklists.sources.forEach { src ->
                val on = remember(tick, listState) { Blocklists.isEnabled(src) }
                val count = Prefs.listCount(src.id)
                val time = Prefs.listUpdated(src.id)
                val info = buildString {
                    append(src.description)
                    if (count > 0) append("\n${fmt(count.toLong())} domaines · mise à jour le ${dateFmt.format(Date(time))}")
                    else append("\nPas encore téléchargée.")
                }
                SwitchRow(src.name, info, on) {
                    Prefs.setListEnabled(src.id, it)
                    tick++
                    Thread {
                        if (it && Prefs.listCount(src.id) == 0) Blocklists.updateAll(activity.applicationContext, onlyStale = true)
                        else Filter.reload(activity.applicationContext)
                    }.start()
                }
            }
            SwitchRow("Mise à jour automatique", "Chaque semaine, au démarrage de la protection.", auto) {
                auto = it; Prefs.autoUpdateLists = it
            }
            UpdateListsButton(activity)
        }

        SectionCard("Vos règles", Icons.Outlined.Rule) {
            Text("Vos règles passent avant les listes. Un domaine couvre aussi ses sous-domaines.", color = TextDim, fontSize = 13.sp)
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; error = null },
                singleLine = true,
                placeholder = { Text("exemple.com") },
                isError = error != null,
                supportingText = if (error != null) { { Text(error ?: "") } } else null,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val d = normalizeDomain(input)
                    if (d == null) error = "Domaine invalide." else { setUserRule(d, allow = false); input = ""; tick++ }
                }, modifier = Modifier.weight(1f)) { Text("Bloquer") }
                OutlinedButton(onClick = {
                    val d = normalizeDomain(input)
                    if (d == null) error = "Domaine invalide." else { setUserRule(d, allow = true); input = ""; tick++ }
                }, modifier = Modifier.weight(1f)) { Text("Autoriser") }
            }
            if (blocked.isEmpty() && allowed.isEmpty()) {
                Text("Aucune règle pour l'instant.", color = TextDim, fontSize = 13.sp)
            }
            blocked.forEach { d -> RuleRow(d, allow = false) { removeUserRule(d); tick++ } }
            allowed.forEach { d -> RuleRow(d, allow = true) { removeUserRule(d); tick++ } }
        }

        SectionCard("Applis exclues", Icons.Outlined.Apps) {
            val n = remember(tick) { Prefs.excludedApps.size }
            Text(
                "Les applis exclues ne passent pas par Kairoseki (utile pour une appli bancaire ou une appli qui refuse de fonctionner).",
                color = TextDim, fontSize = 13.sp,
            )
            OutlinedButton(onClick = onApps, modifier = Modifier.fillMaxWidth()) {
                Text(if (n == 0) "Choisir des applis" else "$n appli(s) exclue(s)")
            }
        }
    }
}

@Composable
private fun RuleRow(domain: String, allow: Boolean, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Card2).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (allow) Icons.Outlined.CheckCircle else Icons.Outlined.Block,
            contentDescription = if (allow) "Autorisé" else "Bloqué",
            tint = if (allow) Ok else Danger,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(domain, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = "Supprimer", tint = TextDim) }
    }
}

@Composable
private fun ExcludedAppsScreen(activity: ComponentActivity, onBack: () -> Unit) {
    val apps by produceState<List<AppEntry>?>(null) {
        value = withContext(Dispatchers.IO) { Apps.launchable(activity) }
    }
    var query by remember { mutableStateOf("") }
    var excluded by remember { mutableStateOf(Prefs.excludedApps) }
    fun save(newSet: Set<String>) {
        excluded = newSet
        Prefs.excludedApps = newSet
        FilterVpnService.reload(activity)
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Applis exclues", onBack)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("Rechercher une appli") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        val list = apps
        if (list == null) {
            Text("Chargement des applis…", color = TextDim, modifier = Modifier.padding(16.dp))
            return@Column
        }
        val shown = list.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
            .sortedByDescending { it.pkg in excluded }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(shown, key = { it.pkg }) { app ->
                val on = app.pkg in excluded
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card)
                        .clickable { save(if (on) excluded - app.pkg else excluded + app.pkg) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app.pkg, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(app.label, color = TextMain, modifier = Modifier.weight(1f))
                    Checkbox(
                        checked = on,
                        onCheckedChange = { save(if (it) excluded + app.pkg else excluded - app.pkg) },
                        colors = CheckboxDefaults.colors(checkedColor = Accent),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Réglages

@Composable
private fun SettingsScreen(activity: ComponentActivity, onGuide: () -> Unit) {
    var upstream by remember { mutableStateOf(Prefs.upstream) }
    var dohInput by remember { mutableStateOf(Prefs.customDoh) }
    var dohError by remember { mutableStateOf<String?>(null) }
    var dohSaved by remember { mutableStateOf(false) }
    var logOn by remember { mutableStateOf(Prefs.logEnabled) }
    var alertOn by remember { mutableStateOf(Prefs.alertEnabled) }
    var cnameOn by remember { mutableStateOf(Prefs.cnameCheck) }
    var plainOn by remember { mutableStateOf(Prefs.plainFallback) }
    var backupMsg by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) backupMsg = runCatching {
            activity.contentResolver.openOutputStream(uri)?.use { it.write(Backup.export().toByteArray()) }
            "Sauvegarde enregistrée."
        }.getOrElse { "Impossible d'enregistrer le fichier." }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) backupMsg = runCatching {
            val text = activity.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("vide")
            val n = Backup.import(text)
            Filter.reloadUserRules(); Resolver.clearCache(); FilterVpnService.reload(activity)
            "Sauvegarde restaurée : $n règle(s)."
        }.getOrElse { it.message ?: "Fichier illisible." }
    }
    val update by Updater.state.collectAsState()
    var autoUpdate by remember { mutableStateOf(Updater.autoEnabled()) }
    fun open(url: String) = runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Réglages", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextMain)

        SectionCard("Résolveur chiffré", Icons.Outlined.Dns) {
            Text(
                "Les requêtes autorisées partent chiffrées vers ce service. Votre opérateur ne voit plus les sites demandés.",
                color = TextDim, fontSize = 13.sp,
            )
            Upstream.entries.forEach { u ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .clickable {
                            upstream = u; Prefs.upstream = u
                            Resolver.clearCache(); FilterVpnService.reload(activity)
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = upstream == u,
                        onClick = {
                            upstream = u; Prefs.upstream = u
                            Resolver.clearCache(); FilterVpnService.reload(activity)
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = Accent),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(u.label, color = TextMain, fontSize = 15.sp)
                        Text(u.detail, color = TextDim, fontSize = 12.sp)
                    }
                }
            }
            if (upstream == Upstream.PERSO) {
                Text(
                    "Collez l'adresse DoH de votre service, ou le nom d'hôte prévu pour le « DNS privé » (par exemple xxxx.cloudflare-gateway.com).",
                    color = TextDim, fontSize = 13.sp,
                )
                OutlinedTextField(
                    value = dohInput,
                    onValueChange = { dohInput = it; dohError = null; dohSaved = false },
                    singleLine = true,
                    placeholder = { Text("xxxx.cloudflare-gateway.com") },
                    isError = dohError != null,
                    supportingText = when {
                        dohError != null -> { { Text(dohError ?: "") } }
                        dohSaved -> { { Text("Enregistré : " + Prefs.customDoh) } }
                        else -> null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = {
                    val url = normalizeDoh(dohInput)
                    if (url == null) dohError = "Adresse invalide." else {
                        Prefs.customDoh = url; dohInput = url; dohSaved = true
                        Resolver.clearCache(); FilterVpnService.reload(activity)
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Enregistrer") }
                if (Prefs.customDoh.isEmpty()) Text("Tant qu'aucune adresse n'est enregistrée, Kairoseki utilise Quad9.", color = Warn, fontSize = 13.sp)
            }
        }

        SectionCard("Secours", Icons.Outlined.WarningAmber) {
            SwitchRow(
                "Secours non chiffré",
                "Si aucun service chiffré ne répond (réseau qui les bloque), Kairoseki passe en DNS classique pour ne pas vous laisser sans Internet. " +
                    "Désactivez-le sur un Wi-Fi public douteux : sans lui, personne sur le réseau ne peut fausser les adresses.",
                plainOn,
            ) { plainOn = it; Prefs.plainFallback = it }
            if (Resolver.plainUses > 0) Text("Utilisé ${Resolver.plainUses} fois depuis le démarrage de la protection.", color = Warn, fontSize = 13.sp)
        }

        SectionCard("Journal", Icons.Outlined.History) {
            SwitchRow(
                "Garder le journal des requêtes",
                "Les 400 dernières, en mémoire seulement : rien n'est écrit sur le téléphone ni envoyé.",
                logOn,
            ) {
                logOn = it; Prefs.logEnabled = it
                if (!it) QueryLog.clear()
            }
        }

        SectionCard("Protection", Icons.Outlined.Shield) {
            SwitchRow(
                "Prévenir si Kairoseki est coupé",
                "Notification et relance automatique si le téléphone arrête la protection sans votre accord.",
                alertOn,
            ) { alertOn = it; Prefs.alertEnabled = it }
            SwitchRow(
                "Démasquer les traceurs cachés",
                "Bloque aussi les traceurs déguisés derrière un sous-domaine du site visité (alias CNAME).",
                cnameOn,
            ) { cnameOn = it; Prefs.cnameCheck = it; Resolver.clearCache() }
        }

        SectionCard("Sauvegarde", Icons.Outlined.SystemUpdate) {
            Text("Vos règles, applis exclues et réglages dans un fichier, pour les retrouver après une réinstallation.", color = TextDim, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportLauncher.launch("kairoseki-sauvegarde.json") }, modifier = Modifier.weight(1f)) { Text("Exporter") }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.weight(1f)) { Text("Restaurer") }
            }
            backupMsg?.let { Text(it, color = TextDim, fontSize = 13.sp) }
        }

        SectionCard("Aide", Icons.AutoMirrored.Outlined.HelpOutline) {
            OutlinedButton(onClick = onGuide, modifier = Modifier.fillMaxWidth()) { Text("Comment faire") }
        }

        SectionCard("Mises à jour", Icons.Outlined.SystemUpdate) {
            SwitchRow("Vérifier automatiquement", "À l'ouverture de Kairoseki, avec Internet.", autoUpdate) {
                autoUpdate = it; Updater.setAutoEnabled(it)
            }
            when (val s = update) {
                is Updater.State.Idle -> Text("Version installée : ${BuildConfig.VERSION_NAME}", color = TextDim)
                is Updater.State.Checking -> Text("Recherche en cours…", color = TextDim)
                is Updater.State.UpToDate -> StatusLine(true, "Kairoseki est à jour.")
                is Updater.State.Available -> {
                    Text("Version ${s.versionName} disponible.", color = TextMain, fontWeight = FontWeight.SemiBold)
                    if (s.notes.isNotBlank()) Text(s.notes, color = TextDim, fontSize = 13.sp)
                }
                is Updater.State.Downloading -> {
                    Text("Téléchargement… ${(s.progress * 100).toInt()} %", color = TextDim)
                    LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                }
                is Updater.State.Installing -> Text("Installation… Confirmez dans la fenêtre d'Android.", color = TextDim)
                is Updater.State.Error -> Text(s.message, color = Danger)
            }
            val s = update
            val canInstall = s is Updater.State.Available || (s is Updater.State.Error && s.release != null)
            if (canInstall) {
                Button(onClick = {
                    if (!Updater.canInstall(activity)) {
                        runCatching { activity.startActivity(Updater.installPermissionIntent(activity)) }
                    } else {
                        Updater.downloadAndInstall(activity)
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Installer la mise à jour") }
                if (!Updater.canInstall(activity)) {
                    Text("Autorisez d'abord Kairoseki à installer des applis, puis revenez toucher le bouton.", color = TextDim, fontSize = 13.sp)
                }
            } else {
                OutlinedButton(
                    onClick = { Updater.check() },
                    enabled = s !is Updater.State.Checking && s !is Updater.State.Downloading && s !is Updater.State.Installing,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Rechercher une mise à jour") }
            }
        }

        SectionCard("Kairoseki ${BuildConfig.VERSION_NAME}", Icons.Outlined.Info) {
            Text("Une appli Thousand Labs. Aucune publicité, aucun compte, aucune donnée envoyée à Thousand Labs.", color = TextDim, fontSize = 13.sp)
            OutlinedButton(onClick = { open(REPO_URL) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Page officielle sur GitHub")
            }
            OutlinedButton(onClick = { open(SITE_URL) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Site Thousand Labs")
            }
        }
    }
}

// ---------------------------------------------------------------- Guide

private val GUIDE = listOf(
    "Activer la protection" to "Touchez le bouclier sur l'accueil. La première fois, Android demande d'autoriser une « connexion VPN » : acceptez. " +
        "Kairoseki n'est pas un vrai VPN : il ne fait passer que les questions « quelle est l'adresse de ce site ? », tout reste sur votre téléphone. " +
        "Les listes de blocage se téléchargent toutes seules au premier démarrage (quelques secondes).",
    "La garder toujours active" to "Paramètres d'Android › Réseau (ou Connexions) › VPN › roue dentée à côté de Kairoseki › activez « VPN permanent ». " +
        "Android rallume alors Kairoseki tout seul, même après un redémarrage. N'activez pas « Bloquer les connexions sans VPN » : " +
        "si Kairoseki était coupé, vous n'auriez plus Internet. Vous pouvez aussi ajouter le bouton Kairoseki dans les réglages rapides (volet de notifications › crayon).",
    "Empêcher Android de le couper" to "Sur l'accueil, touchez « Autoriser en arrière-plan ». Sur un Tecno (HiOS), ouvrez aussi Phone Master › Gestion du démarrage " +
        "et autorisez Kairoseki à démarrer automatiquement.",
    "DNS privé d'Android" to "Si une adresse (AdGuard ou autre) est réglée dans Paramètres › Connexions › DNS privé, elle passe avant Kairoseki. " +
        "Mettez ce réglage sur « Désactivé » ou « Automatique ». L'accueil vous prévient si c'est le cas.",
    "Navigateurs (Brave, Chrome…)" to "Certains navigateurs ont leur propre « DNS sécurisé » qui contourne Kairoseki. La liste « HaGeZi Contournements » le bloque déjà dans la plupart des cas. Dans Brave : Paramètres › Confidentialité et sécurité › " +
        "Utiliser un DNS sécurisé › désactivez-le ou choisissez « Avec votre fournisseur de services actuel ».",
    "Si Kairoseki est coupé" to "Si le téléphone arrête la protection sans votre accord, Kairoseki tente de la relancer et affiche la notification « Kairoseki est coupé » : touchez-la pour relancer. " +
        "Une vérification a lieu environ toutes les 15 minutes. Vous pouvez couper cette alerte dans Réglages › Protection.",
    "Double filtrage avec Cloudflare" to "Réglages › Résolveur chiffré › Personnel, puis collez le nom d'hôte de votre Cloudflare Zero Trust (celui prévu pour le DNS privé) et touchez « Enregistrer ». " +
        "Chaque requête passe alors par les listes de Kairoseki, puis par le filtre Cloudflare et sa détection d'arnaques. Laissez le DNS privé d'Android sur « Automatique » : " +
        "si votre service ne répond pas, Kairoseki passe tout seul par un autre service chiffré.",
    "Un site ou une appli ne marche plus" to "Pour débloquer vite, touchez « Pause 5 min » sur l'accueil : le filtrage reprend tout seul. Pour régler le problème une fois pour toutes, ouvrez le Journal, filtre « Bloqués », touchez le domaine en cause puis « Autoriser ce domaine ». " +
        "Pour une appli entière (banque, paiement…), ajoutez-la dans Filtres › Applis exclues.",
    "Ce que Kairoseki ne peut pas faire" to "Les publicités de YouTube, Instagram ou Facebook viennent des mêmes serveurs que les vidéos et les photos : aucun filtre DNS ne peut les bloquer " +
        "sans casser l'appli. Android n'accepte qu'un seul VPN à la fois : si vous allumez Privado VPN, Kairoseki se coupe, et inversement. " +
        "D-Lock considère Kairoseki comme un VPN actif.",
    "Traceurs cachés" to "Certains sites déguisent un traceur en sous-domaine d'eux-mêmes (stats.site.com qui renvoie vers un traceur). Kairoseki lit la réponse et bloque aussi ce cas ; " +
        "le Journal l'indique par « alias de… ».",
    "Sauvegarde" to "Réglages › Sauvegarde › Exporter crée un fichier avec vos règles, vos applis exclues et vos réglages. Après une réinstallation, « Restaurer » les remet en place.",
    "Vie privée" to "Aucun compte, aucune publicité, rien n'est envoyé à Thousand Labs. Le journal reste en mémoire et disparaît quand la protection s'arrête. " +
        "Les requêtes autorisées partent chiffrées vers le résolveur choisi dans les réglages (Quad9 par défaut, qui ne garde pas d'historique).",
)

@Composable
private fun GuideScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Comment faire", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GUIDE.forEach { (title, body) ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WarningAmber.takeIf { title.startsWith("Ce que") } ?: Icons.Outlined.Info,
                            contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(title, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                    Text(body, color = TextDim, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Retour", tint = TextMain) }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
    }
}

private fun fmt(n: Long): String = String.format(Locale.FRANCE, "%,d", n).replace(' ', ' ')
