package com.example.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object IraqiEduRemoteClient {
    const val DEFAULT_BASE_URL = "http://10.0.2.2:8080/"

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }

    fun normalizeBaseUrl(rawUrl: String?): String {
        val trimmed = rawUrl.orEmpty().trim()
        if (trimmed.isBlank()) return DEFAULT_BASE_URL
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    fun createService(baseUrl: String = DEFAULT_BASE_URL): IraqiEduApiService {
        val safeUrl = runCatching { normalizeBaseUrl(baseUrl) }.getOrDefault(DEFAULT_BASE_URL)
        return runCatching {
            Retrofit.Builder()
                .baseUrl(safeUrl)
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(IraqiEduApiService::class.java)
        }.getOrElse {
            Retrofit.Builder()
                .baseUrl(DEFAULT_BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(IraqiEduApiService::class.java)
        }
    }
}
