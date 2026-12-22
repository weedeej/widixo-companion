package com.cutline.companion;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** The desktop bearer token is now long-lived. Keep the entire pairing sealed with an app-only key. */
final class SavedHost {
    private static final String ALIAS = "cutline-pairing";
    private final SharedPreferences saved;

    SavedHost(Context context) {
        saved = context.getSharedPreferences("desktop", Context.MODE_PRIVATE);
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    Pairings read() throws Exception {
        if (saved.contains("address")) {
            // A pre-0.6 pairing is rewritten in the new format after a successful handshake.
            return new Pairings(new JSONObject().put("address", saved.getString("address", ""))
                    .put("token", saved.getString("token", ""))
                    .put("fingerprint", saved.getString("fingerprint", "")));
        }
        if (!saved.contains("sealed")) return new Pairings(new JSONObject());
        Base64.Decoder decoder = Base64.getDecoder();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        byte[] iv = decoder.decode(saved.getString("iv", ""));
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
        byte[] clear = cipher.doFinal(decoder.decode(saved.getString("sealed", "")));
        JSONObject data = new JSONObject(new String(clear, StandardCharsets.UTF_8));
        return new Pairings(data);
    }

    void write(Pairings profiles) throws Exception {
        if (profiles.latest() == null) {
            clear();
            return;
        }
        JSONObject data = profiles.json();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = cipher.doFinal(data.toString().getBytes(StandardCharsets.UTF_8));
        Base64.Encoder encoder = Base64.getEncoder();
        if (!saved.edit().clear().putString("iv", encoder.encodeToString(cipher.getIV()))
                .putString("sealed", encoder.encodeToString(encrypted)).commit())
            throw new IOException("Could not remember this pairing.");
    }

    void clear() {
        saved.edit().clear().apply();
    }
}
