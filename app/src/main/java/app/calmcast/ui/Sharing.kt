package app.calmcast.ui

import android.content.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.calmcast.ListeningModel
import app.calmcast.codes.*
import app.calmcast.codes.Card as CodeCard
import app.calmcast.data.Collocation
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal fun ListeningModel.shareCode(make: suspend () -> CodeCard) {
    launch {
        try {
            val card = withContext(Dispatchers.IO) { make().also { it.code.packet() } }
            sharedCards.value = card
        } catch (tooLong: Capacity) {
            message(tooLong.message ?: "Choose a smaller collection.")
        } catch (invalid: IllegalArgumentException) {
            message("This item doesn’t have a shareable identifier.")
        }
    }
}

@Composable
internal fun ShareAction(make: suspend () -> CodeCard) {
    val vm = VM.current
    Action(Symbols.GraphicEq,"Share Code") { vm.shareCode(make) }
}

@Composable
internal fun CodeSheet(card: CodeCard, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember(card) { mutableStateOf(false) }
    var message by remember(card) { mutableStateOf("") }
    val image by produceState<android.graphics.Bitmap?>(null,card) {
        value = withContext(Dispatchers.Default) { waveBitmap(card.code.packet()) }
    }
    fun export(save:Boolean) {
        val wave = image ?: return
        if (working) return
        working = true
        message = ""
        scope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    val bitmap = exportCard(context,card,wave)
                    try { writeImage(context,bitmap,save) } finally { bitmap.recycle() }
                }
                if (save) message = "Saved to Pictures / CalmCast"
                else {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM,uri)
                        clipData = ClipData.newUri(context.contentResolver,"CalmCast Code",uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send,"Share CalmCast Code"))
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Couldn’t export the image. Check free space and try again." }
            finally { working = false }
        }
    }
    CalmSheet("Share Code",close) {
        Surface(shape=Finish.panel, color=colors.surfaceContainerHigh, modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Icon(Symbols.GraphicEq,null,tint=colors.primary)
                    Text("CalmCast",style=style.titleMedium,color=colors.primary)
                }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                    if(card.art.isNotBlank()) Art(card.art,card.title,62.dp)
                    Column(Modifier.weight(1f)) {
                        Text(card.title,style=style.titleLarge,fontWeight=FontWeight.Medium)
                        if (card.subtitle.isNotBlank()) Small(card.subtitle,Modifier.padding(top=4.dp),lines=3)
                    }
                }
                image?.let { bmp ->
                    Image(bmp.asImageBitmap(),"CalmCast waveform for "+card.title,
                        Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat()/bmp.height)
                            .clip(RoundedCornerShape(10.dp)))
                }
                Small("Scan in CalmCast from Home or Explore.",lines=2)
            }
        }
        if (card.code.kind == Kind.Playlist ||
            (card.code.kind.wire in 5..7 && card.code.hint.isEmpty() &&
                app.calmcast.data.starters.none { app.calmcast.data.hash(it.url).startsWith(card.code.ids.first()) }))
            Small("The recipient needs the podcast in their CalmCast library.",Modifier.padding(top=12.dp),lines=3)
        Spacer(Modifier.height(16.dp))
        PrimaryButton({export(false)},Modifier.fillMaxWidth().heightIn(min=52.dp),image!=null && !working) {
            Text(if (working) "Preparing image…" else "Share image")
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton({export(true)},Modifier.weight(1f),enabled=image!=null && !working) { Text("Save image") }
            TextButton({
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("CalmCast",card.code.link()))
                message = "CalmCast link copied"
            },Modifier.weight(1f)) { Text("Copy link") }
        }
        if(message.isNotBlank()) Small(message,lines=3)
    }
}

internal fun NavHostController.openCode(value: String) {
    val valid = Code.fromLink(value)
    go("shared/" + (valid?.link()?.substringAfterLast('/') ?: "invalid"))
}

@Composable
internal fun SharedContent(token: String) {
    val openEpisode = Sheet.current
    val vm=VM.current
    val nav=Nav.current
    val code=remember(token) { Code.fromLink("calmcast://code/v1/$token") }
    var error by remember(token) { mutableStateOf("") }
    var attempt by remember(token) { mutableIntStateOf(0) }
    var retry by remember(token) { mutableStateOf(false) }
    var resolved by remember(token) { mutableStateOf<Destination?>(null) }
    LaunchedEffect(code,attempt) {
        error=""
        retry=false
        if(code==null) {
            error="This link is incomplete or from an unsupported version."
            return@LaunchedEffect
        }
        try {
            val r=withContext(Dispatchers.IO) { vm.resolveCode(code,attempt>0) }
            ensureActive()
            resolved = r
        } catch(e:CancellationException) { throw e }
        catch(e:Missing) {
            retry=e.canFetch
            error=when {
                !retry -> "This podcast isn’t in your library. Add the show in Explore, then open the code again."
                attempt == 0 -> "This item isn’t saved here. Use the internet to look up its podcast?"
                else -> "This release may have left the publisher’s feed."
            }
        } catch(_:java.io.IOException) {
            error="Couldn’t reach the podcast. Check your connection and try again."
            retry=true
        } catch(_:Exception) {
            error="This code couldn’t be matched safely. Ask for a new one."
        }
    }
    // Use the existing destination content directly. A second navigation during an
    // incoming link transition can be lost when Android replaces the previous entry.
    val destination = resolved
    if (destination != null && code != null && code.kind in listOf(Kind.Show, Kind.Verb, Kind.Category)) {
        key(token) {
            when (code.kind) {
                Kind.Show -> Discover(destination.show!!.id)
                Kind.Verb -> CollocationScreen("verb:" + destination.words.first().verb)
                Kind.Category -> CollocationScreen("category:" + destination.words.first().category)
                else -> Unit
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal=pageInset)) {
        Heading("CalmCast Code",true)
        if(error.isNotEmpty()) {
            Text(error)
            if(retry) PrimaryButton({attempt++},Modifier.padding(top=16.dp)) {
                Text(if(attempt==0) "Look up podcast" else "Try again")
            }
            TextButton({nav.go("scan")}) { Text("Scan another code") }
        } else if(resolved==null || code==null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else {
            val match=resolved!!
            if(match.words.isNotEmpty()) PracticePreview(match.words)
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                if(code.kind==Kind.Playlist) Section("Shared episodes")
                for (episode in match.episodes) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        Art(episode.art,episode.show,80.dp)
                        Column(Modifier.weight(1f)) {
                            Small(episode.show,lines=3)
                            Text(episode.title,style=style.titleLarge)
                        }
                    }
                    val time=code.ms.takeIf { code.kind==Kind.Moment }
                    PrimaryButton({
                        if(vm.sound.service!=null) {
                            vm.play(episode,time)
                            nav.go("player")
                        } else vm.message("Player is connecting. Tap play again in a moment.")
                    },Modifier.padding(vertical=14.dp).fillMaxWidth()) {
                        Text(time?.let { "Play from "+it.time() } ?: "Play episode")
                    }
                    TextButton({openEpisode(episode)}) { Text("Episode options") }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
private fun PracticePreview(rows: List<Collocation>) {
    val vm=VM.current
    val nav=Nav.current
    fun start(index: Int) = vm.controlWords { play(rows,index); nav.go("wordPlayer") }
    androidx.compose.foundation.lazy.LazyColumn(verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {
            Small(if(rows.size==1) rows.first().category else "${rows.size} phrases  ·  Shadowing practice")
            PrimaryButton({start(0)},Modifier.padding(top=14.dp).fillMaxWidth()) { Text("Start practice") }
        }
        items(rows.size) { i ->
            val row=rows[i]
            Column(Modifier.fillMaxWidth().clickable { start(i) }.padding(vertical=12.dp)) {
                Text(row.phrase,style=style.headlineSmall)
                Text(row.example,Modifier.padding(top=8.dp),color=colors.primary,style=style.titleMedium)
            }
        }
    }
}
