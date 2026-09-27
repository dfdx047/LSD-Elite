package com.dfdx047.lsdelite.security

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import java.security.MessageDigest
import java.security.cert.X509Certificate
import android.util.Base64

/**
 * Utility that verifies the app's signing certificate at startup.
 *
 * The expected hash should be filled in the companion object constant.
 * If the hash does not match, a warning is logged and you may choose to disable
 * paid features or abort the operation.
 */
object SignatureVerifier {
    private const val TAG = "SignatureVerifier"
    // TODO: Set this to the SHA-256 hash (hex) of the release signing certificate.
    private const val EXPECTED_HASH = ""

    fun isValidSignature(context: Context): Boolean {
        if (EXPECTED_HASH.isEmpty()) {
            Log.w(TAG, "Expected hash not set – skipping verification")
            return true
        }
        return try {
            val packageInfo = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            val signingInfo = packageInfo.signingInfo
            if (signingInfo == null) {
                Log.w(TAG, "No signing info found")
                return false
            }
            if (signingInfo.apkContentsSigners.isNullOrEmpty()) {
                Log.w(TAG, "No signing certificate found")
                return false
            }
            val certificate = signingInfo.apkContentsSigners!![0] as X509Certificate
            val encoded = certificate.encoded
            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(encoded)
            val hash = hashBytes.joinToString("") { "%02x".format(it) }
            if (hash.equals(EXPECTED_HASH, ignoreCase = true)) {
                true
            } else {
                Log.w(TAG, "Signing hash mismatch. Expected $EXPECTED_HASH but got $hash")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to verify signature", e)
            false
        }
    }
}