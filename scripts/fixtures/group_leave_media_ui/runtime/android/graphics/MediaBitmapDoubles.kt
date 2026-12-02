package android.graphics

import com.nice.mm.ui.CodecControl
import java.io.FileDescriptor

class Bitmap(val width: Int, val height: Int, val allocationByteCount: Int = width * height * 4) {
    enum class Config { ARGB_8888 }
}
class BitmapFactory {
    class Options {
        @JvmField var inJustDecodeBounds = false
        @JvmField var outWidth = 0
        @JvmField var outHeight = 0
        @JvmField var inSampleSize = 1
        @JvmField var inPreferredConfig: Bitmap.Config? = null
    }
    companion object {
        @JvmStatic fun decodeFileDescriptor(fd: FileDescriptor, padding: Rect?, options: Options): Bitmap? {
            if (options.inJustDecodeBounds) {
                options.outWidth = CodecControl.width
                options.outHeight = CodecControl.height
                return null
            }
            CodecControl.decode()
            val sample = options.inSampleSize
            return Bitmap((CodecControl.width + sample - 1) / sample, (CodecControl.height + sample - 1) / sample)
        }
    }
}
