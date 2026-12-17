package com.example.data.api

import android.content.Context
import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {
    private var currentUrl: String = ""
    private var apiService: ApiService? = null

    // ── Ngrok warning sahifasini bypass qilish ──────────
    private val ngrokInterceptor = Interceptor { chain ->
        val original: Request = chain.request()
        val request = original.newBuilder()
            .header("ngrok-skip-browser-warning", "true")
            .header("User-Agent", "PixGram-Android/1.0")
            .build()
        chain.proceed(request)
    }

    @Synchronized
    fun getService(context: Context): ApiService {
        val configuredUrl = getBaseUrl(context)

        if (apiService == null || currentUrl != configuredUrl) {
            currentUrl = configuredUrl
            Log.d("RetrofitClient", "URL o'rnatildi: $currentUrl")

            try {
                val moshi = Moshi.Builder()
                    .add(KotlinJsonAdapterFactory())
                    .build()

                val okHttpClient = OkHttpClient.Builder()
                    .addInterceptor(ngrokInterceptor)   // ← ngrok header
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(45, TimeUnit.SECONDS)
                    .writeTimeout(45, TimeUnit.SECONDS)  // images/voice notes need more time to upload
                    .build()

                val retrofit = Retrofit.Builder()
                    .baseUrl(sanitizeUrl(currentUrl))
                    .client(okHttpClient)
                    .addConverterFactory(MoshiConverterFactory.create(moshi))
                    .build()

                apiService = retrofit.create(ApiService::class.java)
                Log.d("RetrofitClient", "Retrofit tayyor: ${sanitizeUrl(currentUrl)}")

            } catch (e: Exception) {
                Log.e("RetrofitClient", "Retrofit yaratishda xato: $currentUrl", e)
                apiService = null
            }
        }

        return apiService ?: throw IllegalStateException("Retrofit API Service yaratib bo'lmadi")
    }

    fun getBaseUrl(context: Context): String {
        // 1. SharedPreferences da foydalanuvchi qo'lda kiritgan URL bor?
        val prefs = context.getSharedPreferences("pixgram_network_prefs", Context.MODE_PRIVATE)
        val isCustom = prefs.getBoolean("is_custom_url", false)
        val saved = prefs.getString("server_url", null)

        if (isCustom && !saved.isNullOrEmpty()) {
            Log.d("RetrofitClient", "SharedPreferences URL: $saved")
            return saved
        }

        // 2. assets/server_url.txt faylidan o'qi
        val assetUrl = try {
            context.assets.open("server_url.txt")
                .bufferedReader()
                .readText()
                .trim()
        } catch (e: Exception) {
            ""
        }

        if (assetUrl.isNotEmpty()) {
            // Asset URL o'zgargan bo'lsa — prefs ni yangilash
            val lastSeen = prefs.getString("last_seen_asset_url", "")
            if (assetUrl != lastSeen) {
                prefs.edit()
                    .putString("server_url", assetUrl)
                    .putString("last_seen_asset_url", assetUrl)
                    .putBoolean("is_custom_url", false)
                    .apply()
            }
            Log.d("RetrofitClient", "Asset URL: $assetUrl")
            return assetUrl
        }

        // 3. Oldin saqlangan URL
        if (!saved.isNullOrEmpty()) {
            Log.d("RetrofitClient", "Saqlangan URL: $saved")
            return saved
        }

        // 4. Default
        Log.w("RetrofitClient", "URL topilmadi, localhost ishlatiladi")
        return "http://localhost:8000"
    }

    fun sanitizeUrl(url: String): String {
        var clean = url.trim()
        if (clean.isEmpty()) return "http://localhost:8000/"
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            clean = "https://$clean"   // ngrok https bo'ladi
        }
        if (!clean.endsWith("/")) clean = "$clean/"
        return clean
    }

    // Settings ekranidan URL o'zgartirish uchun
    fun updateBaseUrl(context: Context, url: String) {
        context.getSharedPreferences("pixgram_network_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("server_url", url.trim())
            .putBoolean("is_custom_url", true)
            .apply()
        // Eski service ni bekor qilish — keyingi getService() yangi URL bilan qayta yaratadi
        apiService = null
        currentUrl = ""
        Log.d("RetrofitClient", "URL yangilandi: $url")
    }

    // URL ni reset qilish (assets ga qaytish)
    fun resetToAssetUrl(context: Context) {
        context.getSharedPreferences("pixgram_network_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("is_custom_url", false)
            .remove("server_url")
            .apply()
        apiService = null
        currentUrl = ""
    }
}