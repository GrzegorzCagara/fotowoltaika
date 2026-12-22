package com.example.deyemonitor.ui

import androidx.compose.ui.graphics.Color
import com.example.deyemonitor.data.LiveStatus
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar

enum class Freshness(val label: String, val tint: Color) {
    LOADING("Łączenie…", Solar.Faint),
    LIVE("Na żywo", EnergyColors.Good),
    STALE("Dane nieaktualne", EnergyColors.Warn),
    OFFLINE("Brak połączenia", EnergyColors.Crit)
}

fun freshnessOf(live: LiveStatus?, connected: Boolean): Freshness = when {
    !connected -> Freshness.OFFLINE
    live == null -> Freshness.LOADING
    live.stale -> Freshness.STALE
    else -> Freshness.LIVE
}
