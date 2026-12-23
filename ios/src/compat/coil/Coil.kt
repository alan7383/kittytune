package coil

import android.content.Context

object Coil { fun imageLoader(context: Context): coil3.ImageLoader = coil3.SingletonImageLoader.get(coil3.PlatformContext.INSTANCE) }
