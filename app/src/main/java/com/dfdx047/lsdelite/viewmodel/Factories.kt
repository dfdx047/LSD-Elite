package com.dfdx047.lsdelite.viewmodel

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import com.dfdx047.lsdelite.LsdEliteApp
import com.dfdx047.lsdelite.di.AppContainer

internal fun CreationExtras.appContainer(): AppContainer = (this[APPLICATION_KEY] as LsdEliteApp).container
