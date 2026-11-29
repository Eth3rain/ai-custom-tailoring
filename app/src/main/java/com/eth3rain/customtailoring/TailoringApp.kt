package com.eth3rain.customtailoring

import android.app.Application
import com.eth3rain.customtailoring.di.AppContainer

class TailoringApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
