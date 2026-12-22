package com.example.deyemonitor.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.deyemonitor.data.ApiService
import com.example.deyemonitor.data.AdvisorResponse
import com.example.deyemonitor.data.AlertItem
import com.example.deyemonitor.data.ApiError
import com.example.deyemonitor.data.BatteryRangeResponse
import com.example.deyemonitor.data.BatteryHealthResponse
import com.example.deyemonitor.data.ChargePlanResponse
import com.example.deyemonitor.data.ControlCommand
import com.example.deyemonitor.data.DailyStats
import com.example.deyemonitor.data.DiagnosticsResponse
import com.example.deyemonitor.data.EnergySalesResponse
import com.example.deyemonitor.data.ForecastResponse
import com.example.deyemonitor.data.LiveStatus
import com.example.deyemonitor.data.MonthlyProductionResponse
import com.example.deyemonitor.data.SelfSufficiencyResponse
import com.example.deyemonitor.data.SolarStringsResponse
import com.example.deyemonitor.data.SummaryStats
import com.example.deyemonitor.data.VoltageResponse
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.time.LocalDate

class MainViewModel : ViewModel() {
    private val apiService = ApiService.create()

    private val _liveStatus = MutableStateFlow<LiveStatus?>(null)
    val liveStatus: StateFlow<LiveStatus?> = _liveStatus.asStateFlow()

    private val _dailyStats = MutableStateFlow<DailyStats?>(null)
    val dailyStats: StateFlow<DailyStats?> = _dailyStats.asStateFlow()

    private val _summaryStats = MutableStateFlow<SummaryStats?>(null)
    val summaryStats: StateFlow<SummaryStats?> = _summaryStats.asStateFlow()

    private val _advisor = MutableStateFlow<AdvisorResponse?>(null)
    val advisor: StateFlow<AdvisorResponse?> = _advisor.asStateFlow()

    private val _chargePlan = MutableStateFlow<ChargePlanResponse?>(null)
    val chargePlan: StateFlow<ChargePlanResponse?> = _chargePlan.asStateFlow()

    private val _controlBusy = MutableStateFlow(false)
    val controlBusy: StateFlow<Boolean> = _controlBusy.asStateFlow()

    private val _controlError = MutableStateFlow<String?>(null)
    val controlError: StateFlow<String?> = _controlError.asStateFlow()

    private val _diagnostics = MutableStateFlow<DiagnosticsResponse?>(null)
    val diagnostics: StateFlow<DiagnosticsResponse?> = _diagnostics.asStateFlow()

    private val _forecast = MutableStateFlow<ForecastResponse?>(null)
    val forecast: StateFlow<ForecastResponse?> = _forecast.asStateFlow()

    private val _alerts = MutableStateFlow<List<AlertItem>>(emptyList())
    val alerts: StateFlow<List<AlertItem>> = _alerts.asStateFlow()

    private val _selfSufficiency = MutableStateFlow<SelfSufficiencyResponse?>(null)
    val selfSufficiency: StateFlow<SelfSufficiencyResponse?> = _selfSufficiency.asStateFlow()

    private val _batteryRange = MutableStateFlow<BatteryRangeResponse?>(null)
    val batteryRange: StateFlow<BatteryRangeResponse?> = _batteryRange.asStateFlow()

    private val _batteryHealth = MutableStateFlow<BatteryHealthResponse?>(null)
    val batteryHealth: StateFlow<BatteryHealthResponse?> = _batteryHealth.asStateFlow()

    private val _solarStrings = MutableStateFlow<SolarStringsResponse?>(null)
    val solarStrings: StateFlow<SolarStringsResponse?> = _solarStrings.asStateFlow()

    private val _energySales = MutableStateFlow<EnergySalesResponse?>(null)
    val energySales: StateFlow<EnergySalesResponse?> = _energySales.asStateFlow()

    private val _voltage = MutableStateFlow<VoltageResponse?>(null)
    val voltage: StateFlow<VoltageResponse?> = _voltage.asStateFlow()

    private val _monthlyProduction = MutableStateFlow<MonthlyProductionResponse?>(null)
    val monthlyProduction: StateFlow<MonthlyProductionResponse?> = _monthlyProduction.asStateFlow()

    private val _hourlyPower = MutableStateFlow<com.example.deyemonitor.data.HourlyPowerResponse?>(null)
    val hourlyPower: StateFlow<com.example.deyemonitor.data.HourlyPowerResponse?> = _hourlyPower.asStateFlow()

    private val _salesLoading = MutableStateFlow(true)
    val salesLoading: StateFlow<Boolean> = _salesLoading.asStateFlow()

    private val _salesError = MutableStateFlow<String?>(null)
    val salesError: StateFlow<String?> = _salesError.asStateFlow()

    private val _connected = MutableStateFlow(true)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private var summaryFrom = ""
    private var summaryTo = ""
    private var solarFrom = ""
    private var solarTo = ""
    private var monthlyYear = 0

    init {
        startLivePolling()
        val today = LocalDate.now()
        loadDailyStats(today.toString())
        
        val startOfMonth = today.withDayOfMonth(1).toString()
        loadSummaryStats(startOfMonth, today.toString())
        loadSolarStrings(startOfMonth, today.toString())
        loadMonthlyProduction(today.year)
        loadAdvisor()
        loadChargePlan()
        loadDiagnostics()
        loadForecast()
        loadSelfSufficiency()
        loadBatteryRange()
        loadBatteryHealth()
        loadEnergySales()
        loadVoltage()
        startEnergySalesPolling()
        startBackgroundRefresh()
    }

    private fun startBackgroundRefresh() {
        viewModelScope.launch {
            while (true) {
                delay(60 * 1000L)
                val today = LocalDate.now().toString()
                loadDailyStats(today)
                if (summaryFrom.isNotEmpty()) loadSummaryStats(summaryFrom, summaryTo)
                loadAdvisor()
                loadChargePlan()
                loadDiagnostics()
                loadForecast()
                loadSelfSufficiency()
                if (solarFrom.isNotEmpty()) loadSolarStrings(solarFrom, solarTo)
                if (monthlyYear != 0) loadMonthlyProduction(monthlyYear)
                loadBatteryHealth()
                loadVoltage()
            }
        }
    }

    private fun startEnergySalesPolling() {
        viewModelScope.launch {
            while (true) {
                delay(10 * 60 * 1000L)
                loadEnergySales()
            }
        }
    }

    private fun startLivePolling() {
        viewModelScope.launch {
            while (true) {
                try {
                    _liveStatus.value = apiService.getLiveStatus()
                    _alerts.value = apiService.getAlerts().alerts
                    _batteryRange.value = apiService.getBatteryRange()
                    _connected.value = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _connected.value = false
                }
                delay(10_000)
            }
        }
    }

    fun loadDailyStats(dateStr: String) {
        viewModelScope.launch {
            try {
                _dailyStats.value = apiService.getDailyStats(dateStr)
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadSummaryStats(from: String, to: String) {
        summaryFrom = from
        summaryTo = to
        viewModelScope.launch {
            try {
                _summaryStats.value = apiService.getSummaryStats(from, to)
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadAdvisor() {
        viewModelScope.launch {
            try {
                _advisor.value = apiService.getAdvisor()
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun sendControl(command: ControlCommand) {
        if (_controlBusy.value) return
        _controlBusy.value = true
        viewModelScope.launch {
            try {
                _controlError.value = null
                apiService.sendControl(command.path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _controlError.value = controlErrorMessage(e)
            } finally {
                _controlBusy.value = false
                loadChargePlan()
            }
        }
    }

    private fun controlErrorMessage(e: Exception): String {
        if (e !is HttpException) return "Brak odpowiedzi z serwera. Sprawdź stan za chwilę."
        if (e.code() == 403) return "Aplikacja ma zły token sterowania."
        return runCatching { Gson().fromJson(e.response()?.errorBody()?.string(), ApiError::class.java)?.detail }
            .getOrNull() ?: "Polecenie się nie udało (błąd ${e.code()})."
    }

    fun loadChargePlan() {
        viewModelScope.launch {
            try {
                _chargePlan.value = apiService.getChargePlan()
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadDiagnostics() {
        viewModelScope.launch {
            try {
                _diagnostics.value = apiService.getDiagnostics()
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadForecast() {
        viewModelScope.launch {
            try {
                _forecast.value = apiService.getForecast()
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadSelfSufficiency() {
        viewModelScope.launch {
            try {
                _selfSufficiency.value = apiService.getSelfSufficiency()
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadBatteryRange() {
        viewModelScope.launch {
            try {
                _batteryRange.value = apiService.getBatteryRange()
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadBatteryHealth() {
        viewModelScope.launch {
            try {
                _batteryHealth.value = apiService.getBatteryHealth()
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadSolarStrings(from: String, to: String) {
        solarFrom = from
        solarTo = to
        viewModelScope.launch {
            try {
                _solarStrings.value = apiService.getSolarStrings(from, to)
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadEnergySales() {
        viewModelScope.launch {
            _salesLoading.value = true
            _salesError.value = null
            try {
                _energySales.value = apiService.getEnergySales()
            } catch (e: Exception) {
                _salesError.value = e.message ?: "Błąd połączenia z serwerem"
            } finally {
                _salesLoading.value = false
            }
        }
    }

    fun loadMonthlyProduction(year: Int) {
        monthlyYear = year
        viewModelScope.launch {
            try {
                _monthlyProduction.value = apiService.getMonthlyProduction(year)
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadHourlyPower(dateStr: String) {
        viewModelScope.launch {
            try {
                _hourlyPower.value = apiService.getHourlyPower(dateStr)
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun loadVoltage() {
        viewModelScope.launch {
            try {
                _voltage.value = apiService.getEquipmentVoltage()
            } catch (e: Exception) {
                // Handle error
            }
        }
    }
}
