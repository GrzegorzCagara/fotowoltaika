package com.example.deyemonitor.data

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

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

    @GET("api/v1/advisor")
    suspend fun getAdvisor(): AdvisorResponse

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

    @GET("api/v1/self-sufficiency")
    suspend fun getSelfSufficiency(): SelfSufficiencyResponse

    @GET("api/v1/battery/range")
    suspend fun getBatteryRange(): BatteryRangeResponse

    companion object {
        private const val BASE_URL = "http://10.0.2.2:8000/"

        fun create(): ApiService {
            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(ApiService::class.java)
        }
    }
}
