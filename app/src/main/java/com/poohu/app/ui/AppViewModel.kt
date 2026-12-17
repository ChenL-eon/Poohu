package com.poohu.app.ui

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import com.poohu.app.PoohuApplication
import com.poohu.app.di.AppContainer

/** 在 ViewModel 的 Factory 里取全局依赖容器。 */
fun CreationExtras.appContainer(): AppContainer =
    (checkNotNull(this[APPLICATION_KEY]) as PoohuApplication).container