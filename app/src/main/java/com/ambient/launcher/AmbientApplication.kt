package com.ambient.launcher

import android.app.Application
import android.content.Context
import com.ambient.launcher.core.AppGraph

class AmbientApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

val Context.graph: AppGraph get() = (applicationContext as AmbientApplication).graph
