/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.signalservice.api

import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.signal.network.config.SignalProxy
import org.signal.network.config.SignalServiceConfiguration
import org.signal.network.config.SignalUrl
import org.signal.network.config.TrustStore
import org.signal.network.util.Tls12SocketFactory
import org.signal.network.util.TlsProxySocketFactory
import org.whispersystems.signalservice.internal.util.BlacklistingTrustManager
import org.whispersystems.signalservice.internal.util.Util
import java.security.KeyManagementException
import java.security.NoSuchAlgorithmException
import java.util.Optional
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * Select a a URL at random to use.
 */
fun <T : SignalUrl> Array<T>.chooseUrl(): T {
  return this[(Math.random() * size).toInt()]
}

/**
 * Create a preconfigured [OkHttpClient.Builder] with TLS pinning, restricted TLS connection specs,
 * optional custom DNS, optional Signal proxy, and network interceptors for this [SignalUrl].
 */
@JvmOverloads
fun SignalUrl.newOkHttpClientBuilder(
  interceptors: List<Interceptor>,
  dns: Optional<Dns>,
  proxy: Optional<SignalProxy>,
  trustStore: TrustStore = this.trustStore
): OkHttpClient.Builder {
  val (socketFactory, trustManager) = createTlsSocketFactory(trustStore)

  val builder = OkHttpClient.Builder()
    .sslSocketFactory(socketFactory, trustManager)
    .connectionSpecs(this.connectionSpecs.orElse(Util.immutableList(ConnectionSpec.RESTRICTED_TLS)))
    .dns(dns.orElse(Dns.SYSTEM))

  for (interceptor in interceptors) {
    builder.addInterceptor(interceptor)
  }

  if (proxy.isPresent) {
    val signalProxy = proxy.get()
    builder.socketFactory(TlsProxySocketFactory(signalProxy.host, signalProxy.port, dns))
  }

  return builder
}

/**
 * Build and configure an [OkHttpClient] as defined by the target [SignalUrl] and provided [configuration].
 */
fun <T : SignalUrl> T.buildOkHttpClient(configuration: SignalServiceConfiguration): OkHttpClient {
  return newOkHttpClientBuilder(
    interceptors = configuration.networkInterceptors,
    dns = configuration.dns,
    proxy = configuration.signalProxy
  )
    .retryOnConnectionFailure(false)
    .readTimeout(30, TimeUnit.SECONDS)
    .connectTimeout(30, TimeUnit.SECONDS)
    .build()
}

fun createTlsSocketFactory(trustStore: TrustStore): Pair<SSLSocketFactory, X509TrustManager> {
  return try {
    val context = SSLContext.getInstance("TLS")
    val trustManagers = BlacklistingTrustManager.createFor(trustStore)
    context.init(null, trustManagers, null)
    Tls12SocketFactory(context.socketFactory) to trustManagers[0] as X509TrustManager
  } catch (e: NoSuchAlgorithmException) {
    throw AssertionError(e)
  } catch (e: KeyManagementException) {
    throw AssertionError(e)
  }
}
