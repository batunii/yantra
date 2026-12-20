package ie.shoonya.yantra.ui.pair

import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import ie.shoonya.yantra.data.sync.Credentials
import ie.shoonya.yantra.ui.appContainer
import ie.shoonya.yantra.ui.components.ButtonTone
import ie.shoonya.yantra.ui.components.LargeTitle
import ie.shoonya.yantra.ui.components.Note
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.PageHeader
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.YantraButton
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.rememberTitleScroll
import ie.shoonya.yantra.ui.theme.LocalThemeController
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Pair a laptop.
 *
 * The laptop shows a QR code; this screen reads it, shows the number that should match the
 * laptop's, and on "Pair" seals the workspace list for that laptop and posts it to the relay. Then it
 * opens GitHub so the person can let the laptop in with the laptop's own code — the laptop gets its
 * own sign-in, and nothing secret ever leaves this phone.
 *
 * **The camera.** Google's code scanner (Play services) does the reading. It needs no camera
 * permission at all — the camera runs in Play services' own screen and only the decoded text comes
 * back — and adds a few hundred kilobytes rather than the megabytes CameraX plus a bundled ML Kit
 * model would. The price is Play services: on a phone without it this screen says so.
 */
/** Where the web app lives, as a person would type it. */
private const val LAPTOP_ADDRESS = "batunii.github.io/yantra"

private sealed interface Stage {
    data object Intro : Stage
    data class Confirm(val invite: PairInvite, val number: String, val bundle: PairBundle) : Stage
    data class Sending(val invite: PairInvite) : Stage
    data class Approve(val invite: PairInvite, val copied: Boolean) : Stage
    data class Failed(val reason: String) : Stage
}

@Composable
fun PairScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val container = appContainer()
    val theme = LocalThemeController.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val y = Yantra.colors
    var stage by remember { mutableStateOf<Stage>(Stage.Intro) }
    var scanning by remember { mutableStateOf(false) }
    val debuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    // Every step, into the diagnostics file (Trace): stage names, counts, hosts and reasons only —
    // never the GitHub code, a workspace's name or anything sealed for the laptop.
    androidx.compose.runtime.LaunchedEffect(stage) {
        val s = stage
        ie.shoonya.yantra.Trace.log(
            "pair",
            when (s) {
                is Stage.Failed -> "stage Failed: ${s.reason}"
                else -> "stage ${s::class.simpleName}"
            },
        )
    }

    fun copy(code: String) {
        ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("code", code))
    }

    /** What this phone sends: names and places, never a credential. Read off the main thread. */
    suspend fun bundleFor(invite: PairInvite): PairBundle = withContext(Dispatchers.IO) {
        container.seeding.join()
        PairBundle(
            ack = invite.userCode,
            login = container.credentials.login(Credentials.ACCOUNT),
            method = container.credentials.method()?.name,
            device = Build.MODEL,
            workspaces = container.workspaces.all.mapNotNull { store ->
                val slug = container.slugOf(store.id) ?: return@mapNotNull null
                PairWorkspace(
                    name = store.readManifest()?.name ?: slug.substringAfter('/'),
                    slug = slug,
                    color = container.registry.colorOf(store.id),
                )
            },
            settings = PairSettings(theme = theme.mode.name, accent = theme.accent.name),
        ).also {
            ie.shoonya.yantra.Trace.log(
                "pair",
                "bundle: ${it.workspaces.size} of ${container.workspaces.all.size} workspaces, " +
                    "signed in ${it.login != null}, method ${it.method}",
            )
        }
    }

    fun startScan() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(ctx, options).startScan()
            .addOnSuccessListener { code ->
                scanning = false
                when (val parsed = PairPayload.parse(code.rawValue.orEmpty(), allowLocalHttp = debuggable)) {
                    is ParsedInvite.Bad -> {
                        ie.shoonya.yantra.Trace.warn("pair", "scanned code refused (${code.rawValue.orEmpty().length} chars): ${parsed.reason}")
                        stage = Stage.Failed(parsed.reason)
                    }
                    is ParsedInvite.Ok -> scope.launch {
                        val invite = parsed.invite
                        ie.shoonya.yantra.Trace.log("pair", "scanned: relay ${java.net.URI(invite.relay).host}")
                        stage = runCatching {
                            Stage.Confirm(invite, PairCrypto.confirmationCode(invite.laptopKey), bundleFor(invite))
                        }.getOrElse { Stage.Failed("Could not read this phone's workspaces: ${it.message}") }
                    }
                }
            }
            .addOnCanceledListener { scanning = false; ie.shoonya.yantra.Trace.log("pair", "scan cancelled") }
            .addOnFailureListener {
                val code = (it as? com.google.mlkit.common.MlKitException)?.errorCode
                ie.shoonya.yantra.Trace.warn("pair", "scanner failed (code $code): ${it.javaClass.simpleName}: ${it.message?.take(120)}")
                scanning = false
                stage = Stage.Failed(
                    "The code scanner didn't open (${it.message ?: "no reason given"}). Check you're " +
                        "online and try again; it comes with Google Play services.",
                )
            }
    }

    /**
     * The scanner is a Play services module, fetched on first use. The manifest asks for it at
     * install, but only an install from the Play Store honours that: on a sideloaded build the
     * first scan failed with "Failed to scan code" and the app blamed Play services. So: is it
     * there? If not, fetch it, then scan.
     */
    fun scan() {
        scanning = true
        val scanner = GmsBarcodeScanning.getClient(ctx)
        val modules = com.google.android.gms.common.moduleinstall.ModuleInstall.getClient(ctx)
        modules.areModulesAvailable(scanner)
            .addOnSuccessListener { available ->
                if (available.areModulesAvailable()) {
                    ie.shoonya.yantra.Trace.log("pair", "scanner ready")
                    startScan()
                } else {
                    ie.shoonya.yantra.Trace.log("pair", "scanner missing; fetching it")
                    val request = com.google.android.gms.common.moduleinstall.ModuleInstallRequest.newBuilder()
                        .addApi(scanner)
                        .build()
                    modules.installModules(request)
                        .addOnSuccessListener { r ->
                            ie.shoonya.yantra.Trace.log("pair", "scanner fetch: already=${r.areModulesAlreadyInstalled()}")
                            // A fresh module can need a moment before it opens; the listener above
                            // reports any failure honestly if it still isn't ready.
                            startScan()
                        }
                        .addOnFailureListener { e ->
                            ie.shoonya.yantra.Trace.warn("pair", "scanner fetch failed: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
                            scanning = false
                            stage = Stage.Failed(
                                "Couldn't download the code scanner from Google Play services " +
                                    "(${e.message ?: "no reason given"}). Check you're online and try again.",
                            )
                        }
                }
            }
            .addOnFailureListener { e ->
                ie.shoonya.yantra.Trace.warn("pair", "scanner check failed: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
                startScan()
            }
    }

    fun send(s: Stage.Confirm) {
        stage = Stage.Sending(s.invite)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    PairRelay.post(s.invite, PairCrypto.seal(s.invite.laptopKey, s.invite.sessionId, s.bundle.encode()))
                }.getOrElse { PairPost.Failed("Could not seal the workspaces for that laptop: ${it.message}") }
            }
            ie.shoonya.yantra.Trace.log("pair", "post to relay: ${if (result is PairPost.Failed) "failed: " + result.reason else "sent"}")
            stage = when (result) {
                PairPost.Sent -> Stage.Approve(s.invite, copied = false)
                is PairPost.Failed -> Stage.Failed(result.reason)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(y.page).statusBarsPadding()) {
        val scroll = rememberScrollState()
        val titleScroll = rememberTitleScroll(scroll)
        PageHeader("Pair a laptop", onBack = { nav.popBackStack() }, collapsed = titleScroll.past, largeTitle = false)
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .navigationBarsPadding()
                .padding(horizontal = PAGE_MARGIN)
                .padding(bottom = 40.dp),
        ) {
            when (val s = stage) {
                Stage.Intro -> {
                    LargeTitle("Pair a laptop", titleScroll, bottom = 12.dp)
                    Body("Open your tasks in a browser on your laptop, with the same workspaces as here.")
                    Spacer(Modifier.height(28.dp))
                    StepLine(1, "On the laptop, open Yantra", LAPTOP_ADDRESS)
                    StepLine(2, "Scan the code it shows", "Then check the numbers match")
                    StepLine(3, "Let the laptop in on GitHub", "It gets its own sign-in")
                    Spacer(Modifier.height(28.dp))
                    YantraButton("Scan the code", onClick = ::scan, modifier = Modifier.fillMaxWidth(), busy = scanning)
                    Spacer(Modifier.height(12.dp))
                    Note("Your GitHub sign-in stays on this phone. The laptop gets the list of workspaces and your theme, sealed so only that browser can read it.")
                }

                is Stage.Confirm -> {
                    LargeTitle("Is this your laptop?", titleScroll, bottom = 12.dp)
                    Body("The laptop shows a number under its code. Pair only if it is this one.")
                    Spacer(Modifier.height(28.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(y.tileWarm, RoundedCornerShape(YantraRadius.surface))
                            .padding(vertical = 22.dp)
                            .semantics { contentDescription = "Pairing number ${s.number}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            s.number,
                            color = y.textPrimary,
                            fontSize = YantraType.hero,
                            fontWeight = FontWeight.W800,
                            letterSpacing = 2.sp,
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                    SectionLabel("What the laptop gets")
                    Spacer(Modifier.height(8.dp))
                    val ws = s.bundle.workspaces
                    Body(
                        when (ws.size) {
                            0 -> "No workspaces yet — none of yours sync to GitHub. The laptop will start empty."
                            1 -> "${ws[0].name}, and your theme."
                            else -> ws.joinToString(", ") { it.name } + ", and your theme."
                        },
                    )
                    Spacer(Modifier.height(28.dp))
                    YantraButton("Pair this laptop", onClick = { send(s) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    YantraButton("The numbers differ", onClick = { stage = Stage.Intro }, tone = ButtonTone.Quiet, modifier = Modifier.fillMaxWidth())
                }

                is Stage.Sending -> {
                    LargeTitle("Pairing…", titleScroll, bottom = 12.dp)
                    Body("Sending the workspace list to your laptop.")
                    Spacer(Modifier.height(28.dp))
                    YantraButton("Pair this laptop", onClick = {}, modifier = Modifier.fillMaxWidth(), busy = true)
                }

                is Stage.Approve -> {
                    LargeTitle("Now let it in", titleScroll, bottom = 12.dp)
                    Body("The laptop has your workspaces. Approve it on GitHub with its code, and it opens them.")
                    Spacer(Modifier.height(28.dp))
                    SectionLabel("The laptop's code")
                    Spacer(Modifier.height(10.dp))
                    // A code to copy: the raised surface, no outline (design-system C6).
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(y.tileWarm, RoundedCornerShape(YantraRadius.surface))
                            .padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            s.invite.userCode,
                            color = y.textPrimary,
                            fontSize = YantraType.hero,
                            fontWeight = FontWeight.W700,
                            letterSpacing = 4.sp,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    YantraButton(
                        "Copy and open GitHub",
                        mark = YantraMark.OpenOut,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            copy(s.invite.userCode)
                            stage = s.copy(copied = true)
                            ie.shoonya.yantra.Trace.log("pair", "code copied, opening github.com/login/device")
                            uri.openUri("https://github.com/login/device")
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    // GitHub ignores `?user_code=` on arrival (see SignInScreen), so it cannot be
                    // filled in for the person. Saying so beats a box that looks like it should be full.
                    Note(
                        if (s.copied) "Copied. GitHub cannot fill the code in for us — paste it there, then Continue and Authorize."
                        else "GitHub cannot fill the code in for us, so it goes on your clipboard to paste.",
                    )
                    Spacer(Modifier.height(20.dp))
                    WordKey("Done", onClick = { nav.popBackStack() })
                }

                is Stage.Failed -> {
                    LargeTitle("Not paired", titleScroll, bottom = 12.dp)
                    Body(s.reason)
                    Spacer(Modifier.height(28.dp))
                    YantraButton("Scan again", onClick = ::scan, modifier = Modifier.fillMaxWidth(), busy = scanning)
                }
            }
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(text, color = Yantra.colors.textSecondary, fontSize = YantraType.body, lineHeight = 22.sp)
}

/** One numbered step, as a Line: a 28dp counter in the lead column, title and note. */
@Composable
private fun StepLine(n: Int, title: String, note: String) {
    val y = Yantra.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(28.dp).background(y.tileWarm, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$n", color = y.textSecondary, fontSize = YantraType.meta, fontWeight = FontWeight.W700)
        }
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = y.textPrimary, fontSize = YantraType.row, fontWeight = FontWeight.W600)
            Text(note, color = y.textMuted, fontSize = YantraType.meta)
        }
    }
}
