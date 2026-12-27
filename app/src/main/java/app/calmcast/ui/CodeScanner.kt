package app.calmcast.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.util.Size
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.calmcast.codes.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*

private class FrameReader(private val found: (Code) -> Unit) : ImageAnalysis.Analyzer {
    private val reader=WaveReader()
    private var gray=ByteArray(0)
    private var last=0L
    private var done=false
    override fun analyze(image: ImageProxy) {
        try {
            val now=android.os.SystemClock.elapsedRealtime()
            if(done || now-last<180L || image.format!=ImageFormat.YUV_420_888) return
            last=now
            val y=image.planes[0]
            val data=y.buffer
            val origin=data.position()
            val step=(maxOf(image.width,image.height)+1439)/1440
            val w=image.width/step
            val h=image.height/step
            if (gray.size<w*h) gray=ByteArray(w*h)
            for(row in 0 until h){
                val start=origin+row*step*y.rowStride
                if(step==1 && y.pixelStride==1) {
                    data.position(start)
                    data.get(gray,row*w,w)
                } else for(x in 0 until w) gray[row*w+x]=data.get(start+x*step*y.pixelStride)
            }
            val code=reader.read(gray,w,h)?.let(Code::parse) ?: return
            done=true
            found(code)
        } catch (_: RuntimeException) {
            // Discard incomplete frames during lens changes or teardown.
        } finally { image.close() }
    }
}

@Composable
internal fun CodeScanner() {
    val context=LocalContext.current
    val view=LocalView.current
    val nav=Nav.current
    val owner=LocalLifecycleOwner.current
    val lifecycle by owner.lifecycle.currentStateAsState()
    val resumed=lifecycle==Lifecycle.State.RESUMED
    val scope=rememberCoroutineScope()
    fun granted()=ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var cameraError by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    LaunchedEffect(resumed) { if(resumed) allowed=granted() }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        asked=true
        allowed=it
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri==null) importing=false
        else scope.launch {
            try {
                val code=withContext(Dispatchers.IO){ readImage(context,uri) }
                if(code!=null) result=code.link()
                else error="No valid CalmCast Code found. Include all four rings in the image."
            } catch(e:CancellationException) { throw e }
            catch(_:Exception){ error="Couldn’t read this image. Try a PNG or JPG screenshot." }
            finally { importing=false }
        }
    }
    val scanning=allowed && resumed && !importing && result==null && !cameraError
    LaunchedEffect(result,resumed) {
        val value=result ?: return@LaunchedEffect
        if(!resumed) return@LaunchedEffect
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        delay(250L)
        nav.popBackStack()
        nav.openCode(value)
    }
    val preview=remember(context){ PreviewView(context).apply {
        implementationMode=PreviewView.ImplementationMode.COMPATIBLE
        scaleType=PreviewView.ScaleType.FIT_CENTER
    } }
    DisposableEffect(scanning,owner,attempt) {
        if (!scanning) return@DisposableEffect onDispose {}
        val live=AtomicBoolean(true)
        val executor=Executors.newSingleThreadExecutor()
        val main=ContextCompat.getMainExecutor(context)
        val display=Preview.Builder().build()
        val analysis=ImageAnalysis.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(Size(1280,720),ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
            ).build())
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var provider: ProcessCameraProvider?=null
        try {
            val future=ProcessCameraProvider.getInstance(context)
            future.addListener({
                if(live.get()) try {
                    val p=future.get()
                    provider=p
                    val selector=if(p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                        CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                    display.setSurfaceProvider(preview.surfaceProvider)
                    analysis.setAnalyzer(executor,FrameReader { code ->
                        main.execute {
                            if(live.get() && result==null && !importing &&
                                owner.lifecycle.currentState==Lifecycle.State.RESUMED) result=code.link()
                        }
                    })
                    camera=p.bindToLifecycle(owner,selector,display,analysis)
                } catch(_:Exception) { cameraError=true }
            },main)
        } catch(_:Exception) { cameraError=true }
        onDispose {
            live.set(false)
            analysis.clearAnalyzer()
            camera?.cameraControl?.enableTorch(false)
            provider?.unbind(display,analysis)
            camera=null
            torch=false
            executor.shutdown()
        }
    }
    val opacity by animateFloatAsState(if(camera!=null || !scanning) 1f else .4f,
        tween(motion(220)),label="Camera ready")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=pageInset),
        verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Heading("Scan a code",true)
        Box(Modifier.fillMaxWidth().heightIn(max=460.dp).aspectRatio(.94f)
            .clip(Finish.panel).background(colors.surfaceContainerHigh),contentAlignment=Alignment.Center) {
            when {
                result!=null -> Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    Icon(Symbols.CheckCircleOutline,null,Modifier.size(50.dp),tint=colors.primary)
                    Text("Code recognized",Modifier.padding(14.dp),style=style.titleLarge)
                }
                importing -> CircularProgressIndicator()
                !allowed || cameraError -> Column(Modifier.padding(22.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Icon(Symbols.GraphicEq,null,Modifier.size(42.dp),tint=colors.primary)
                    Text(if(cameraError) "Camera unavailable" else "Scan a CalmCast Code",style=style.titleLarge)
                    Text(when {
                        cameraError -> "Close other camera apps or import a screenshot."
                        asked -> "Camera access is off. You can still open an image from your gallery."
                        else -> "Allow the camera to read a waveform. Images stay on your phone."
                    })
                    PrimaryButton({
                        if(cameraError) { cameraError=false; attempt++ }
                        else if(asked) context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:"+context.packageName)))
                        else permission.launch(Manifest.permission.CAMERA)
                    }) { Text(if(cameraError) "Try again" else if(asked) "Open settings" else "Allow camera") }
                }
                else -> {
                    AndroidView(factory={ preview },modifier=Modifier.fillMaxSize().alpha(opacity))
                    Box(Modifier.fillMaxWidth(.94f).aspectRatio(3.4f)
                        .border(1.dp,Color.White.copy(alpha=.75f),RoundedCornerShape(14.dp)))
                }
            }
        }
        Small("Fit the whole waveform and all four rings inside the camera view.",lines=3)
        if(error.isNotBlank()) Text(error,color=colors.error)
        if(camera?.cameraInfo?.hasFlashUnit()==true) SecondaryButton({
            camera?.let { lens ->
                val enable=!torch
                val future=lens.cameraControl.enableTorch(enable)
                future.addListener({
                    if(camera===lens) try { future.get(); torch=enable }
                    catch(_:Exception) { error="Flashlight unavailable." }
                },ContextCompat.getMainExecutor(context))
            }
        },Modifier.fillMaxWidth()) { Text(if(torch) "Turn off flashlight" else "Turn on flashlight") }
        SecondaryButton({
            error=""
            importing=true
            try { picker.launch("image/*") }
            catch(_:Exception) { importing=false; error="No image picker is available." }
        }, Modifier.fillMaxWidth().heightIn(min=50.dp), !importing && result==null) { Text("Import image") }
        Spacer(Modifier.height(16.dp))
    }
}
