package com.alpwarestudio.scalelink

import android.app.Application
import com.alpwarestudio.scalelink.di.AppContainer

/** Application entry point. The project intentionally uses a lightweight manual DI container. */
class ScaleLinkApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
