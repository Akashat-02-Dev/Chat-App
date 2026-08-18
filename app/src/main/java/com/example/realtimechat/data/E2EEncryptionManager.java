package com.example.realtimechat.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import com.google.firebase.firestore.SetOptions;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class E2EEncryptionManager {
    private static final String TAG = "E2EEncryptionManager";
    private static final String PREF_NAME = "e2ee_keys";
    private static final String KEY_PRIVATE = "private_key";
    private static final String KEY_PUBLIC = "public_key";
    private static final String KEY_UPLOADED = "key_uploaded";

    private E2EEncryptionManager() {
    }

    public static SharedPreferences getSecurePrefs(Context context) {
        try {
            androidx.security.crypto.MasterKey masterKey = new androidx.security.crypto.MasterKey.Builder(context)
                    .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM)
                    .build();

            return androidx.security.crypto.EncryptedSharedPreferences.create(
                    context,
                    PREF_NAME,
                    masterKey,
                    androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (Exception e) {
            Log.e(TAG, "Failed to create EncryptedSharedPreferences, falling back", e);
            return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        }
    }

    public static void ensureKeysGeneratedAndUploaded(Context context, String uid) {
        if (uid == null) return;
        SharedPreferences prefs = getSecurePrefs(context);
        String privStr = prefs.getString(KEY_PRIVATE, null);
        String pubStr = prefs.getString(KEY_PUBLIC, null);
        boolean uploaded = prefs.getBoolean(KEY_UPLOADED, false);

        if (privStr == null || pubStr == null) {
            try {
                KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
                kpg.initialize(256);
                KeyPair kp = kpg.generateKeyPair();

                pubStr = Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP);
                privStr = Base64.encodeToString(kp.getPrivate().getEncoded(), Base64.NO_WRAP);

                prefs.edit()
                        .putString(KEY_PRIVATE, privStr)
                        .putString(KEY_PUBLIC, pubStr)
                        .putBoolean(KEY_UPLOADED, false)
                        .apply();
                uploaded = false;
                Log.d(TAG, "New E2EE Keypair generated successfully");
            } catch (Exception e) {
                Log.e(TAG, "Error generating E2EE keys", e);
                return;
            }
        }

        if (!uploaded) {
            final String finalPubStr = pubStr;
            Map<String, Object> update = new HashMap<>();
            update.put("publicKey", finalPubStr);
            FirestoreRefs.user(uid).set(update, SetOptions.merge())
                    .addOnSuccessListener(aVoid -> {
                        prefs.edit().putBoolean(KEY_UPLOADED, true).apply();
                        Log.d(TAG, "E2EE Public key uploaded to Firestore successfully");
                    })
                    .addOnFailureListener(e -> Log.e(TAG, "Error uploading E2EE public key", e));
        }
    }

    public static PrivateKey getLocalPrivateKey(Context context) throws Exception {
        SharedPreferences prefs = getSecurePrefs(context);
        String privStr = prefs.getString(KEY_PRIVATE, null);
        if (privStr == null) {
            throw new IllegalStateException("Private key not generated yet");
        }
        byte[] privBytes = Base64.decode(privStr, Base64.NO_WRAP);
        KeyFactory kf = KeyFactory.getInstance("EC");
        return kf.generatePrivate(new PKCS8EncodedKeySpec(privBytes));
    }

    public static PublicKey stringToPublicKey(String pubKeyStr) throws Exception {
        byte[] pubBytes = Base64.decode(pubKeyStr, Base64.NO_WRAP);
        KeyFactory kf = KeyFactory.getInstance("EC");
        return kf.generatePublic(new X509EncodedKeySpec(pubBytes));
    }

    public static PrivateKey stringToPrivateKey(String privKeyStr) throws Exception {
        byte[] privBytes = Base64.decode(privKeyStr, Base64.NO_WRAP);
        KeyFactory kf = KeyFactory.getInstance("EC");
        return kf.generatePrivate(new PKCS8EncodedKeySpec(privBytes));
    }

    public static SecretKey deriveSharedKey(PrivateKey privateKey, PublicKey peerPublicKey) throws Exception {
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(privateKey);
        ka.doPhase(peerPublicKey, true);
        byte[] sharedSecret = ka.generateSecret();

        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] aesKeyBytes = md.digest(sharedSecret);
        return new SecretKeySpec(aesKeyBytes, "AES");
    }

    public static String encrypt(String plainText, SecretKey sharedKey) throws Exception {
        if (plainText == null) return null;
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        GCMParameterSpec spec = new GCMParameterSpec(128, iv);
        cipher.init(Cipher.ENCRYPT_MODE, sharedKey, spec);
        byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(cipherText, Base64.NO_WRAP);
    }

    public static String decrypt(String encryptedPayload, SecretKey sharedKey) throws Exception {
        if (encryptedPayload == null) return null;
        String[] parts = encryptedPayload.split(":");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid encrypted payload format");
        }
        byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
        byte[] cipherText = Base64.decode(parts[1], Base64.NO_WRAP);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        GCMParameterSpec spec = new GCMParameterSpec(128, iv);
        cipher.init(Cipher.DECRYPT_MODE, sharedKey, spec);
        byte[] plainTextBytes = cipher.doFinal(cipherText);
        return new String(plainTextBytes, StandardCharsets.UTF_8);
    }
}
