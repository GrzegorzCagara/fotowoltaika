package com.example.deyemonitor.data

import com.google.gson.annotations.SerializedName

data class LiveStatus(
    val timestamp: String,
    @SerializedName("pv1_power") val pv1Power: Double,
    @SerializedName("pv2_power") val pv2Power: Double,
    @SerializedName("total_pv_power") val totalPvPower: Double,
    @SerializedName("battery_power") val batteryPower: Double,
    @SerializedName("grid_power") val gridPower: Double,
    @SerializedName("house_power") val housePower: Double,
    val soc: Double,
    @SerializedName("battery_temp") val batteryTemp: Double,
    @SerializedName("inverter_temp") val inverterTemp: Double,
    @SerializedName("tariff_zone") val tariffZone: String
)

data class DailyStats(
    val date: String,
    @SerializedName("pv_kwh") val pvKwh: Double,
    @SerializedName("battery_charge_kwh") val batteryChargeKwh: Double,
    @SerializedName("battery_discharge_kwh") val batteryDischargeKwh: Double,
    @SerializedName("battery_efficiency_pct") val batteryEfficiencyPct: Double,
    @SerializedName("battery_losses_kwh") val batteryLossesKwh: Double,
    @SerializedName("grid_export_kwh") val gridExportKwh: Double,
    @SerializedName("grid_import_t1_kwh") val gridImportT1Kwh: Double,
    @SerializedName("grid_import_t2_kwh") val gridImportT2Kwh: Double,
    @SerializedName("house_consumption_kwh") val houseConsumptionKwh: Double,
    @SerializedName("cost_g12w_pln") val costG12wPln: Double,
    @SerializedName("cost_g11_pln") val costG11Pln: Double,
    @SerializedName("today_savings_pln") val todaySavingsPln: Double
)

data class SummaryStats(
    val from: String,
    val to: String,
    @SerializedName("pv_kwh") val pvKwh: Double,
    @SerializedName("battery_charge_kwh") val batteryChargeKwh: Double,
    @SerializedName("battery_discharge_kwh") val batteryDischargeKwh: Double,
    @SerializedName("battery_efficiency_pct") val batteryEfficiencyPct: Double,
    @SerializedName("battery_losses_kwh") val batteryLossesKwh: Double,
    @SerializedName("grid_export_kwh") val gridExportKwh: Double,
    @SerializedName("grid_import_t1_kwh") val gridImportT1Kwh: Double,
    @SerializedName("grid_import_t2_kwh") val gridImportT2Kwh: Double,
    @SerializedName("house_consumption_kwh") val houseConsumptionKwh: Double,
    @SerializedName("cost_g12w_pln") val costG12wPln: Double,
    @SerializedName("cost_g11_pln") val costG11Pln: Double,
    @SerializedName("period_savings_pln") val periodSavingsPln: Double
)

data class BatteryEfficiencyResponse(
    @SerializedName("total_charged_kwh") val totalChargedKwh: Double,
    @SerializedName("total_discharged_kwh") val totalDischargedKwh: Double,
    @SerializedName("battery_efficiency_pct") val batteryEfficiencyPct: Double,
    @SerializedName("battery_losses_kwh") val batteryLossesKwh: Double,
    @SerializedName("records_count") val recordsCount: Int
)

data class AdvisorResponse(
    @SerializedName("should_charge") val shouldCharge: Boolean,
    val recommendation: String,
    @SerializedName("tomorrow_uv_max") val tomorrowUvMax: Double,
    @SerializedName("current_soc") val currentSoc: Double
)

data class DiagnosticsResponse(
    val warnings: List<String>,
    @SerializedName("estimated_cycles") val estimatedCycles: Double,
    @SerializedName("estimated_soh") val estimatedSoh: Double,
    @SerializedName("inverter_temp") val inverterTemp: Double,
    @SerializedName("battery_temp") val batteryTemp: Double
)

data class ForecastItem(
    val time: String,
    @SerializedName("radiation_w_m2") val radiationWpM2: Double,
    @SerializedName("forecast_pv1_south_w") val forecastPv1SouthW: Double,
    @SerializedName("forecast_pv2_west_w") val forecastPv2WestW: Double,
    @SerializedName("forecast_total_w") val forecastTotalW: Double
)

data class ForecastResponse(
    val success: Boolean,
    @SerializedName("hourly_forecast") val hourlyForecast: List<ForecastItem>
)

data class AlertItem(
    val title: String,
    val message: String,
    val type: String
)

data class AlertsResponse(
    val alerts: List<AlertItem>
)

data class AchievementItem(
    val title: String,
    val unlocked: Boolean,
    val desc: String
)

data class SelfSufficiencyDayItem(
    val date: String,
    @SerializedName("self_sufficiency_pct") val selfSufficiencyPct: Double,
    @SerializedName("house_kwh") val houseKwh: Double,
    @SerializedName("import_kwh") val importKwh: Double
)

data class SelfSufficiencyResponse(
    @SerializedName("today_self_sufficiency_pct") val todaySelfSufficiencyPct: Double,
    @SerializedName("month_self_sufficiency_pct") val monthSelfSufficiencyPct: Double,
    @SerializedName("current_streak_days") val currentStreakDays: Int,
    @SerializedName("max_streak_days") val maxStreakDays: Int,
    val achievements: List<AchievementItem>,
    @SerializedName("last_7_days") val last7Days: List<SelfSufficiencyDayItem>
)

data class BatteryRangeResponse(
    val soc: Double,
    @SerializedName("battery_capacity_kwh") val batteryCapacityKwh: Double,
    @SerializedName("usable_capacity_kwh") val usableCapacityKwh: Double,
    @SerializedName("current_soc_kwh") val currentSocKwh: Double,
    @SerializedName("usable_soc_kwh") val usableSocKwh: Double,
    @SerializedName("house_power_w") val housePowerW: Double,
    @SerializedName("battery_power_w") val batteryPowerW: Double,
    @SerializedName("net_power_w") val netPowerW: Double,
    val status: String,
    @SerializedName("estimated_hours_left") val estimatedHoursLeft: Double,
    @SerializedName("estimated_range_formatted") val estimatedRangeFormatted: String,
    @SerializedName("average_load_1h_w") val averageLoad1hW: Double,
    @SerializedName("reserve_soc") val reserveSoc: Double,
    @SerializedName("solar_hours_to_full") val solarHoursToFull: Double,
    @SerializedName("solar_charging_rate_w") val solarChargingRateW: Double
)

data class SolarStringDay(
    val date: String,
    @SerializedName("pv1_kwh") val pv1Kwh: Double,
    @SerializedName("pv2_kwh") val pv2Kwh: Double
)

data class SolarStringsResponse(
    val from: String,
    val to: String,
    @SerializedName("pv1_kwh") val pv1Kwh: Double,
    @SerializedName("pv2_kwh") val pv2Kwh: Double,
    @SerializedName("total_kwh") val totalKwh: Double,
    @SerializedName("pv1_pct") val pv1Pct: Double,
    @SerializedName("pv2_pct") val pv2Pct: Double,
    @SerializedName("days_included") val daysIncluded: Int,
    val series: List<SolarStringDay>
)

data class HourPrice(
    val time: String,
    @SerializedName("price_pln_per_kwh") val pricePlnPerKwh: Double
)

data class SalesDayItem(
    val date: String,
    @SerializedName("export_kwh") val exportKwh: Double,
    @SerializedName("revenue_pln") val revenuePln: Double
)

data class SalesPeriod(
    val kwh: Double,
    val pln: Double
)

data class PriceAlert(
    val day: String,
    val label: String,
    val ranges: List<String>,
    val negative: Boolean,
    @SerializedName("min_price") val minPrice: Double,
    val message: String
)

data class EnergySalesResponse(
    val source: String,
    @SerializedName("generated_at") val generatedAt: String,
    val prices: List<HourPrice>,
    val daily: List<SalesDayItem>,
    val today: SalesPeriod,
    val month: SalesPeriod,
    val year: SalesPeriod,
    val total: SalesPeriod,
    val alerts: List<PriceAlert>
)
