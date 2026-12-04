/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.network.api

import kotlinx.serialization.Serializable
import org.signal.core.util.serialization.ByteArrayToBase64Serializer
import org.signal.core.util.serialization.ECPublicKeyToBase64Serializer
import org.signal.core.util.serialization.KEMPublicKeyToBase64Serializer
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.kem.KEMPublicKey

/**
 * Shared serializable DTO for a signed EC prekey exchanged with Signal REST/WebSocket endpoints.
 */
@Serializable
class SignedPreKeyEntity(
  val keyId: Long,
  @Serializable(with = ECPublicKeyToBase64Serializer::class)
  val publicKey: ECPublicKey,
  @Serializable(with = ByteArrayToBase64Serializer::class)
  val signature: ByteArray
)

/**
 * Shared serializable DTO for a signed Kyber/KEM prekey exchanged with Signal REST/WebSocket endpoints.
 */
@Serializable
class KyberPreKeyEntity(
  val keyId: Long,
  @Serializable(with = KEMPublicKeyToBase64Serializer::class)
  val publicKey: KEMPublicKey,
  @Serializable(with = ByteArrayToBase64Serializer::class)
  val signature: ByteArray
)
