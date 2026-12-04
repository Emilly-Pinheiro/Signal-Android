package org.thoughtcrime.securesms.payments;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.RawRes;

import com.mobilecoin.lib.ClientConfig;
import com.mobilecoin.lib.exceptions.AttestationException;

import org.signal.core.util.Base64;
import org.signal.network.api.PaymentsApi;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.whispersystems.signalservice.api.NetworkResultUtil;
import org.whispersystems.signalservice.internal.push.AuthCredentials;

import java.io.IOException;
import java.io.InputStream;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Parameterized MobileCoin network configuration shared by MainNet and TestNet environments.
 */
public class MobileCoinConfig {

  private static final String[] HARDENING_ADVISORIES = new String[] { "INTEL-SA-00334", "INTEL-SA-00615", "INTEL-SA-00657" };

  private final PaymentsApi     paymentsApi;
  private final List<String>    consensusUrls;
  private final String          fogUrl;
  private final String          fogReportUrl;
  private final String          fogAuthoritySpkiBase64;
  private final ServiceConfig[] serviceConfigs;

  private MobileCoinConfig(@NonNull PaymentsApi paymentsApi,
                           @NonNull List<String> consensusUrls,
                           @NonNull String fogUrl,
                           @NonNull String fogReportUrl,
                           @NonNull String fogAuthoritySpkiBase64,
                           @NonNull ServiceConfig[] serviceConfigs)
  {
    this.paymentsApi            = paymentsApi;
    this.consensusUrls          = consensusUrls;
    this.fogUrl                 = fogUrl;
    this.fogReportUrl           = fogReportUrl;
    this.fogAuthoritySpkiBase64 = fogAuthoritySpkiBase64;
    this.serviceConfigs         = serviceConfigs;
  }

  @NonNull List<Uri> getConsensusUris() {
    Uri[] uris = new Uri[consensusUrls.size()];
    for (int i = 0; i < consensusUrls.size(); i++) {
      uris[i] = Uri.parse(consensusUrls.get(i));
    }
    return Arrays.asList(uris);
  }

  @NonNull Uri getFogUri() {
    return Uri.parse(fogUrl);
  }

  @NonNull Uri getFogReportUri() {
    return Uri.parse(fogReportUrl);
  }

  @NonNull byte[] getFogAuthoritySpki() {
    return Base64.decodeOrThrow(fogAuthoritySpkiBase64);
  }

  @NonNull AuthCredentials getAuth() throws IOException {
    return NetworkResultUtil.toBasicLegacy(paymentsApi.getAuthorization());
  }

  @NonNull ClientConfig getConfig() {
    try {
      Set<X509Certificate> trustRoots      = getTrustRoots(R.raw.signal_mobilecoin_authority);
      ClientConfig         config          = new ClientConfig();
      VerifierFactory      verifierFactory = new VerifierFactory(serviceConfigs);

      config.logAdapter = new MobileCoinLogAdapter();
      config.fogView    = new ClientConfig.Service().withTrustRoots(trustRoots)
                                                    .withVerifier(verifierFactory.createViewVerifier());
      config.fogLedger  = new ClientConfig.Service().withTrustRoots(trustRoots)
                                                    .withVerifier(verifierFactory.createLedgerVerifier());
      config.consensus  = new ClientConfig.Service().withTrustRoots(trustRoots)
                                                    .withVerifier(verifierFactory.createConsensusVerifier());
      config.report     = new ClientConfig.Service().withVerifier(verifierFactory.createReportVerifier());

      return config;
    } catch (AttestationException ex) {
      throw new IllegalStateException();
    }
  }

  public static MobileCoinConfig getTestNet(@NonNull PaymentsApi paymentsApi) {
    return new MobileCoinConfig(
        paymentsApi,
        Arrays.asList(
            "mc://node1.consensus.mob.staging.namda.net",
            "mc://node2.consensus.mob.staging.namda.net"
        ),
        "fog://fog.test.mobilecoin.com",
        "fog://fog-rpt-stg.namda.net",
        "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAoCMq8nnjTq5EEQ4EI7yrABL9P4y4h1P/h0DepWgXx+w/fywcfRSZINxbaMpvcV3uSJayExrpV1KmaS2wfASeYhSj+rEzAm0XUOw3Q94NOx5A/dOQag/d1SS6/QpF3PQYZTULnRFetmM4yzEnXsXcWtzEu0hh02wYJbLeAq4CCcPTPe2qckrbUP9sD18/KOzzNeypF4p5dQ2m/ezfxtgaLvdUMVDVIAs2v9a5iu6ce4bIcwTIUXgX0w3+UKRx8zqowc3HIqo9yeaGn4ZOwQHvAJZecPmb2pH1nK+BtDUvHpvf+Y3/NJxwh+IPp6Ef8aoUxs2g5oIBZ3Q31fjS2Bh2gmwoVooyytEysPAHvRPVBxXxLi36WpKfk1Vq8K7cgYh3IraOkH2/l2Pyi8EYYFkWsLYofYogaiPzVoq2ZdcizfoJWIYei5mgq+8m0ZKZYLebK1i2GdseBJNIbSt3wCNXZxyN6uqFHOCB29gmA5cbKvs/j9mDz64PJe9LCanqcDQV1U5l9dt9UdmUt7Ab1PjBtoIFaP+u473Z0hmZdCgAivuiBMMYMqt2V2EIw4IXLASE3roLOYp0p7h0IQHb+lVIuEl0ZmwAI30ZmzgcWc7RBeWD1/zNt55zzhfPRLx/DfDY5Kdp6oFHWMvI2r1/oZkdhjFp7pV6qrl7vOyR5QqmuRkCAwEAAQ==",
        new ServiceConfig[] {
            // ~May 9, 2024
            new ServiceConfig(
                "ae7930646f37e026806087d2a3725d3f6d75a8e989fb320e6ecb258eb829057a",
                "4a5daa23db5efa4b18071291cfa24a808f58fb0cedce7da5de804b011e87cfde",
                "065b1e17e95f2c356d4d071d434cea7eb6b95bc797f94954146736efd47057a7",
                "44de03c2ba34c303e6417480644f9796161eacbe5af4f2092e413b4ebf5ccf6a",
                HARDENING_ADVISORIES
            ),
            // ~July 8, 2025
            new ServiceConfig(
                "b31e1d01939df31d51855317eed5ab7be4e7c77bf13d51230e38c3f5cb9af332",
                "0578f62dd30d92e31cb8d2df8e84ca216aaf12a5ffdea011042282b53a9e9a7a",
                "3892a844d9ed7dd0f41027a43910935429bd36d82cc8dc1db2aba98ba7929dd1",
                "57f5ba050d15d3e9c1cf19222e44a370fb64d8a683c9b33f3d433699ca2d58f2",
                HARDENING_ADVISORIES
            )
        }
    );
  }

  public static MobileCoinConfig getMainNet(@NonNull PaymentsApi paymentsApi) {
    return new MobileCoinConfig(
        paymentsApi,
        Arrays.asList(
            "mc://node1.consensus.mob.production.namda.net",
            "mc://node2.consensus.mob.production.namda.net"
        ),
        "fog://fog.prod.mobilecoinww.com",
        "fog://fog-rpt-prd.namda.net",
        "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAxaNIOgcoQtq0S64dFVha\n"
        + "6rn0hDv/ec+W0cKRdFKygiyp5xuWdW3YKVAkK1PPgSDD2dwmMN/1xcGWrPMqezx1\n"
        + "h1xCzbr7HL7XvLyFyoiMB2JYd7aoIuGIbHpCOlpm8ulVnkOX7BNuo0Hi2F0AAHyT\n"
        + "PwmtVMt6RZmae1Z/Pl2I06+GgWN6vufV7jcjiLT3yQPsn1kVSj+DYCf3zq+1sCkn\n"
        + "KIvoRPMdQh9Vi3I/fqNXz00DSB7lt3v5/FQ6sPbjljqdGD/qUl4xKRW+EoDLlAUf\n"
        + "zahomQOLXVAlxcws3Ua5cZUhaJi6U5jVfw5Ng2N7FwX/D5oX82r9o3xcFqhWpGnf\n"
        + "SxSrAudv1X7WskXomKhUzMl/0exWpcJbdrQWB/qshzi9Et7HEDNY+xEDiwGiikj5\n"
        + "f0Lb+QA4mBMlAhY/cmWec8NKi1gf3Dmubh6c3sNteb9OpZ/irA3AfE8jI37K1rve\n"
        + "zDI8kbNtmYgvyhfz0lZzRT2WAfffiTe565rJglvKa8rh8eszKk2HC9DyxUb/TcyL\n"
        + "/OjGhe2fDYO2t6brAXCqjPZAEkVJq3I30NmnPdE19SQeP7wuaUIb3U7MGxoZC/Nu\n"
        + "JoxZh8svvZ8cyqVjG+dOQ6/UfrFY0jiswT8AsrfqBis/ZV5EFukZr+zbPtg2MH0H\n"
        + "3tSJ14BCLduvc7FY6lAZmOcCAwEAAQ==",
        new ServiceConfig[] {
            // ~May 9, 2024
            new ServiceConfig(
                "82c14d06951a2168763c8ddb9c34174f7d2059564146650661da26ab62224b8a",
                "34881106254a626842fa8557e27d07cdf863083e9e6f888d5a492a456720916f",
                "2494f1542f30a6962707d0bf2aa6c8c08d7bed35668c9db1e5c61d863a0176d1",
                "2f542dcd8f682b72e8921d87e06637c16f4aa4da27dce55b561335326731fa73",
                HARDENING_ADVISORIES
            ),
            // ~Jul 20, 2025
            new ServiceConfig(
                "b7b40b173c6e42db3d4ab54b8080440238726581ab2f4235e27c1475cf494592",
                "0578f62dd30d92e31cb8d2df8e84ca216aaf12a5ffdea011042282b53a9e9a7a",
                "3892a844d9ed7dd0f41027a43910935429bd36d82cc8dc1db2aba98ba7929dd1",
                "57f5ba050d15d3e9c1cf19222e44a370fb64d8a683c9b33f3d433699ca2d58f2",
                HARDENING_ADVISORIES
            )
        }
    );
  }

  protected static Set<X509Certificate> getTrustRoots(@RawRes int pemResource) {
    try (InputStream inputStream = AppDependencies.getApplication().getResources().openRawResource(pemResource)) {
      Collection<? extends Certificate> certificates = CertificateFactory.getInstance("X.509")
                                                                         .generateCertificates(inputStream);

      HashSet<X509Certificate> x509Certificates = new HashSet<>(certificates.size());
      for (Certificate c : certificates) {
        x509Certificates.add((X509Certificate) c);
      }

      return x509Certificates;
    } catch (IOException | CertificateException e) {
      throw new AssertionError(e);
    }
  }
}
