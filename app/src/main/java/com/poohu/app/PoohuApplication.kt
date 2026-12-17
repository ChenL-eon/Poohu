package com.poohu.app

import android.app.Application
import com.poohu.app.di.AppContainer
import com.poohu.app.di.DefaultAppContainer

class PoohuApplication : Application() {

    /** 全局依赖容器。接入真实接口时只需要改 [DefaultAppContainer] 里的实现。 */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }
}