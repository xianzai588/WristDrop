package com.band7.installer.protocol

import java.security.SecureRandom

/**
 * Pure-Kotlin state machine for the Huami 2021 ECDH (NIST B-163) + AES-128 auth handshake.
 *
 * Unlike the original Suiteki implementation, [masterAuthKey] is kept immutable so re-auth
 * always succeeds cleanly after a disconnect or 0x10 0xD2 0x03 error.
 */
class Huami2021Auth(
    authKeyHex: String,
    private val random: SecureRandom = SecureRandom()
) {
    val masterAuthKey: ByteArray = ByteUtils.parseAuthKeyBytes(authKeyHex)

    private var privateKey: ByteArray = ByteArray(24)
    private var sessionKey: ByteArray? = null
    private var initialSeqNr: Int = 0

    sealed class StepResult {
        data class SendVerify(
            val payload: ByteArray,
            val sessionKey: ByteArray,
            val initialSeqNr: Int
        ) : StepResult()

        data class Authenticated(
            val sessionKey: ByteArray,
            val initialSeqNr: Int
        ) : StepResult()

        data class Failed(val reason: String) : StepResult()
        data object Ignored : StepResult()
    }

    /**
     * Generates a fresh ephemeral NIST B-163 key pair and builds step 1 command for endpoint 0x0082.
     */
    fun startHandshake(explicitPrivateKey: ByteArray? = null): ByteArray {
        privateKey = if (explicitPrivateKey != null) {
            require(explicitPrivateKey.size == EcdhB163.PRIVATE_KEY_SIZE)
            explicitPrivateKey.copyOf()
        } else {
            ByteArray(EcdhB163.PRIVATE_KEY_SIZE).also { random.nextBytes(it) }
        }
        val publicKey = EcdhB163.generatePublicKey(privateKey)
        val cmd = ByteArray(4 + EcdhB163.PUBLIC_KEY_SIZE)
        cmd[0] = 0x04
        cmd[1] = 0x02
        cmd[2] = 0x00
        cmd[3] = 0x02
        System.arraycopy(publicKey, 0, cmd, 4, EcdhB163.PUBLIC_KEY_SIZE)
        return cmd
    }

    /**
     * Processes a decoded payload from endpoint [HuamiConstants.ENDPOINT_AUTH] (0x0082).
     */
    fun handleAuthPayload(payload: ByteArray): StepResult {
        if (payload.size < 3 || payload[0] != 0x10.toByte()) return StepResult.Ignored

        val cmd = payload[1].toInt() and 0xFF
        val status = payload[2].toInt() and 0xFF

        return when (cmd) {
            0x04 -> {
                if (status != 0x01) {
                    return StepResult.Failed("手环拒绝公钥交换 (状态码: 0x${String.format(java.util.Locale.US, "%02X", status)})")
                }
                if (payload.size < 3 + 16 + EcdhB163.PUBLIC_KEY_SIZE) {
                    return StepResult.Failed("公钥交换响应长度异常: ${payload.size}")
                }
                val remoteRandom = payload.copyOfRange(3, 19)
                val remotePubKey = payload.copyOfRange(19, 19 + EcdhB163.PUBLIC_KEY_SIZE)

                val shared = try {
                    EcdhB163.generateSharedSecret(privateKey, remotePubKey)
                } catch (e: IllegalArgumentException) {
                    return StepResult.Failed("手环返回的公钥无效: ${e.message ?: "ECDH 校验失败"}")
                }
                val seqNr = ByteUtils.readUint32Le(shared, 0)
                val derivedSessionKey = ByteArray(16) { i ->
                    (shared[i + 8].toInt() xor masterAuthKey[i].toInt()).toByte()
                }

                initialSeqNr = seqNr
                sessionKey = derivedSessionKey

                val enc1 = AesCrypto.encryptEcbNoPadding(remoteRandom, masterAuthKey)
                val enc2 = AesCrypto.encryptEcbNoPadding(remoteRandom, derivedSessionKey)

                val verifyCmd = ByteArray(33)
                verifyCmd[0] = 0x05
                System.arraycopy(enc1, 0, verifyCmd, 1, 16)
                System.arraycopy(enc2, 0, verifyCmd, 17, 16)

                StepResult.SendVerify(
                    payload = verifyCmd,
                    sessionKey = derivedSessionKey.copyOf(),
                    initialSeqNr = seqNr
                )
            }

            0x05 -> {
                if (status == 0x01) {
                    val key = sessionKey ?: return StepResult.Failed("缺少会话密钥")
                    StepResult.Authenticated(
                        sessionKey = key.copyOf(),
                        initialSeqNr = initialSeqNr
                    )
                } else {
                    StepResult.Failed("AuthKey 校验失败，请确认密钥与当前手环匹配 (状态码: 0x${String.format(java.util.Locale.US, "%02X", status)})")
                }
            }

            else -> StepResult.Ignored
        }
    }

    fun getCurrentSessionKey(): ByteArray? = sessionKey?.copyOf()
}
