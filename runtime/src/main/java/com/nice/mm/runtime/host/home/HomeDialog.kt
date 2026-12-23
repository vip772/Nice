package com.nice.mm.runtime.host.home
import com.nice.mm.runtime.host.ui.NiceDialogStyle
import android.app.Dialog
import android.app.AlertDialog
import android.content.Context
internal class HomeDialog(context: Context, owner: HomeServices) : Dialog(context) {
    init { owner.registerDialog(this) }
}
internal class HomeAlertBuilder(context: Context, private val owner: HomeServices) : AlertDialog.Builder(context) {
    override fun show(): AlertDialog = super.show().also(owner::registerDialog).also(NiceDialogStyle::alert)
}
internal object HomeDownloads {
    fun bitmap(owner: HomeServices, url: String): android.graphics.Bitmap? {
        owner.covers.get(url)?.let { return it }
        return runCatching {
        val connection = owner.track(java.net.URL(url).also { require(it.protocol == "https" || it.protocol == "http") }.openConnection() as java.net.HttpURLConnection)
        try {
            connection.connectTimeout=5000; connection.readTimeout=5000
            val bytes = connection.inputStream.use { input ->
                val out=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
                while(true){check(owner.isActive());val n=input.read(buffer);if(n<0)break;require(out.size()+n<=2*1024*1024);out.write(buffer,0,n)}
                out.toByteArray()
            }
            val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            var sample=1;while(bounds.outWidth/sample>768 || bounds.outHeight/sample>768)sample*=2
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,android.graphics.BitmapFactory.Options().apply{inSampleSize=sample})
        } finally { connection.disconnect();owner.untrack(connection) }
    }.getOrNull()?.also { owner.covers.put(url, it) }
    }
}
