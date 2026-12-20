package com.vyro.app

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.decode.VideoFrameDecoder

class VyroApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Api.init(this)
        NetState.start(this)
        Outbox.init(this)
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .components { add(VideoFrameDecoder.Factory()) }
                .crossfade(true)
                .build()
        )
    }
}
