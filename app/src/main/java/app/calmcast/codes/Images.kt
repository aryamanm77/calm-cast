package app.calmcast.codes

import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import java.io.File
import java.util.UUID
import kotlin.math.*

private const val INK = 0xff152c27.toInt()
private const val PAPER = 0xffddf1e5.toInt()

internal fun waveBitmap(packet: ByteArray): Bitmap {
    val bars=Wave.bars(packet)
    val span=Wave.span(bars.size)
    val unit = 1920f/(span+12)
    val bmp=Bitmap.createBitmap(1920,ceil(36*unit).toInt(),Bitmap.Config.ARGB_8888)
    val c=Canvas(bmp)
    c.drawColor(PAPER)
    c.scale(unit,unit)
    c.translate(6f,6f)
    val p=Paint(Paint.ANTI_ALIAS_FLAG)
    for(x in listOf(0f,span.toFloat())) for(y in listOf(0f,24f)) {
        p.color=INK
        c.drawCircle(x,y,Wave.OUTER.toFloat(),p)
        p.color=PAPER
        c.drawCircle(x,y,Wave.INNER.toFloat(),p)
    }
    p.color=INK
    val r=Wave.RADIUS.toFloat()
    bars.forEachIndexed { index,bits ->
        val x=Wave.x(index).toFloat()
        val y1=12f-Wave.level(bits shr 2).toFloat()
        val y2=12f+Wave.level(bits and 3).toFloat()
        c.drawRoundRect(x-r,y1,x+r,y2,r,r,p)
    }
    return bmp
}

internal suspend fun exportCard(context: Context, card: Card, wave: Bitmap): Bitmap {
    val art = if (card.art.isBlank()) null else context.imageLoader.execute(
        ImageRequest.Builder(context).data(card.art).allowHardware(false)
            .size(260).networkCachePolicy(CachePolicy.DISABLED).build()
    ).drawable?.toBitmap(220,220)
    val output=Bitmap.createBitmap(2080,wave.height+570,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(output)
    canvas.drawColor(0xff13201d.toInt())
    val ink=TextPaint(Paint.ANTI_ALIAS_FLAG)
    ink.color=0xffa9cebd.toInt()
    ink.textSize=54f
    ink.typeface=Typeface.create("sans-serif-medium", Typeface.NORMAL)
    canvas.drawText("CalmCast",84f,112f,ink)
    ink.textSize=39f
    ink.textAlign=Paint.Align.RIGHT
    canvas.drawText("SCAN IN CALMCAST",1994f,110f,ink)
    ink.textAlign=Paint.Align.LEFT
    val left=if(art==null) 80f else 352f
    if(art!=null){
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(80f,178f,300f,398f,36f,36f,Path.Direction.CW) })
        canvas.drawBitmap(art,null,Rect(80,178,300,398),ink)
        canvas.restore()
    }
    fun label(s:String,y:Float){
        val line=TextUtils.ellipsize(s.replace('\n',' ').take(320),ink,1996f-left,TextUtils.TruncateAt.END)
        canvas.drawText(line.toString(),left,y,ink)
    }
    ink.color=PAPER
    ink.textSize=88f
    label(card.title,272f)
    ink.textSize=56f
    ink.typeface=Typeface.DEFAULT
    ink.color=0xffa9cebd.toInt()
    label(card.subtitle,365f)
    canvas.clipPath(Path().apply { addRoundRect(80f,478f,2000f,478f+wave.height,42f,42f,Path.Direction.CW) })
    canvas.drawBitmap(wave,null,Rect(80,478,2000,478+wave.height),ink)
    return output
}

internal fun writeImage(context: Context, bitmap: Bitmap, save: Boolean): Uri {
    val name="CalmCast-${UUID.randomUUID()}.png"
    fun write(stream: java.io.OutputStream) = stream.use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
    if (!save) {
        val dir=File(context.cacheDir,"shared-codes").apply { mkdirs() }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(11)?.forEach { it.delete() }
        val file=File(dir,name)
        write(file.outputStream())
        return FileProvider.getUriForFile(context,context.packageName+".codes",file)
    }
    val store=context.contentResolver
    val dest=requireNotNull(store.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME,name)
        put(MediaStore.MediaColumns.MIME_TYPE,"image/png")
        put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_PICTURES+"/CalmCast")
        put(MediaStore.MediaColumns.IS_PENDING,1)
    }))
    try {
        write(requireNotNull(store.openOutputStream(dest)))
        check(store.update(dest,ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING,0) },null,null)==1)
        return dest
    } catch (e:Exception) {
        store.delete(dest,null,null)
        throw e
    }
}

internal fun readImage(context: Context, uri: Uri): Code? {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val source=ImageDecoder.createSource(context.contentResolver,uri)
    val bitmap=ImageDecoder.decodeBitmap(source) { decoder,info,_ ->
        val (w,h)=info.size.run { width to height }
        require(w in 40..32000 && h in 40..32000 && !info.isAnimated)
        val scale=min(1.0, min(2100.0/max(w,h),sqrt(2600000.0/(w.toDouble()*h))))
        decoder.setTargetSize((w*scale).toInt(),(h*scale).toInt())
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return try { readBitmap(bitmap) } finally { bitmap.recycle() }
}

internal fun readBitmap(bitmap: Bitmap): Code? {
    val w=bitmap.width
    val h=bitmap.height
    require(w.toLong()*h<=3300000)
    val row=IntArray(w)
    val gray=ByteArray(w*h)
    for(y in 0 until h) {
        bitmap.getPixels(row,0,w,0,y,w,1)
        for(x in row.indices) {
            val c=row[x]
            gray[y*w+x]=((77*Color.red(c)+150*Color.green(c)+29*Color.blue(c)) shr 8).toByte()
        }
    }
    return WaveReader().read(gray,w,h)?.let(Code::parse)
}
