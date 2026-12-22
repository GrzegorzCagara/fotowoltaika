package com.example.deyemonitor.data

import com.google.gson.annotations.SerializedName

data class LiveStatus(
    val timestamp: String?,
    val stale: Boolean = false,
    @SerializedName("age_seconds") val ageSeconds: Long? = null,
    @SerializedName("pv1_power") val pv1Power: Double,
    @SerializedName("pv2_power") val pv2Power: Double,
    @SerializedName("total_pv_power") val totalPvPower: Double,
    @SerializedName("battery_power") val batteryPower: Double,
    @SerializedName("grid_power") val gridPower: Double,
    @SerializedName("house_power") val housePower: Double,
    val soc: Double,
    @SerializedName("battery_temp") val batteryTemp: Double?,
    @SerializedName("inverter_temp") val inverterTemp: Double?,
    @SerializedName("tariff_zone") val tariffZone: String
)

data class DailyStats(
    val date: String,
    @SerializedName("pv_kwh") val pvKwh: Double,
    @SerializedName("battery_charge_kwh") val batteryChargeKwh: Double,
    @SerializedName("battery_discharge_kwh") val batteryDischargeKwh: Double,
    @SerializedName("battery_efficiency_pct") val batteryEfficiencyPct: Double?,
    @SerializedName("battery_dc_efficiency_pct") val batteryDcEfficiencyPct: Double? = null,
    @SerializedName("battery_losses_kwh") val batteryLossesKwh: Double,
    @SerializedName("inverter_losses_kwh") val inverterLossesKwh: Double = 0.0,
    @SerializedName("inverter_efficiency_pct") val inverterEfficiencyPct: Double = 0.0,
    @SerializedName("inverter_input_kwh") val inverterInputKwh: Double = 0.0,
    @SerializedName("inverter_output_kwh") val inverterOutputKwh: Double = 0.0,
    @SerializedName("inverter_metrics_available") val inverterMetricsAvailable: Boolean = false,
    @SerializedName("grid_export_kwh") val gridExportKwh: Double,
    @SerializedName("grid_import_t1_kwh") val gridImportT1Kwh: Double,
    @SerializedName("grid_import_t2_kwh") val gridImportT2Kwh: Double,
    @SerializedName("grid_battery_charge_t1_kwh") val gridBatteryChargeT1Kwh: Double = 0.0,
    @SerializedName("grid_battery_charge_t2_kwh") val gridBatteryChargeT2Kwh: Double = 0.0,
    @SerializedName("grid_battery_charge_kwh") val gridBatteryChargeKwh: Double = 0.0,
    @SerializedName("battery_from_grid_kwh") val batteryFromGridKwh: Double = 0.0,
    @SerializedName("battery_from_pv_kwh") val batteryFromPvKwh: Double = 0.0,
    @SerializedName("battery_ac_kwh") val batteryAcKwh: Double = 0.0,
    @SerializedName("house_grid_import_kwh") val houseGridImportKwh: Double = 0.0,
    @SerializedName("grid_battery_losses_kwh") val gridBatteryLossesKwh: Double = 0.0,
    @SerializedName("house_consumption_kwh") val houseConsumptionKwh: Double,
    @SerializedName("cost_t1_pln") val costT1Pln: Double,
    @SerializedName("cost_t2_pln") val costT2Pln: Double,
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
    @SerializedName("battery_efficiency_pct") val batteryEfficiencyPct: Double?,
    @SerializedName("battery_dc_efficiency_pct") val batteryDcEfficiencyPct: Double? = null,
    @SerializedName("battery_losses_kwh") val batteryLossesKwh: Double,
    @SerializedName("inverter_losses_kwh") val inverterLossesKwh: Double = 0.0,
    @SerializedName("inverter_efficiency_pct") val inverterEfficiencyPct: Double = 0.0,
    @SerializedName("inverter_input_kwh") val inverterInputKwh: Double = 0.0,
    @SerializedName("inverter_output_kwh") val inverterOutputKwh: Double = 0.0,
    @SerializedName("inverter_metrics_available") val inverterMetricsAvailable: Boolean = false,
    @SerializedName("inverter_days") val inverterDays: Int = 0,
    @SerializedName("inverter_measured_days") val inverterMeasuredDays: Int = 0,
    @SerializedName("grid_export_kwh") val gridExportKwh: Double,
    @SerializedName("grid_import_t1_kwh") val gridImportT1Kwh: Double,
    @SerializedName("grid_import_t2_kwh") val gridImportT2Kwh: Double,
    @SerializedName("grid_battery_charge_t1_kwh") val gridBatteryChargeT1Kwh: Double = 0.0,
    @SerializedName("grid_battery_charge_t2_kwh") val gridBatteryChargeT2Kwh: Double = 0.0,
    @SerializedName("grid_battery_charge_kwh") val gridBatteryChargeKwh: Double = 0.0,
    @SerializedName("battery_from_grid_kwh") val batteryFromGridKwh: Double = 0.0,
    @SerializedName("battery_from_pv_kwh") val batteryFromPvKwh: Double = 0.0,
    @SerializedName("battery_ac_kwh") val batteryAcKwh: Double = 0.0,
    @SerializedName("house_grid_import_kwh") val houseGridImportKwh: Double = 0.0,
    @SerializedName("grid_battery_losses_kwh") val gridBatteryLossesKwh: Double = 0.0,
    @SerializedName("house_consumption_kwh") val houseConsumptionKwh: Double,
    @SerializedName("cost_t1_pln") val costT1Pln: Double,
    @SerializedName("cost_t2_pln") val costT2Pln: Double,
    @SerializedName("cost_g12w_pln") val costG12wPln: Double,
    @SerializedName("cost_g11_pln") val costG11Pln: Double,
    @SerializedName("period_savings_pln") val periodSavingsPln: Double,
    @SerializedName("export_value_pln") val exportValuePln: Double? = null
)

data class BatteryEfficiencyResponse(
    @SerializedName("total_charged_kwh") val totalChargedKwh: Double,
    @SerializedName("total_discharged_kwh") val totalDischargedKwh: Double,
    @SerializedName("battery_efficiency_pct") val batteryEfficiencyPct: Double?,
    @SerializedName("battery_dc_efficiency_pct") val batteryDcEfficiencyPct: Double? = null,
    @SerializedName("battery_losses_kwh") val batteryLossesKwh: Double,
    @SerializedName("records_count") val recordsCount: Int
)

data class AdvisorResponse(
    @SerializedName("should_charge") val shouldCharge: Boolean,
    val recommendation: String,
    @SerializedName("tomorrow_pv_kwh") val tomorrowPvKwh: Double? = null,
    @SerializedName("tomorrow_uv_max") val tomorrowUvMax: Double? = null,
    @SerializedName("current_soc") val currentSoc: Double
)

data class ChargePlanResponse(
    val available: Boolean = false,
    @SerializedName("dry_run") val dryRun: Boolean = true,
    val slots: List<ChargeSlot> = emptyList(),
    val comparison: PlanComparison? = null,
    val control: ControlStatus? = null
)

data class ControlStatus(
    val mode: String = "off",
    val probed: Boolean = false,
    val override: String? = null,
    @SerializedName("last_write_at") val lastWriteAt: String? = null,
    val error: String? = null
)

data class ApiError(val detail: String? = null)

enum class ControlCommand(val path: String) {
    ENABLE("mode/auto"),
    DISABLE("mode/off"),
    CHARGE_NOW("override/charge"),
    HOLD("override/hold"),
    FOLLOW_PLAN("override/plan")
}

data class ChargeSlot(
    val start: String,
    val end: String,
    val zone: String,
    val mode: String,
    @SerializedName("target_soc") val targetSoc: Int,
    @SerializedName("expected_end_soc") val expectedEndSoc: Int
)

data class PlanComparison(
    val hours: Int = 0,
    val since: String? = null,
    @SerializedName("saved_pln") val savedPln: Double = 0.0,
    @SerializedName("real_t1_kwh") val realT1Kwh: Double = 0.0,
    @SerializedName("planned_t1_kwh") val plannedT1Kwh: Double = 0.0
)

data class DiagnosticsResponse(
    val warnings: List<String>,
    @SerializedName("estimated_cycles") val estimatedCycles: Double,
    @SerializedName("estimated_soh") val estimatedSoh: Double,
    @SerializedName("inverter_temp") val inverterTemp: Double?,
    @SerializedName("battery_temp") val batteryTemp: Double?
)

data class BatteryHealthResponse(
    @SerializedName("capacity_kwh") val capacityKwh: Double,
    @SerializedName("total_discharged_kwh") val totalDischargedKwh: Double,
    @SerializedName("weighted_discharged_kwh") val weightedDischargedKwh: Double,
    @SerializedName("actual_cycles") val actualCycles: Double,
    @SerializedName("weighted_cycles") val weightedCycles: Double,
    @SerializedName("estimated_soh_percent") val estimatedSohPercent: Double,
    val harsh: BatteryHarshMinutes? = null,
    val daily: List<BatteryHealthDay> = emptyList()
)

data class BatteryHarshMinutes(
    @SerializedName("low_temp_min") val lowTempMin: Double,
    @SerializedName("high_temp_min") val highTempMin: Double,
    @SerializedName("charge_cold_min") val chargeColdMin: Double,
    @SerializedName("high_crate_min") val highCrateMin: Double
)

data class BatteryHealthDay(
    val date: String,
    @SerializedName("discharge_kwh") val dischargeKwh: Double,
    @SerializedName("weighted_kwh") val weightedKwh: Double,
    @SerializedName("soh_percent") val sohPercent: Double,
    @SerializedName("low_temp_min") val lowTempMin: Double,
    @SerializedName("high_temp_min") val highTempMin: Double,
    @SerializedName("charge_cold_min") val chargeColdMin: Double,
    @SerializedName("high_crate_min") val highCrateMin: Double,
    @SerializedName("temp_min") val tempMin: Double,
    @SerializedName("temp_max") val tempMax: Double,
    @SerializedName("temp_avg") val tempAvg: Double?
)

data class ForecastItem(
    val time: String,
    @SerializedName("radiation_w_m2") val radiationWpM2: Double,
    @SerializedName("forecast_pv1_south_w") val forecastPv1SouthW: Double,
    @SerializedName("forecast_pv2_west_w") val forecastPv2WestW: Double,
    @SerializedName("forecast_total_w") val forecastTotalW: Double,
    @SerializedName("actual_w") val actualW: Double? = null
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

data class HourlyPowerItem(
    val hour: Int,
    @SerializedName("production_w") val productionW: Double,
    @SerializedName("consumption_w") val consumptionW: Double
)

data class HourlyPowerResponse(
    val date: String,
    val series: List<HourlyPowerItem>,
    @SerializedName("pv_kwh") val pvKwh: Double,
    @SerializedName("consumption_kwh") val consumptionKwh: Double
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

data class MonthlyProductionMonth(
    val month: Int,
    @SerializedName("pv_kwh") val pvKwh: Double,
    @SerializedName("pv1_kwh") val pv1Kwh: Double,
    @SerializedName("pv2_kwh") val pv2Kwh: Double
)

data class MonthlyProductionResponse(
    val year: Int,
    @SerializedName("total_kwh") val totalKwh: Double,
    val series: List<MonthlyProductionMonth>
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
    val alerts: List<PriceAlert>,
    @SerializedName("tariff_zones") val tariffZones: Map<String, List<String>>? = null
)

data class VoltagePoint(
    val time: String,
    val l1: Double? = null,
    val l2: Double? = null,
    val l3: Double? = null,
    val avg: Double? = null,
    @SerializedName("max") val max: Double? = null,
    val voltage: Double? = null
)

data class VoltageLosses(
    val kwh: Double,
    val pln: Double,
    val estimated: Boolean
)

data class FuseGuardStatus(
    val status: String,
    val active: Boolean,
    @SerializedName("today_count") val todayCount: Int,
    @SerializedName("last_event_time") val lastEventTime: String?
)

data class VoltageLossDay(
    val date: String,
    val kwh: Double
)

data class VoltageMonthStats(
    val period: String,
    @SerializedName("sum_kwh") val sumKwh: Double,
    @SerializedName("sum_pln") val sumPln: Double,
    val episodes: Int,
    @SerializedName("days_with_events") val daysWithEvents: Int,
    val series: List<VoltageLossDay>,
    val estimated: Boolean
)

data class VoltageResponse(
    val latest: VoltagePoint?,
    val status: String,
    @SerializedName("today_max") val todayMax: VoltagePoint?,
    val series: List<VoltagePoint>,
    @SerializedName("overvoltage_seconds") val overvoltageSeconds: Int,
    val losses: VoltageLosses?,
    @SerializedName("fuse_guard") val fuseGuard: FuseGuardStatus?,
    val month: VoltageMonthStats? = null
)
