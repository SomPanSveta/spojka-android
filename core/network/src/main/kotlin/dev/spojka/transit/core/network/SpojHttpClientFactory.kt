package dev.spojka.transit.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

object SpojHttpClientFactory {

    val defaultJson: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun create(
        engine: HttpClientEngine? = null,
        json: Json = defaultJson,
        userAgent: String = "SpojkaTransitAndroid/1.0",
    ): HttpClient {
        val block: io.ktor.client.HttpClientConfig<*>.() -> Unit = {
            install(ContentNegotiation) {
                json(json)
            }
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 60_000
                requestTimeoutMillis = 180_000
            }
            install(DefaultRequest) {
                header(HttpHeaders.UserAgent, userAgent)
                // Ktor's ContentNegotiation appends Accept: application/json; including */*
                // prevents strict servers (e.g. Microsoft IIS serving KORDIS gtfsReal.dat)
                // from rejecting binary/protobuf/ZIP/HTML requests with HTTP 406 Not Acceptable.
                header(HttpHeaders.Accept, "*/*")
            }
            followRedirects = true
        }

        return if (engine != null) {
            HttpClient(engine, block)
        } else {
            HttpClient(OkHttp) {
                engine {
                    config {
                        connectTimeout(15, TimeUnit.SECONDS)
                        readTimeout(60, TimeUnit.SECONDS)
                        writeTimeout(30, TimeUnit.SECONDS)
                        followRedirects(true)
                        followSslRedirects(true)
                    }
                }
                block()
            }
        }
    }
}
