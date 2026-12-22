package com.example.deyemonitor.data

import android.os.Build
import com.example.deyemonitor.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import java.util.concurrent.TimeUnit

interface ApiService {
    @GET("api/v1/live")
    suspend fun getLiveStatus(): LiveStatus

    @GET("api/v1/stats/daily")
    suspend fun getDailyStats(@Query("date") dateStr: String): DailyStats

    @GET("api/v1/stats/summary")
    suspend fun getSummaryStats(
        @Query("from") fromDate: String,
        @Query("to") toDate: String
    ): SummaryStats

    @GET("api/v1/stats/solar-strings")
    suspend fun getSolarStrings(
        @Query("from") fromDate: String,
        @Query("to") toDate: String
    ): SolarStringsResponse

    @GET("api/v1/stats/hourly-power")
    suspend fun getHourlyPower(@Query("date") dateStr: String): HourlyPowerResponse

    @GET("api/v1/stats/monthly-production")
    suspend fun getMonthlyProduction(@Query("year") year: Int): MonthlyProductionResponse

    @GET("api/v1/advisor")
    suspend fun getAdvisor(): AdvisorResponse

    @GET("api/v1/charge-plan")
    suspend fun getChargePlan(): ChargePlanResponse

    @POST("api/v1/control/{command}")
    suspend fun sendControl(@Path("command", encoded = true) command: String): ControlStatus

    @GET("api/v1/diagnostics")
    suspend fun getDiagnostics(): DiagnosticsResponse

    @GET("api/v1/forecast")
    suspend fun getForecast(): ForecastResponse

    @GET("api/v1/alerts")
    suspend fun getAlerts(): AlertsResponse

    @GET("api/v1/battery/efficiency")
    suspend fun getBatteryEfficiency(
        @Query("from") fromDate: String? = null,
        @Query("to") toDate: String? = null
    ): BatteryEfficiencyResponse

    @GET("api/v1/battery/health")
    suspend fun getBatteryHealth(): BatteryHealthResponse

    @GET("api/v1/self-sufficiency")
    suspend fun getSelfSufficiency(): SelfSufficiencyResponse

    @GET("api/v1/battery/range")
    suspend fun getBatteryRange(): BatteryRangeResponse

    @GET("api/v1/energy-sales")
    suspend fun getEnergySales(): EnergySalesResponse

    @GET("api/v1/equipment/voltage")
    suspend fun getEquipmentVoltage(): VoltageResponse

    @Streaming
    @GET("api/v1/report/pdf")
    suspend fun getReportPdf(
        @Query("from") fromDate: String,
        @Query("to") toDate: String
    ): Response<ResponseBody>

    companion object {
        private const val DEVICE_LAN_IP = "192.168.1.199"
        private const val PORT = 8000
        private const val CONTROL_PATH = "/api/v1/control/"
        private const val CONTROL_TIMEOUT_S = 90
        private const val USE_REMOTE_URL = true
        private const val REMOTE_URL = "https://debian-server.tail8124e8.ts.net/"

        private val isEmulator: Boolean =
            Build.FINGERPRINT.startsWith("generic") ||
                Build.FINGERPRINT.contains("emulator") ||
                Build.PRODUCT.contains("sdk") ||
                Build.MODEL.contains("Emulator") ||
                Build.MODEL.contains("Android SDK")

        private val BASE_URL: String = when {
            USE_REMOTE_URL -> REMOTE_URL
            isEmulator -> "http://10.0.2.2:$PORT/"
            else -> "http://$DEVICE_LAN_IP:$PORT/"
        }

        private val authClient: OkHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                if (!chain.request().url.encodedPath.startsWith(CONTROL_PATH)) {
                    return@addInterceptor chain.proceed(chain.request())
                }
                chain.withReadTimeout(CONTROL_TIMEOUT_S, TimeUnit.SECONDS).proceed(
                    chain.request().newBuilder().header("X-Control-Token", BuildConfig.CONTROL_TOKEN).build()
                )
            }
            .addInterceptor { chain ->
                val request = chain.request()
                    .newBuilder()
                    .header("Authorization", "Bearer ${BuildConfig.API_TOKEN}")
                    .build()
                chain.proceed(request)
            }
            .build()

        fun create(): ApiService {
            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(authClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(ApiService::class.java)
        }
    }
}
