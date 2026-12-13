package com.scannerpromax.ui.settings

import com.scannerpromax.data.AppSettings

/**
 * Últimos ajustes leídos (los publica MainActivity al recogerlos). Las pantallas de Ajustes arrancan con ellos en vez de
 * con `AppSettings()`: sin un frame con los valores por defecto (interruptores animándose, valores equivocados).
 */
object LatestSettings {
    @Volatile var value: AppSettings? = null

    fun orDefault(): AppSettings = value ?: AppSettings()
}
